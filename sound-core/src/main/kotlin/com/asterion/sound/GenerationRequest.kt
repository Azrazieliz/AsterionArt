package com.asterion.sound

import com.asterion.art.creation.AssetRef
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import java.util.UUID

@Serializable
enum class SoundLanguage { JA, EN, KO, ZH }
@Serializable
enum class SoundFormat { WAV, MP3, FLAC }
@Serializable
enum class ReferencePurpose { MUSICAL_STYLE, LYRICAL_STYLE, SINGING_IDENTITY, VOICE_IDENTITY, SOUND_EFFECT, RECONSTRUCTION_SOURCE }
@Serializable
data class AudioReference(val asset: AssetRef, val purpose: ReferencePurpose)
@Serializable
data class ProfileVersion(val id: String, val revision: String) {
    init { require(id.isNotBlank() && revision.isNotBlank()) }
}
@Serializable
enum class ArtistUse { LEAD, DUET, FEATURE, BLEND }
@Serializable
data class ArtistAssignment(val profile: ProfileVersion, val use: ArtistUse)
@Serializable
enum class MusicKind { SONG, INSTRUMENTAL }

@Serializable
sealed interface SoundIntent { val direction: String }

@Serializable @SerialName("music")
data class MusicIntent(
    override val direction: String,
    val kind: MusicKind = MusicKind.SONG,
    val lyrics: String = "",
    val language: SoundLanguage = SoundLanguage.JA,
    val artists: List<ArtistAssignment> = emptyList(),
    val musicalStyle: ProfileVersion? = null,
    val lyricStyle: ProfileVersion? = null,
    val durationMillis: Long? = null,
    val bpm: String? = null,
) : SoundIntent {
    init {
        require(kind != MusicKind.INSTRUMENTAL || lyrics.isBlank()) { "Instrumentals do not contain sung lyrics" }
        require(durationMillis == null || durationMillis > 0)
        require(bpm == null || bpm.toBigDecimalOrNull()?.signum() == 1)
    }
}

@Serializable @SerialName("voice")
data class VoiceIntent(
    override val direction: String,
    val dialogue: String = "",
    val vocalAction: String = "",
    val voice: ProfileVersion? = null,
    val language: SoundLanguage = SoundLanguage.JA,
    val durationMillis: Long? = null,
) : SoundIntent {
    init { require(durationMillis == null || durationMillis > 0) }
}

@Serializable @SerialName("sfx")
data class EffectIntent(
    override val direction: String,
    val durationMillis: Long? = null,
) : SoundIntent {
    init { require(durationMillis == null || durationMillis > 0) }
}

/** Generator request, not a DAW session. Projects and source references are optional. */
@Serializable
data class SoundRequest(
    val id: String = UUID.randomUUID().toString(),
    val intent: SoundIntent,
    val references: List<AudioReference> = emptyList(),
    val projectId: String? = null,
    val parentId: String? = null,
    val title: String = "",
    val format: SoundFormat = SoundFormat.WAV,
    val schemaVersion: Int = 1,
) {
    init {
        require(UUID.fromString(id).toString() == id)
        listOfNotNull(projectId, parentId).forEach { require(UUID.fromString(it).toString() == it) }
        require(parentId != id && schemaVersion == 1)
    }
}
