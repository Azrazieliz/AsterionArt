package com.asterion.sound

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class ProfileKind { ARTIST, VOICE }

/** Reusable reference-based profile. A saved source profile is not a learned identity. */
@Serializable
data class SoundProfile(
    val id: String = UUID.randomUUID().toString(),
    val revision: String = UUID.randomUUID().toString(),
    val parentRevision: String? = null,
    val name: String,
    val kind: ProfileKind,
    val musicalStyle: String = "",
    val lyricStyle: String = "",
    val vocalIdentity: String = "",
    val performance: String = "",
    val references: List<AudioReference> = emptyList(),
) {
    val version get() = ProfileVersion(id, revision)
    init {
        listOfNotNull(id,revision,parentRevision).forEach { require(UUID.fromString(it).toString()==it) }
        require(name.isNotBlank() && parentRevision != revision)
    }
}

class SoundProfiles(private val root: File) {
    private val codec = Json { encodeDefaults=true }
    init { require(root.isDirectory || root.mkdirs()) }
    private fun path(revision: String): File {
        require(UUID.fromString(revision).toString()==revision)
        return File(root,"$revision.json")
    }
    @Synchronized fun save(profile: SoundProfile) {
        val target=path(profile.revision)
        if(target.exists()) {
            require(read(profile.revision)==profile) { "Profile revisions are immutable" }
            return
        }
        profile.parentRevision?.let {
            val parent=read(it)
            require(parent.id==profile.id && parent.kind==profile.kind)
        }
        val tmp=Files.createTempFile(root.toPath(),".profile-", ".tmp")
        try {
            FileOutputStream(tmp.toFile()).use { it.write(codec.encodeToString(profile).toByteArray());it.fd.sync() }
            Files.move(tmp,target.toPath(),StandardCopyOption.ATOMIC_MOVE)
        } finally { Files.deleteIfExists(tmp) }
    }
    @Synchronized fun read(revision: String): SoundProfile=codec.decodeFromString(path(revision).readText())
    @Synchronized fun all(): List<SoundProfile> = root.listFiles().orEmpty().filter{it.extension=="json"}
        .map{read(it.nameWithoutExtension)}
    @Synchronized fun latest(): List<SoundProfile> {
        val all=all()
        val ancestors=all.mapNotNull{it.parentRevision}.toSet()
        return all.filter{it.revision !in ancestors}.sortedWith(compareBy({it.name},{it.revision}))
    }
}
