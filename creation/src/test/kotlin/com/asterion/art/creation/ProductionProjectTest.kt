package com.asterion.art.creation

import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.Assert.*
import kotlinx.serialization.json.Json

class ProductionProjectTest {
    @get:Rule val folder = TemporaryFolder()

    private fun theme(seed: Long, projectId: String? = null) =
        CreationRequest(ThemeInput(direction = "A scene"), seed = seed, projectId = projectId)

    @Test fun projectsAndRunAssociationsSurviveRestart() {
        val root = folder.newFolder()
        val first = DurableWorkspace(root)
        val a = first.createProject("First")
        val b = first.createProject("Second")
        val aRun = first.create(theme(1, a.id))
        val bRun = first.create(theme(2, b.id))
        val old = first.create(theme(3))
        val second = DurableWorkspace(root)
        assertEquals(listOf(a, b), second.projects())
        assertEquals(a, second.project(a.id))
        assertEquals(listOf(aRun), second.runsForProject(a.id))
        assertEquals(listOf(bRun), second.runsForProject(b.id))
        assertEquals(listOf(old), second.runsForProject(null))
    }

    @Test fun modeDraftsAreIndependentAndLegacyDraftIsPreserved() {
        val root = folder.newFolder()
        val store = DurableWorkspace(root)
        val original = theme(1)
        store.saveDraft(original)
        val a = store.createProject("One")
        val b = store.createProject("Two")
        val one = theme(2, a.id)
        val two = theme(3, b.id)
        store.saveDraft(one)
        store.saveDraft(two)
        val restored = DurableWorkspace(root)
        assertEquals(original, restored.draft(Mode.THEME))
        assertEquals(one, restored.draft(Mode.THEME, a.id))
        assertEquals(two, restored.draft(Mode.THEME, b.id))
    }

    @Test fun legacyRequestWithoutProjectStillDecodes() {
        val old = """{"input":{"type":"theme","direction":"Historical"},"seed":7}"""
        val request = Json.decodeFromString<CreationRequest>(old)
        assertNull(request.projectId)
        assertEquals(7L, request.seed)
    }

    @Test fun rejectsUnknownProjectWithoutCreatingRun() {
        val store = DurableWorkspace(folder.newFolder())
        val unknown = "11111111-1111-1111-1111-111111111111"
        assertThrows(IllegalArgumentException::class.java) { store.create(theme(1, unknown)) }
        assertTrue(store.list().isEmpty())
    }

    @Test fun projectCannotBeChangedByCheckpointUpdate() {
        val store = DurableWorkspace(folder.newFolder())
        val a = store.createProject("One")
        val b = store.createProject("Two")
        val run = store.create(theme(1, a.id))
        assertThrows(IllegalArgumentException::class.java) {
            store.update(run.id) { it.copy(request = it.request.copy(projectId = b.id)) }
        }
        assertEquals(a.id, store.read(run.id).request.projectId)
    }
}
