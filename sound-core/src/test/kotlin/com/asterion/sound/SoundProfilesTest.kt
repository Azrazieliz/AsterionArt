package com.asterion.sound
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder

class SoundProfilesTest {
    @get:Rule val folder=TemporaryFolder()
    @Test fun stableArtistIdentityAndImmutableVersions() {
        val root=folder.newFolder()
        val store=SoundProfiles(root)
        val a=SoundProfile(name="Original",kind=ProfileKind.ARTIST,musicalStyle="First",lyricStyle="Separate",vocalIdentity="Voice")
        store.save(a)
        val b=a.copy(revision=java.util.UUID.randomUUID().toString(),parentRevision=a.revision,musicalStyle="Revised")
        store.save(b)
        val restored=SoundProfiles(root)
        assertEquals(a,restored.read(a.revision))
        assertEquals(b,restored.latest().single())
        assertEquals(a.id,b.id)
        assertThrows(IllegalArgumentException::class.java){restored.save(a.copy(name="Overwrite"))}
    }
}
