package com.asterion.art.creation

import java.nio.file.Files
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CreationExecutorTest {
    @get:Rule val folder = TemporaryFolder()
    private val taxonomy = CharacterTaxonomy.load()

    @Test
    fun artworkResumesPartialPhaseAndPassesOnlyTheWinner() {
        val state = folder.newFolder()
        val workspace = DurableWorkspace(state)
        val theme = reference(RefRole.THEME)
        val style = reference(RefRole.ART_STYLE)
        val subject = reference(RefRole.CHARACTER)
        val request = CreationRequest(
            ArtworkInput(themeCast = ThemeCast(theme.asset.id, 1, listOf(ThemeSubject("heroine", subject.asset.id)))),
            listOf(theme, style, subject),
            seed = 88,
        )
        val run = workspace.create(request)
        val model = RecordingSession(interruptAfter = 4)
        val paused = CreationExecutor(workspace, taxonomy).execute(run.id, ExecutionSignal {}) { _, _ -> model }
        assertEquals(RunStatus.PAUSED, paused.status)
        assertEquals(4, paused.totalRenders)
        assertEquals(1, paused.pendingPhase.size)

        val reopened = DurableWorkspace(state)
        reopened.resume(run.id)
        val result = CreationExecutor(reopened, taxonomy).execute(run.id, ExecutionSignal {}) { _, _ -> model }
        assertEquals(RunStatus.COMPLETE, result.status)
        assertEquals(15, result.totalRenders)
        assertEquals(ArtworkPhase.entries, result.phases.map { it.phase })
        assertEquals(listOf(3, 3, 3, 3, 3), result.phases.map { it.generated })
        assertEquals(15, model.rendered.size)
        assertEquals(1, model.prepared)
        ArtworkPhase.entries.forEachIndexed { index, phase ->
            val expectedParent = result.phases.getOrNull(index - 1)?.winner?.artifact
            assertEquals(setOf(expectedParent), model.rendered.filter { it.phase == phase }.map { it.parent }.toSet())
        }
        assertEquals(10, model.removed.size)
        assertTrue(result.pendingPhase.isEmpty())
        assertNotNull(result.finalImage)
    }

    @Test
    fun artworkManualSelectionPersistsEveryBatchAndUsesExactlyTheChosenSurvivor() {
        val root = folder.newFolder()
        var workspace = DurableWorkspace(root)
        val theme = reference(RefRole.THEME)
        val style = reference(RefRole.ART_STYLE)
        val job = workspace.create(CreationRequest(
            ArtworkInput(themeCast = ThemeCast(theme.asset.id, 0, emptyList()), selection = ArtworkSelection.MANUAL),
            listOf(theme, style), seed = 41,
        ))
        val renderer = RecordingSession()
        val chosen = mutableListOf<ContentArtifact>()
        var explicitlySaved: ContentArtifact? = null
        ArtworkPhase.entries.forEachIndexed { index, phase ->
            val batch = CreationExecutor(workspace, taxonomy).execute(job.id, ExecutionSignal {}) { _, _ -> renderer }
            assertEquals(RunStatus.AWAITING_PHASE_SELECTION, batch.status)
            assertEquals(index, batch.phases.size)
            assertEquals(3, batch.pendingPhase.size)
            assertEquals((index + 1) * 3, renderer.rendered.size)
            // Relaunch, recover, and try to run without user selection: no model opens.
            workspace = DurableWorkspace(root)
            workspace.recoverInterrupted()
            assertEquals(batch, workspace.read(job.id))
            assertEquals(null, workspace.next())
            val untouched = CreationExecutor(workspace, taxonomy).execute(job.id, ExecutionSignal {}) { _, _ ->
                error("Do not load models while waiting for an owner choice")
            }
            assertEquals(batch, untouched)
            val candidate = batch.pendingPhase.first() // deliberately not automatic highest score
            if (index == 0) {
                explicitlySaved = batch.pendingPhase.last().artifact
                workspace.retainCandidate(job.id, explicitlySaved!!.sha256)
            }
            if (index > 0) {
                org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
                    workspace.chooseArtworkWinner(job.id, ArtworkPhase.entries[index - 1], candidate.artifact.sha256)
                }
            }
            org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
                workspace.chooseArtworkWinner(job.id, phase, "0".repeat(64))
            }
            chosen += candidate.artifact
            val queued = workspace.chooseArtworkWinner(job.id, phase, candidate.artifact.sha256)
            assertEquals(RunStatus.QUEUED, queued.status)
            assertEquals(candidate, queued.phases.last().winner)
            assertTrue(queued.pendingPhase.isEmpty())
            org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
                workspace.chooseArtworkWinner(job.id, phase, candidate.artifact.sha256)
            }
            workspace = DurableWorkspace(root)
        }
        val completed = CreationExecutor(workspace, taxonomy).execute(job.id, ExecutionSignal {}) { _, _ -> renderer }
        assertEquals(RunStatus.COMPLETE, completed.status)
        assertEquals(chosen, completed.phases.map { it.winner.artifact })
        assertEquals(chosen.last(), completed.finalImage?.artifact)
        assertEquals(15, renderer.rendered.size)
        assertEquals(1, renderer.prepared)
        assertEquals(9, renderer.removed.size)
        assertTrue(chosen.none { it in renderer.removed })
        assertFalse(explicitlySaved in renderer.removed)
        ArtworkPhase.entries.forEachIndexed { index, phase ->
            assertEquals(setOf(chosen.getOrNull(index - 1)), renderer.rendered.filter { it.phase == phase }.map { it.parent }.toSet())
        }
    }

    @Test
    fun legacyArtworkRequestDefaultsToAutomaticSelection() {
        val input = Json.decodeFromString<ArtworkInput>("""{"direction":"Legacy","candidatesPerPhase":3}""")
        assertEquals(ArtworkSelection.AUTOMATIC, input.selection)
    }

    @Test
    fun artworkResumesEnhancementComparisonAndPreservesAnEarlierPhaseWinner() {
        val directory = folder.newFolder()
        val workspace = DurableWorkspace(directory)
        val theme = reference(RefRole.THEME)
        val style = reference(RefRole.ART_STYLE)
        val job = workspace.create(CreationRequest(
            ArtworkInput(themeCast = ThemeCast(theme.asset.id, 0, emptyList())),
            listOf(theme, style), seed = 83,
        ))
        val renderer = RecordingSession()
        val tried = mutableListOf<String>()
        val detail = ContentArtifact("a".repeat(64), "image/png", 100)
        var failOnFinalChain = true
        val session = object : CreationSession by renderer {
            override fun enhancementChains(creation: CreationRequest) = listOf("detail", "variant", "finish")
            override fun enhance(
                creation: CreationRequest, source: EvaluatedImage, chain: String, signal: ExecutionSignal,
            ): EvaluatedImage {
                tried += chain
                val firstWinner = workspace.read(job.id).phases.first().winner.artifact
                return when (chain) {
                    "detail" -> EvaluatedImage(detail, QualityAssessment(.88f, true, true))
                    "variant" -> EvaluatedImage(firstWinner, QualityAssessment(.32f, true, true))
                    else -> {
                        if (failOnFinalChain) throw ExecutionPaused("Thermal pause")
                        EvaluatedImage(source.artifact, QualityAssessment(.80f, true, true))
                    }
                }
            }
        }

        val paused = CreationExecutor(workspace, taxonomy).execute(job.id, ExecutionSignal {}) { _, _ -> session }
        assertEquals(RunStatus.PAUSED, paused.status)
        assertEquals(setOf("detail", "variant"), paused.comparedEnhancements)
        assertEquals(detail, paused.bestEnhancement?.artifact)
        assertFalse(paused.phases.first().winner.artifact in renderer.removed)

        failOnFinalChain = false
        val reopened = DurableWorkspace(directory)
        reopened.resume(job.id)
        val completed = CreationExecutor(reopened, taxonomy).execute(job.id, ExecutionSignal {}) { _, _ -> session }
        assertEquals(RunStatus.COMPLETE, completed.status)
        assertEquals(detail, completed.finalImage?.artifact)
        assertEquals(listOf("detail", "variant", "finish", "finish"), tried)
        assertEquals(15, renderer.rendered.size)
        assertTrue(completed.phases.none { it.winner.artifact in renderer.removed })
    }

    @Test
    fun characterPreparationFreezesFiveIndependentInputsBeforeRendering() {
        val workspace = DurableWorkspace(folder.newFolder())
        val request = CreationRequest(CharacterInput(listOf("Moth", "Orchid")), route = Route.DESIGN_FIRST, seed = 92)
        workspace.saveDraft(request)
        val run = workspace.create(request)
        val session = RecordingSession()
        val executor = CreationExecutor(workspace, taxonomy)
        val design = executor.execute(run.id, ExecutionSignal {}) { _, _ -> session }
        assertEquals(RunStatus.AWAITING_DESIGN, design.status)
        assertEquals(List(5) { listOf("SC019", "SC086") }, design.frozen!!.characterSlots.map { set -> set.map { it.id } })
        assertEquals(5, design.designs.size)
        assertTrue(session.rendered.isEmpty())
        workspace.approveDesign(run.id)
        val rendered = executor.execute(run.id, ExecutionSignal {}) { _, _ -> session }
        assertEquals(RunStatus.COMPLETE, rendered.status)
        assertEquals(5, rendered.independentImages.map { it.artifact.sha256 }.distinct().size)
        assertEquals(1, session.prepared)
        assertFalse(rendered.phases.isNotEmpty())
        assertEquals(request, workspace.draft(Mode.CHARACTER))
    }

    @Test
    fun unsupportedRuntimeKeepsInputAndDoesNotReportAnOutput() {
        val workspace = DurableWorkspace(Files.createTempDirectory(folder.root.toPath(), "workspace").toFile())
        val request = CreationRequest(ThemeInput(keywords = listOf("veil")), seed = 904)
        val job = workspace.create(request)
        val result = CreationExecutor(workspace, taxonomy).execute(job.id, ExecutionSignal {}) { _, _ ->
            throw RuntimeUnavailable("No trained Theme author is installed")
        }
        assertEquals(RunStatus.BLOCKED, result.status)
        assertEquals(request, result.request)
        assertTrue(result.themes.isEmpty())
    }

    @Test
    fun cancellingAnAlreadySelectedQueueItemSkipsItWithoutOpeningAModel() {
        val workspace = DurableWorkspace(folder.newFolder())
        val queued = workspace.create(CreationRequest(ThemeInput(), seed = 1))
        workspace.cancel(queued.id)
        val result = CreationExecutor(workspace, taxonomy).execute(queued.id, ExecutionSignal {}) { _, _ ->
            error("A cancelled job must never open its model")
        }
        assertEquals(RunStatus.CANCELLED, result.status)
    }

    @Test
    fun aRandomMaleIsOutsideTheThemeSpecifiedCount() {
        val theme = reference(RefRole.THEME)
        val character = reference(RefRole.CHARACTER)
        val male = reference(RefRole.CHARACTER, "alternate")
        val cast = ThemeCast(
            theme.asset.id, 1, listOf(ThemeSubject("lead", character.asset.id, "formal armor")),
            "second",
        )
        val chosen = cast.freeze(listOf(theme, character, male), listOf(male.asset), kotlin.random.Random(12))
        assertEquals(2, chosen.size)
        assertEquals(1, cast.specifiedCount)
        assertEquals(male.asset.id, chosen.last().characterAuthority)
        assertEquals(null, chosen.last().clothingOverride)
    }

    @Test
    fun animationUsesAndPersistsTheActualPreviousLastFrame() {
        val workspace = DurableWorkspace(folder.newFolder())
        val request = CreationRequest(
            VideoInput(Mode.ANIMATION, "A quiet scene followed by a reveal", emptyList()),
            seed = 2026,
        )
        val first = Shot("arrival", 3000, "An orchid-lined doorway")
        val second = Shot("reveal", 6000, "The heroine turns toward the stage", previousShotId = first.id)
        val session = RecordingSession(animationPlan = listOf(first, second))
        val queued = workspace.create(request)
        val completed = CreationExecutor(workspace, taxonomy).execute(queued.id, ExecutionSignal {}) { _, _ -> session }
        assertEquals(RunStatus.COMPLETE, completed.status)
        assertEquals(listOf(first, second), completed.plannedShots)
        assertEquals(listOf(null, completed.segments.first().lastFrame), session.continuations)
        assertEquals("video/mp4", completed.video?.mediaType)
    }

    @Test
    fun creatureCatalogueKeepsFiveDesignsInOneIntegratedAsset() {
        val workspace = DurableWorkspace(folder.newFolder())
        val creation = CreationRequest(
            OriginalInput(Mode.CREATURE, "Alicorn concepts", presentation = OriginalPresentation.CATALOGUE),
            seed = 301,
        )
        val session = RecordingSession(originalPresentation = OriginalPresentation.CATALOGUE)
        val queued = workspace.create(creation)
        val completed = CreationExecutor(workspace, taxonomy).execute(queued.id, ExecutionSignal {}) { _, _ -> session }
        assertEquals(RunStatus.COMPLETE, completed.status)
        assertEquals(5, completed.designs.single().state.subjects.size)
        assertEquals(1, completed.independentImages.size)
        assertEquals(1, session.rendered.size)
        assertTrue(completed.phases.isEmpty())
    }

    @Test
    fun themeIntensityRetainsLegacyNumbersAndPreciseOpenEndedValues() {
        val axes = Json.decodeFromString<ThemeAxes>(
            """{"beauty":180.1234567890123456789,"eroticism":0,"tension":"420.25"}""",
        )
        assertEquals("180.1234567890123456789", axes.badassness?.exact)
        assertEquals("0", axes.eroticism?.exact)
        assertEquals("420.25", axes.tension?.exact)
        val encoded = Json.encodeToString(ThemeAxes.serializer(), axes)
        assertTrue(encoded.contains("\"badassness\""))
        assertFalse(encoded.contains("\"beauty\""))
        assertEquals(axes, Json.decodeFromString<ThemeAxes>(encoded))
    }

    @Test
    fun themeControlsRemainExactAndTravelIntoEachThemeAndItsSheetRequest() {
        val root = folder.newFolder()
        val workspace = DurableWorkspace(root)
        val axes = ThemeAxes(ThemeIntensity("12.34567890123456789"), ThemeIntensity("0"), null)
        val input = ThemeInput(direction = "Visual theme", axes = axes, keywords = listOf("light"))
        val run = workspace.create(CreationRequest(input, seed = 127))
        var supplied: ThemeInput? = null
        val fixture = object : CreationSession by RecordingSession() {
            override fun themeUniverse() = ThemeUniverse(ThemeAtomPool("fixture", listOf(ThemeAtom("a", "stone"))), 1)
            override fun fuseThemeAtoms(draw: AtomDraw, signal: ExecutionSignal) = emptyList<HeavyAtom>()
            override fun synthesizeThemes(
                input: ThemeInput, references: List<Reference>, draw: AtomDraw,
                heavyAtoms: List<HeavyAtom>, signal: ExecutionSignal,
            ): List<ThemeDesign> {
                supplied = input
                return List(5) { index ->
                    ThemeDesign(
                        "fixture-$index", "Theme $index", "Test specification $index",
                        mapOf(
                            DesignField.COMPOSITION to VisualFact("Composition $index"),
                            DesignField.ENVIRONMENT to VisualFact("Environment $index"),
                            DesignField.POSE to VisualFact("Pose $index"),
                            DesignField.MATERIALS to VisualFact("Material $index"),
                        ),
                        draw.atoms.map { it.id }, input.keywords,
                    )
                }
            }
        }
        val completed = CreationExecutor(workspace, taxonomy).execute(run.id, ExecutionSignal {}) { _, _ -> fixture }
        assertEquals(RunStatus.COMPLETE, completed.status)
        assertEquals(input, supplied)
        val restored = DurableWorkspace(root).read(run.id)
        assertEquals(5, restored.themes.size)
        assertTrue(restored.themes.all { it.requestedAxes == axes })
        val sheet = SheetInput(Mode.THEME_SHEET, theme = restored.themes.first())
        val serialized = Json.encodeToString(SheetInput.serializer(), sheet)
        assertEquals(axes, Json.decodeFromString<SheetInput>(serialized).theme?.requestedAxes)
        assertEquals(null, axes.tension)
    }

    @Test
    fun historicalThemeTensionRemainsIndependentWhileNewThemeControlsAreVersioned() {
        val old = Json.decodeFromString<ThemeInput>("""{"axes":{"beauty":"2.2","tension":"4.1"}}""")
        assertEquals(TensionTreatment.LEGACY_INDEPENDENT, old.tensionTreatment)
        assertEquals("4.1", old.axes?.tension?.exact)
        val next = ThemeInput(axes = ThemeAxes(ThemeIntensity("2.2")),
            tensionTreatment = TensionTreatment.FROM_BADASSNESS, historicalTension = ThemeIntensity("4.1"))
        assertEquals(next, Json.decodeFromString<ThemeInput>(Json.encodeToString(ThemeInput.serializer(), next)))
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            next.copy(axes = old.axes)
        }
    }

    @Test
    fun creativeScoresCannotLeakIntoAnUnapprovedOriginal() {
        val character = CharacterInput(listOf("Moth","Orchid"),
            scores = mapOf(OriginalScore.CONCEPT_EXPRESSION to "3.125", OriginalScore.MORPHOLOGICAL_DIVERGENCE to "0"))
        assertEquals("3.125", character.scores[OriginalScore.CONCEPT_EXPRESSION])
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            OriginalInput(Mode.CREATURE, scores = mapOf(OriginalScore.MORPHOLOGICAL_DIVERGENCE to "2"))
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            OriginalInput(Mode.OUTFIT, scores = mapOf(OriginalScore.OUTFIT_COVERAGE to "invalid"))
        }
        CreationRequest(OriginalInput(Mode.OUTFIT), seed = 12).validateForStart()
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            CreationRequest(OriginalInput(Mode.OUTFIT, operation = OriginalOperation.ALTER), seed = 12).validateForStart()
        }
    }

    private fun reference(role: RefRole, id: String = role.name) =
        Reference(role, AssetRef(id, AssetSource.DOCUMENT, "content://references/$id", "$id.png"))
}

