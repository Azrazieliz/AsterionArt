package com.asterion.astra.writer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.SystemClock
import com.asterion.art.creation.AssetRef
import com.asterion.art.creation.ExecutionSignal
import com.asterion.art.runtime.ArtWorkspace
import com.asterion.art.runtime.DeviceBudget
import com.asterion.art.runtime.sha256
import com.asterion.astra.runtime.ProductionLease
import com.asterion.writing.QualityGate
import com.asterion.writing.preview.WriterWorkspaceStore
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal enum class PassState { QUEUED, RUNNING, PAUSED, FAILED, COMPLETE }

@Serializable
internal data class WriterPass(
    val id: String = UUID.randomUUID().toString(),
    val manuscriptId: String,
    val model: AssetRef,
    val contextTokens: Int,
    val segmentTokens: Int,
    val instruction: String = "",
    val state: PassState = PassState.QUEUED,
    val message: String = "",
    val created: Long = System.currentTimeMillis(),
) {
    init {
        require(UUID.fromString(id).toString() == id && UUID.fromString(manuscriptId).toString() == manuscriptId)
        require(contextTokens in 4096..32768 && contextTokens % 256 == 0) { "Context unsupported by this native candidate" }
        require(segmentTokens > 0 && segmentTokens < contextTokens)
        require(model.sha256 != null)
    }
}

