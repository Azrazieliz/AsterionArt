package com.asterion.astra.writer

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.asterion.art.creation.AssetRef
import com.asterion.art.runtime.ArtWorkspace
import com.asterion.art.studio.Palette
import com.asterion.art.studio.StudioActivity
import com.asterion.writing.preview.WriterWorkspace
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class WriterActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val project = intent.getStringExtra("astra.project")
        setContent { MaterialTheme(colorScheme = Palette) { Manuscripts(project) } }
    }

    @Composable private fun Manuscripts(project: String?) {
        val data = remember { WriterData.get(this) }
        val preferences = remember { getSharedPreferences("astra-writer-model",MODE_PRIVATE) }
        val scope = rememberCoroutineScope()
        val notice = remember { SnackbarHostState() }
        var model by remember { mutableStateOf(preferences.getString("selected",null)?.let { runCatching { Json.decodeFromString<AssetRef>(it) }.getOrNull() }) }
        var staging by remember { mutableStateOf(false) }
        var rows by remember { mutableStateOf(data.manuscripts.list()) }
        var selection by rememberSaveable { mutableStateOf<String?>(null) }
        var draft by rememberSaveable { mutableStateOf("") }
        var title by rememberSaveable { mutableStateOf("") }
        var premise by rememberSaveable { mutableStateOf("") }
        var universe by rememberSaveable { mutableStateOf("") }
        var language by rememberSaveable { mutableStateOf("English") }
        var context by rememberSaveable { mutableStateOf("8192") }
        var segment by rememberSaveable { mutableStateOf("1024") }
        var direction by rememberSaveable { mutableStateOf("") }
        var outcome by rememberSaveable { mutableStateOf("") }
        var passes by remember { mutableStateOf<List<WriterPass>>(emptyList()) }
        val current = rows.firstOrNull { it.id == selection }
        val latest = passes.firstOrNull { it.manuscriptId == selection }
        val busy = latest?.state in setOf(PassState.RUNNING, PassState.QUEUED) && WriterService.running

        fun refresh() { rows = data.manuscripts.list() }
        fun open(work: WriterWorkspace) { selection = work.id; draft = data.manuscripts.draft(work.id); outcome = work.acceptedOutcome }
        fun action(block: () -> Unit) {
            try { block() } catch (e: Exception) { scope.launch { notice.showSnackbar(e.message ?: "Operation failed") } }
        }
        LaunchedEffect(selection) {
            data.recover()
            while (true) {
                passes = withContext(Dispatchers.IO) { data.list() }
                val running = passes.firstOrNull { it.manuscriptId == selection }
                if (running?.state in setOf(PassState.RUNNING,PassState.QUEUED) || running?.state == PassState.COMPLETE) {
                    if (running?.state != PassState.COMPLETE || WriterService.running) {
                        selection?.let { id -> draft = withContext(Dispatchers.IO) { data.manuscripts.draft(id) } }
                    }
                }
                delay(500)
            }
        }
        LaunchedEffect(latest?.state) {
            if (latest?.state in setOf(PassState.COMPLETE, PassState.FAILED, PassState.PAUSED)) {
                selection?.let { draft = withContext(Dispatchers.IO) { data.manuscripts.draft(it) } }
            }
        }
        val choose = rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null) scope.launch {
                staging = true
                try {
                    val ref = withContext(Dispatchers.IO) { ArtWorkspace.get(this@WriterActivity).references.import(uri) }
                    val file = ArtWorkspace.get(this@WriterActivity).references.path(ref)
                    require(withContext(Dispatchers.IO) { file.inputStream().use { it.readNBytes(4).decodeToString() } == "GGUF" }) { "Choose a GGUF model" }
                    model = ref
                    preferences.edit().putString("selected",Json.encodeToString(ref)).apply()
                } catch (e: Exception) { notice.showSnackbar(e.message ?: "Model staging failed") }
                finally { staging = false }
            }
        }
        Scaffold(snackbarHost = { SnackbarHost(notice) }) { inset ->
            LazyColumn(Modifier.fillMaxSize().padding(inset), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick = { finish() }) { Text("Astra") }
                        Text("Writer", style = MaterialTheme.typography.headlineMedium)
                    }
                    Text("Original fiction and manuscripts", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (current == null) {
                    item {
                        Text("New manuscript", style = MaterialTheme.typography.titleLarge)
                        OutlinedTextField(title,{title=it},label={Text("Chapter or work title")},modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(premise,{premise=it},label={Text("Premise")},modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(universe,{universe=it},label={Text("Universe (optional)")},modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(language,{language=it},label={Text("Language")},modifier=Modifier.fillMaxWidth())
                        Button(onClick={action {
                            val created=data.manuscripts.create(universe.ifBlank { "Independent · " + java.util.UUID.randomUUID() },
                                "", "", title, premise,"","","",astraProjectId=project,language=language.ifBlank{"English"})
                            refresh(); open(created)
                        }}) { Text("Create manuscript") }
                    }
                    items(rows.filter { project == null || it.astraProjectId == project },key={it.id}) { row ->
                        OutlinedButton(onClick={open(row)},modifier=Modifier.fillMaxWidth()) { Text(row.chapter) }
                    }
                } else {
                    item {
                        TextButton(onClick={selection=null;refresh()}) { Text("All manuscripts") }
                        Text(current.chapter,style=MaterialTheme.typography.headlineSmall)
                        Text(if(current.approved) "Accepted · read only" else "Working manuscript")
                        OutlinedTextField(draft,{draft=it},readOnly=busy||current.approved,
                            modifier=Modifier.fillMaxWidth().heightIn(min=240.dp),label={Text("Prose")})
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Button(enabled=!busy&&!current.approved,onClick={action {data.manuscripts.saveRevision(current.id,draft)}}){Text("Save revision")}
                            OutlinedButton(enabled=!busy,onClick={action {val next=data.manuscripts.fork(current.id);refresh();open(next)}}){Text("Fork")}
                        }
                    }
                    item {
                        Text("Native writing",style=MaterialTheme.typography.titleLarge)
                        Text(if(WriterRuntimeImpl.available) "CPU GGUF candidate · quality and acceleration unqualified" else "This diagnostic APK omits the native Writer backend")
                        OutlinedButton(enabled=!staging&&!busy,onClick={choose.launch(arrayOf("*/*"))}) {Text(if(staging)"Staging model…" else model?.name?:"Select staged GGUF from Nexus / files")}
                        OutlinedTextField(context,{context=it},label={Text("Native context positions")},modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(segment,{segment=it},label={Text("Tokens for next inference segment")},modifier=Modifier.fillMaxWidth())
                        OutlinedTextField(direction,{direction=it},label={Text("Creative direction (optional)")},modifier=Modifier.fillMaxWidth())
                        latest?.let { Text("${it.state}: ${it.message}") }
                        if(busy) OutlinedButton(onClick={startService(Intent(this@WriterActivity,WriterService::class.java).setAction("pause"))}){Text("Pause generation")}
                        else Button(enabled=WriterRuntimeImpl.available&&model!=null&&!current.approved&&!staging&&!WriterService.running,onClick={action{
                            data.manuscripts.saveRevision(current.id,draft)
                            WriterService.start(this@WriterActivity,WriterPass(manuscriptId=current.id,model=checkNotNull(model),
                                contextTokens=context.toInt(),segmentTokens=segment.toInt(),instruction=direction))
                        }}){Text(if(draft.isBlank())"Generate prose" else "Continue prose")}
                    }
                    item {
                        Text("Editorial review",style=MaterialTheme.typography.titleLarge)
                        if(!current.approved) {
                            OutlinedTextField(outcome,{outcome=it},label={Text("Accepted outcome / canon")},modifier=Modifier.fillMaxWidth())
                            OutlinedButton(enabled=!busy,onClick={action {data.manuscripts.saveRevision(current.id,draft); data.manuscripts.approve(current.id,outcome);refresh()}}){Text("Accept chapter locally")}
                        } else OutlinedButton(onClick={action {val next=data.manuscripts.nextChapter(current.id);refresh();open(next)}}){Text("Next chapter")}
                        OutlinedButton(enabled=draft.isNotBlank()&&!busy,onClick={
                            startActivity(Intent(this@WriterActivity,StudioActivity::class.java).setAction(Intent.ACTION_SEND)
                                .setType("text/plain").putExtra(Intent.EXTRA_TEXT,draft))
                        }){Text("Use as Art scene")}
                    }
                }
            }
        }
    }
}