private class RecordingSession(
    private var interruptAfter: Int? = null,
    private val animationPlan: List<Shot>? = null,
    private val originalPresentation: OriginalPresentation? = null,
) : CreationSession {
    override val model = ModelIdentity("1".repeat(64), "2".repeat(64), "3".repeat(64))
    var prepared = 0
    val rendered = mutableListOf<ImageRenderRequest>()
    val removed = mutableSetOf<ContentArtifact>()
    val continuations = mutableListOf<ContentArtifact?>()
    override fun close() = Unit

    override fun prepare(request: PreparationRequest, signal: ExecutionSignal): List<PreparedDesign> {
        prepared++
        val tensor = ConditioningTensor(ContentArtifact("f".repeat(64), "application/octet-stream", 4), listOf(1), TensorType.FLOAT32)
        val bindings = request.creation.references.map { ConditionedReference(it.asset.id, it.role, it.subject, it.region, it.priority) }
        val packet = ConditioningPacket(model, mapOf("design_features" to tensor), bindings)
        return List(request.designCount) { index ->
            val fields = DesignField.entries.take(8).associateWith { VisualFact("Prepared feature ${it.name} $index") }
            val views = if (request.creation.mode == Mode.CHARACTER) CharacterView.entries else emptyList()
            val subjects = List(if (originalPresentation == OriginalPresentation.CATALOGUE) 5 else 1) {
                DesignSubject("design-$index-$it", fields)
            }
            PreparedDesign(DesignState(subjects, emptyMap(), views, originalPresentation), packet)
        }
    }

    override fun projectEdits(request: CreationRequest, baseline: PreparedDesign, edited: DesignState, signal: ExecutionSignal) =
        baseline.copy(state = edited)

    override fun render(request: ImageRenderRequest, signal: ExecutionSignal): EvaluatedImage {
        if (rendered.size == interruptAfter) {
            interruptAfter = null
            throw InterruptedException()
        }
        rendered += request
        val artifact = ContentArtifact(rendered.size.toString(16).padStart(64, '0'), "image/png", 100)
        val dimensions = if (originalPresentation == OriginalPresentation.CATALOGUE) ImageDimensions(1920, 1080) else null
        return EvaluatedImage(artifact, QualityAssessment(rendered.size / 100f, true, true), dimensions)
    }

    override fun removeUnretained(artifact: ContentArtifact) { removed += artifact }
    override fun enhancementChains(creation: CreationRequest) = emptyList<String>()
    override fun enhance(creation: CreationRequest, source: EvaluatedImage, chain: String, signal: ExecutionSignal) = error("Unexpected enhancement")
    override fun correct(request: ImageRenderRequest, source: EvaluatedImage, defect: VisualDefect, signal: ExecutionSignal) = error("Unexpected correction")
    override fun themeUniverse() = error("Unexpected roulette")
    override fun fuseThemeAtoms(draw: AtomDraw, signal: ExecutionSignal) = error("Unexpected Theme atom fusion")
    override fun synthesizeThemes(
        input: ThemeInput, references: List<Reference>, draw: AtomDraw, heavyAtoms: List<HeavyAtom>, signal: ExecutionSignal,
    ) = error("Unexpected Theme synthesis")
    override fun renderShot(
        creation: CreationRequest, shot: Shot, continuation: ContentArtifact?, signal: ExecutionSignal,
    ): VideoSegment {
        checkNotNull(animationPlan)
        continuations += continuation
        val index = continuations.size.toString(16)
        return VideoSegment(
            ContentArtifact(index.padStart(64, 'a'), "video/mp4", 125),
            ContentArtifact(index.padStart(64, 'b'), "image/png", 100),
        )
    }
    override fun planShots(creation: CreationRequest, signal: ExecutionSignal) = checkNotNull(animationPlan)
    override fun finishVideo(
        timeline: VideoInput, segments: List<VideoSegment>, signal: ExecutionSignal,
    ): ContentArtifact {
        require(segments.size == timeline.shots.size)
        return ContentArtifact("c".repeat(64), "video/mp4", 250)
    }
}