internal class WriterData private constructor(context: Context) {
    val manuscripts = WriterWorkspaceStore(context)
    private val dir = File(context.filesDir, "astra-writer-passes").apply { mkdirs() }
    private val codec = Json { encodeDefaults = true }
    private fun path(id: String): File {
        require(UUID.fromString(id).toString() == id)
        return File(dir, "$id.json")
    }
    @Synchronized fun save(pass: WriterPass) {
        val tmp = Files.createTempFile(dir.toPath(), ".writer-", ".tmp")
        try {
            FileOutputStream(tmp.toFile()).use { it.write(codec.encodeToString(pass).toByteArray()); it.fd.sync() }
            Files.move(tmp, path(pass.id).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { Files.deleteIfExists(tmp) }
    }
    @Synchronized fun read(id: String): WriterPass = codec.decodeFromString(path(id).readText())
    @Synchronized fun list(): List<WriterPass> = dir.listFiles().orEmpty().filter { it.extension == "json" }
        .map { read(it.nameWithoutExtension) }.sortedByDescending { it.created }
    @Synchronized fun recover() {
        if (WriterService.running) return
        list().filter { it.state == PassState.RUNNING }.forEach {
            save(it.copy(state = PassState.PAUSED, message = "Interrupted; saved prose retained"))
        }
    }
    companion object {
        @Volatile private var instance: WriterData? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: WriterData(context.applicationContext).also { instance = it }
        }
    }
}

class WriterService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var work: Job? = null
    private val data by lazy { WriterData.get(this) }
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("astra-writer", "Writer production", NotificationManager.IMPORTANCE_LOW))
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "pause") { work?.cancel(); return START_NOT_STICKY }
        if (running) return START_NOT_STICKY
        val id = intent?.getStringExtra("pass") ?: run { stopSelf(startId); return START_NOT_STICKY }
        running = true
        startForeground(620, notification("Preparing manuscript generation"))
        work = scope.launch {
            try { execute(data.read(id)) }
            finally {
                running = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun execute(initial: WriterPass) {
        var pass = initial
        val manuscript = requireNotNull(data.manuscripts.get(pass.manuscriptId))
        val current = StringBuilder(data.manuscripts.draft(manuscript.id))
        val job = currentCoroutineContext()
        val budget = DeviceBudget(this)
        try {
            require(!manuscript.approved) { "Create a revision of accepted prose" }
            check(WriterRuntimeImpl.available) { "Native Writer backend is not packaged" }
            val model = ArtWorkspace.get(this).references.path(pass.model)
            require(model.isFile && model.sha256(ExecutionSignal { job.ensureActive() }) == pass.model.sha256) { "Model source changed" }
            require(model.inputStream().use { it.readNBytes(4).decodeToString() } == "GGUF") { "Select a valid GGUF model" }
            ProductionLease.acquire("Writer", pass.id) { job.ensureActive(); budget.check() }.use {
                budget.check()
                pass = pass.copy(state = PassState.RUNNING, message = "Native CPU candidate · generating")
                data.save(pass)
                var lastCheckpoint = SystemClock.elapsedRealtime()
                val system = "Author original fiction in ${manuscript.language}. Follow the chosen world, canon, character knowledge, and literary direction. Produce original novel prose, not assistant commentary."
                val prompt = buildString {
                    appendLine("Universe: ${manuscript.universe}\nSeries: ${manuscript.series}\nVolume: ${manuscript.volume}\nChapter: ${manuscript.chapter}")
                    appendLine("Premise: ${manuscript.premise}\nCanon: ${manuscript.canon}\nCast: ${manuscript.cast}")
                    appendLine("Scene objective: ${manuscript.sceneObjective}\nChapter plan: ${manuscript.chapterPlan}\nAuthoring profile: ${manuscript.profile}")
                    if (manuscript.parentChapterId.isNotBlank()) {
                        appendLine("Accepted earlier outcomes: " + data.manuscripts.acceptedHistory(manuscript.id).joinToString("\n"))
                    }
                    appendLine(pass.instruction)
                    if (current.isNotEmpty()) {
                        appendLine("Existing prose; continue with new prose only:\n$current")
                    } else appendLine("Begin the chapter in-scene.")
                }
                val startLength = current.length
                WriterRuntimeImpl.generate(this, model, pass.contextTokens, pass.segmentTokens, system, prompt) { piece ->
                    job.ensureActive()
                    budget.check()
                    current.append(piece)
                    if (SystemClock.elapsedRealtime() - lastCheckpoint >= 1000L) {
                        data.manuscripts.autosave(manuscript.id, current.toString())
                        lastCheckpoint = SystemClock.elapsedRealtime()
                    }
                }
                require(current.length > startLength) { "Native model returned no prose" }
                data.manuscripts.autosave(manuscript.id, current.toString())
                val findings = QualityGate().check(current.toString())
                pass = pass.copy(state = PassState.COMPLETE, message = "Provisional prose · ${findings.size} structural review findings; literary acceptance not established")
                data.save(pass)
                runCatching { getSystemService(NotificationManager::class.java).notify(621, notification("Provisional manuscript segment ready", false)) }
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                if (!manuscript.approved) data.manuscripts.autosave(manuscript.id, current.toString())
                data.save(pass.copy(state = PassState.PAUSED, message = "Paused; actual prose checkpoint retained"))
            }
        } catch (failure: Throwable) {
            withContext(NonCancellable) {
                if (!manuscript.approved) data.manuscripts.autosave(manuscript.id, current.toString())
                data.save(pass.copy(state = PassState.FAILED, message = failure.message ?: failure.javaClass.simpleName))
            }
        }
    }

    private fun notification(message: String, ongoing: Boolean = true): Notification =
        Notification.Builder(this,"astra-writer").setSmallIcon(android.R.drawable.ic_menu_edit)
            .setContentTitle("Astra · Writer").setContentText(message).setOngoing(ongoing)
            .setContentIntent(PendingIntent.getActivity(this,0,Intent(this,WriterActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE)).setAutoCancel(!ongoing).build()
    override fun onTimeout(startId: Int, fgsType: Int) { work?.cancel() }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
    companion object {
        @Volatile internal var running = false
            private set
        internal fun start(context: Context, pass: WriterPass) {
            check(!running) { "Writer already has an active pass" }
            WriterData.get(context).save(pass.copy(state = PassState.QUEUED))
            context.startForegroundService(Intent(context, WriterService::class.java).putExtra("pass",pass.id))
        }
    }
}
