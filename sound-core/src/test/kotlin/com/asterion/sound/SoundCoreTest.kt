package com.asterion.sound
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SoundCoreTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun independentGeneratorDraftsAndVariationsSurviveReload() {
        val root = folder.newFolder()
        val journal = SoundDraftJournal(root)
        val profile = ProfileVersion("original-artist", "version-1")
        val song = SoundRequest(intent = MusicIntent("Original Japanese song", lyrics = "Original lyrics",
            artists = listOf(ArtistAssignment(profile, ArtistUse.LEAD)), durationMillis = 900001))
        journal.save(song)
        val variation = journal.variation(song.id, MusicIntent("Different instrumental", MusicKind.INSTRUMENTAL))
        val restored = SoundDraftJournal(root)
        assertEquals(song, restored.read(song.id))
        assertEquals(song.id, restored.read(variation.id).parentId)
        assertNull(restored.read(song.id).projectId)
        assertEquals(2, restored.list().size)
        assertThrows(IllegalArgumentException::class.java) {
            MusicIntent("Instrumental", MusicKind.INSTRUMENTAL, lyrics = "Conflicting lyrics")
        }
    }

    @Test fun actualPcmInspectionUsesBytesAndRejectsTruncation() {
        val f = folder.newFile("reference.wav")
        val pcm = ByteBuffer.allocate(52).order(ByteOrder.LITTLE_ENDIAN)
        pcm.put("RIFF".toByteArray()).putInt(44).put("WAVEfmt ".toByteArray()).putInt(16)
        pcm.putShort(1.toShort()).putShort(1.toShort()).putInt(8000).putInt(16000).putShort(2.toShort()).putShort(16.toShort())
        pcm.put("data".toByteArray()).putInt(8).putShort(0.toShort()).putShort(16384.toShort())
            .putShort((-32768).toShort()).putShort(0.toShort())
        f.writeBytes(pcm.array())
        val result = WaveReference.inspect(f)
        assertEquals(8000L, result.sampleRate)
        assertEquals(4L, result.frames)
        assertEquals(1.0, result.peak, 0.00001)
        assertEquals(kotlin.math.sqrt(1.25/4), result.rms, 0.00001)
        assertEquals(.5, result.durationMillis, 0.00001)
        f.writeBytes(pcm.array().copyOf(49))
        assertThrows(IllegalArgumentException::class.java) { WaveReference.inspect(f) }
    }
}
