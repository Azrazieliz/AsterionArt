package com.asterion.sound

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Durable generator requests, not an audio editor or synthetic rendering engine. */
class SoundDraftJournal(private val directory: File) {
    private val codec = Json { encodeDefaults = true }
    init { require(directory.isDirectory || directory.mkdirs()) }

    private fun path(id: String): File {
        require(UUID.fromString(id).toString() == id)
        return File(directory, "$id.json")
    }

    @Synchronized fun save(request: SoundRequest) {
        val file = path(request.id)
        if (file.exists()) {
            val previous = read(request.id)
            require(previous.parentId == request.parentId && previous.projectId == request.projectId) {
                "Create a separate revision rather than change draft ancestry"
            }
        }
        request.parentId?.let { parent ->
            val previous = read(parent)
            require(previous.projectId == request.projectId) { "A variation must retain its parent project context" }
        }
        val tmp = Files.createTempFile(directory.toPath(), ".sound-", ".tmp")
        try {
            FileOutputStream(tmp.toFile()).use { it.write(codec.encodeToString(request).toByteArray(Charsets.UTF_8)); it.fd.sync() }
            Files.move(tmp, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { Files.deleteIfExists(tmp) }
    }
    @Synchronized fun read(id: String): SoundRequest = codec.decodeFromString(path(id).readText())
    @Synchronized fun list(): List<SoundRequest> = directory.listFiles().orEmpty()
        .filter { it.isFile && it.name.endsWith(".json") }.sortedBy { it.name }
        .map { read(it.nameWithoutExtension) }
    @Synchronized fun variation(parentId: String, intent: SoundIntent): SoundRequest {
        val parent = read(parentId)
        val child = parent.copy(id = UUID.randomUUID().toString(), parentId = parentId, intent = intent)
        save(child)
        return child
    }
}
