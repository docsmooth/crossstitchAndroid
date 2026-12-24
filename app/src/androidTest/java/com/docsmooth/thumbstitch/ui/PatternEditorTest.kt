package com.docsmooth.thumbstitch.ui

import android.content.Context
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.test.espresso.Espresso.pressBack
import com.docsmooth.thumbstitch.R
import com.docsmooth.thumbstitch.MainActivity
import com.docsmooth.thumbstitch.persistence.BuiltInPatterns
import com.docsmooth.thumbstitch.persistence.LocalProgressRepository
import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.BoardPoint
import com.docsmooth.thumbstitch.domain.GameplayMode
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.StitchAcceptancePolicy
import com.docsmooth.thumbstitch.domain.StitchConnection
import com.docsmooth.thumbstitch.persistence.SavedProgress
import com.docsmooth.thumbstitch.persistence.SaveReplacementConfirmation
import com.docsmooth.thumbstitch.persistence.UnvalidatedSaveException
import com.docsmooth.thumbstitch.persistence.ProgressRepository
import com.docsmooth.thumbstitch.persistence.ProjectSummary
import com.docsmooth.thumbstitch.persistence.ProjectProgressRepository
import com.docsmooth.thumbstitch.persistence.CheckpointSummary
import com.docsmooth.thumbstitch.domain.CheckpointKind
import com.docsmooth.thumbstitch.persistence.PatternParser
import com.docsmooth.thumbstitch.rendering.FabricColor
import com.docsmooth.thumbstitch.rendering.BoardViewport
import com.docsmooth.thumbstitch.rendering.PatternGrid
import com.docsmooth.thumbstitch.rendering.ScreenPoint
import com.docsmooth.thumbstitch.rendering.fitBoard
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.StringReader
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

class MainActivityNavigationTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainScreenShowsBrandIconAndKeepsWordmarkOnOneLine() {
        rule.onNodeWithContentDescription("ThumbStitch app icon").assertExists()
        assertTrue(rule.activity.getDrawable(R.mipmap.ic_launcher) is AdaptiveIconDrawable)
        assertTrue(rule.activity.getDrawable(R.mipmap.ic_launcher_round) is AdaptiveIconDrawable)
        val textLayoutResults = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText("ThumbStitch")
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
                it(textLayoutResults)
            }
        assertEquals(1, textLayoutResults.single().lineCount)
        assertFalse(textLayoutResults.single().hasVisualOverflow)
    }

    @Test
    fun reopensExistingProjectAndRestoresCheckpointAndRecovery() {
        val context = rule.activity.applicationContext
        val repository = LocalProgressRepository(context.filesDir)
        val preferences = context.getSharedPreferences("project_menu", Context.MODE_PRIVATE)
        val previousProjectId = preferences.getString("last_project_id", null)
        val pattern = BuiltInPatterns(context.assets).loadHeart()
        val projectName = "Checkpoint test ${UUID.randomUUID()}"
        val checkpointName = "First stitch leg"
        val cell = CellPosition(7, 7)
        val board = rule.onNodeWithContentDescription(
            context.getString(R.string.pattern_grid_description, pattern.name, pattern.width, pattern.height),
        )

        fun chooseHeart() {
            rule.onNodeWithText("Choose a pattern").performScrollTo().performClick()
            rule.onNodeWithText(pattern.name).performClick()
        }

        fun backToMain() {
            rule.onNodeWithContentDescription("Quick Settings").performClick()
            rule.onNodeWithText("Back to main screen").performScrollTo().performClick()
            rule.onNodeWithText("Continue").assertExists()
        }

        fun stitch(connection: StitchConnection) {
            val size = board.fetchSemanticsNode().size
            val padding = minOf(with(rule.density) { 48.dp.toPx() }, size.width / 4f, size.height / 4f)
            val layout = fitBoard(size.width.toFloat(), size.height.toFloat(), pattern.width, pattern.height, padding)
            val start = cell.intersection(connection.start)
            val end = cell.intersection(connection.end)
            board.performTouchInput {
                swipe(
                    Offset(layout.left + start.column * layout.cellSize, layout.top + start.row * layout.cellSize),
                    Offset(layout.left + end.column * layout.cellSize, layout.top + end.row * layout.cellSize),
                    durationMillis = 300,
                )
            }
        }

        fun assertConnections(projectId: String, vararg expected: StitchConnection) {
            val progress = repository.loadProject(projectId, pattern).progress
            assertEquals(mapOf(cell to expected.toSet()), progress.cells.mapValues { it.value.connections })
        }

        try {
            chooseHeart()
            rule.onNodeWithText("New project").performScrollTo().performClick()
            rule.onNodeWithText("Project name").performTextInput(projectName)
            rule.onNodeWithText("Start project").performScrollTo().performClick()
            board.assertIsDisplayed()
            val projectId = repository.listProjects().single { it.displayName == projectName }.projectId
            stitch(StitchConnection.BACKSLASH)
            backToMain()
            assertConnections(projectId, StitchConnection.BACKSLASH)

            rule.onNodeWithText("Save progress").performScrollTo().performClick()
            rule.onNodeWithText("Name (optional)").performTextInput(checkpointName)
            rule.onNodeWithText("Save").performClick()
            rule.onNodeWithText("Progress saved.").assertExists()
            val source = repository.listCheckpoints(projectId).single()
            assertEquals(checkpointName, source.displayName)
            assertEquals(CheckpointKind.MANUAL, source.checkpointKind)

            rule.onNodeWithText("Continue").performScrollTo().performClick()
            stitch(StitchConnection.SLASH)
            backToMain()
            assertConnections(projectId, StitchConnection.BACKSLASH, StitchConnection.SLASH)

            chooseHeart()
            rule.onNodeWithText(projectName).performScrollTo().performClick()
            board.assertIsDisplayed()
            rule.onNodeWithText("Continue").assertDoesNotExist()
            backToMain()
            assertConnections(projectId, StitchConnection.BACKSLASH, StitchConnection.SLASH)

            rule.onNodeWithText("Load progress").performScrollTo().performClick()
            rule.onNodeWithText(checkpointName, substring = true).performScrollTo().performClick()
            rule.onNodeWithText("Restore").performClick()
            rule.onNodeWithText("Saved progress restored. Previous work was kept as a recovery point.").assertExists()
            assertConnections(projectId, StitchConnection.BACKSLASH)
            val checkpoints = repository.listCheckpoints(projectId)
            assertTrue(source in checkpoints)
            val recovery = checkpoints.single { it.checkpointKind == CheckpointKind.RECOVERY }

            rule.onNodeWithText("Load progress").performScrollTo().performClick()
            rule.onNodeWithText(checkpointName, substring = true).performScrollTo().assertIsDisplayed()
            rule.onNodeWithText(requireNotNull(recovery.displayName), substring = true).performScrollTo().performClick()
            rule.onNodeWithText("Restore").performClick()
            rule.onNodeWithText("Saved progress restored. Previous work was kept as a recovery point.").assertExists()
            assertConnections(projectId, StitchConnection.BACKSLASH, StitchConnection.SLASH)

            chooseHeart()
            rule.onNodeWithText("Delete $projectName").performScrollTo().performClick()
            rule.onNodeWithText("Delete project").performClick()
            rule.onNodeWithText("Deleted project: $projectName").assertExists()
        } finally {
            rule.runOnIdle {
                repository.listProjects().singleOrNull { it.displayName == projectName }?.let {
                    repository.deleteProject(it.projectId, pattern)
                }
                check(preferences.edit().putString("last_project_id", previousProjectId).commit())
            }
        }
    }

    @Test
    fun opensEditorAndReturnsToMainScreen() {
        val projectName = "Navigation test ${System.nanoTime()}"
        rule.onNodeWithText("Choose a pattern").performScrollTo().performClick()
        rule.onNodeWithText("Heart").performClick()
        rule.onNodeWithText("New project").performScrollTo().performClick()
        rule.onNodeWithText("Project name").performTextInput(projectName)
        rule.onNodeWithText("Start project").performScrollTo().performClick()
        rule.onNodeWithText("Thread:", substring = true).assertExists()
        rule.activityRule.scenario.recreate()
        rule.onNodeWithText("Thread:", substring = true).assertExists()
        rule.onNodeWithContentDescription("Quick Settings").performClick()
        rule.onNodeWithText("Save progress").performScrollTo().performClick()
        rule.onNodeWithText("Progress saved.").assertExists()
        rule.onNodeWithContentDescription("Quick Settings").performClick()
        rule.onNodeWithText("Back to main screen").performScrollTo().performClick()
        rule.onNodeWithText("Continue").assertExists()
        rule.onNodeWithText("Save progress").performScrollTo().performClick()
        rule.onNodeWithText("Name (optional)").performTextInput("Before changes")
        rule.onNodeWithText("Save", substring = false).performClick()
        rule.onNodeWithText("Progress saved.").assertExists()
        rule.onNodeWithText("Load progress").performScrollTo().performClick()
        rule.onNodeWithText("Before changes", substring = true).performScrollTo().performClick()
        rule.onNodeWithText("Restore", substring = false).performClick()
        rule.onNodeWithText("Saved progress restored. Previous work was kept as a recovery point.").assertExists()
        rule.onNodeWithText("Choose a pattern").performScrollTo().performClick()
        rule.onNodeWithText("Heart").performClick()
        rule.onNodeWithText("Delete $projectName").performScrollTo().performClick()
        rule.onNodeWithText("Delete project").performClick()
        rule.onNodeWithText("Deleted project: $projectName").assertExists()
    }

    @Test
    fun continueRejectsUnavailableRevisionAndPreservesProjectAndCheckpoints() {
        rule.waitForIdle()
        val context = rule.activity.applicationContext
        val bundled = BuiltInPatterns(context.assets).loadHeart()
        val unavailable = bundled.copy(revision = bundled.revision + 1)
        val repository = LocalProgressRepository(context.filesDir)
        val selection = File(context.filesDir, ".last-project")
        val previousSelection = selection.takeIf { it.exists() }?.readBytes()
        val color = unavailable.palette.first().id
        val progress = PatternProgress(unavailable).withStitch(CellPosition(0, 0), StitchConnection.SLASH, color)
        val project = repository.createProject(unavailable, "Unavailable revision test", SavedProgress(progress, color))

        fun projectFiles() = requireNotNull(context.filesDir.listFiles { file ->
            (file.name.startsWith("project-") || file.name.startsWith("checkpoint-")) &&
                project.projectId in file.name
        })

        try {
            val working = repository.openProject(project.projectId, unavailable)
            repository.createCheckpoint(project.projectId, "Before changes", working.copy(selectedColorId = null))
            val originals = projectFiles().associate { it.name to it.readBytes() }
            assertEquals(2, originals.size)

            rule.activityRule.scenario.recreate()
            val unavailableMessage = context.getString(R.string.project_pattern_unavailable)
            rule.onNodeWithText(unavailableMessage).assertExists()
            rule.onNodeWithText(context.getString(R.string.continue_button)).performScrollTo().performClick()
            rule.onNodeWithText(unavailableMessage).assertExists()
            rule.onNodeWithText(context.getString(R.string.continue_stitching)).assertExists()
            rule.onNodeWithText("Thread:", substring = true).assertDoesNotExist()

            val after = projectFiles().associateBy { it.name }
            assertEquals(originals.keys, after.keys)
            originals.forEach { (name, bytes) ->
                assertArrayEquals(name, bytes, after.getValue(name).readBytes())
            }
        } finally {
            try {
                projectFiles().forEach { assertTrue("Could not remove ${it.name}", it.delete()) }
            } finally {
                if (previousSelection != null) {
                    selection.writeBytes(previousSelection)
                } else if (selection.exists()) {
                    assertTrue("Could not remove test project selection", selection.delete())
                }
            }
        }
    }
}

class PatternEditorTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun checkpointsCanBeNamedAndRestoreRequiresConfirmation() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val pattern = BuiltInPatterns(context.assets).loadHeart()
        val project = ProjectSummary("one", pattern.id, pattern.revision, "Project", 1, 1)
        val checkpoint = CheckpointSummary("checkpoint", "one", pattern.id, pattern.revision, "Before", 1, CheckpointKind.MANUAL)
        var savedName: String? = "not saved"
        var restored: CheckpointSummary? = null
        rule.setContent {
            ThumbStitchTheme {
                LaunchScreen(
                    patterns = listOf(pattern),
                    selectedPattern = pattern,
                    selectedProject = project,
                    projects = listOf(project),
                    savedProgress = null,
                    errorMessage = null,
                    statusMessage = null,
                    onOpenProject = { false },
                    onCreateProject = { _, _, _ -> false },
                    onDeleteProject = {},
                    onContinue = {},
                    quickSettings = QuickSettingsState(),
                    onQuickSettingsChange = {},
                    checkpoints = listOf(checkpoint),
                    onSaveCheckpoint = { savedName = it; true },
                    onListCheckpoints = { true },
                    onRestoreCheckpoint = { restored = it; true },
                )
            }
        }
        rule.onNodeWithText("Save progress").performScrollTo().performClick()
        rule.onNodeWithText("Save", substring = false).performClick()
        rule.runOnIdle { assertNull(savedName) }
        rule.onNodeWithText("Load progress").performScrollTo().performClick()
        rule.onNodeWithText("Before", substring = true).performScrollTo().performClick()
        rule.onNodeWithText("Cancel").performClick()
        rule.runOnIdle { assertNull(restored) }
        rule.onNodeWithText("Before", substring = true).performScrollTo().performClick()
        rule.onNodeWithText("Restore", substring = false).performClick()
        rule.runOnIdle { assertEquals(checkpoint, restored) }
    }

    @Test
    fun selectedProjectShowsEmptyCheckpointsAndKeepsFailedActionsRetryable() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val pattern = BuiltInPatterns(context.assets).loadHeart()
        val project = ProjectSummary("one", pattern.id, pattern.revision, "Project", 1, 1)
        val checkpointName = "Retry checkpoint"
        val checkpoint = CheckpointSummary(
            "checkpoint", project.projectId, pattern.id, pattern.revision, checkpointName, 1, CheckpointKind.MANUAL,
        )
        val saveError = "Could not save this checkpoint."
        val restoreError = "Could not restore this checkpoint."
        val saved = context.getString(R.string.checkpoint_saved)
        val restored = context.getString(R.string.checkpoint_restored)
        val error = mutableStateOf<String?>(null)
        val status = mutableStateOf<String?>(null)
        val checkpoints = mutableStateOf<List<CheckpointSummary>>(emptyList())
        val saveAttempts = mutableListOf<String?>()
        val restoreAttempts = mutableListOf<CheckpointSummary>()
        rule.setContent {
            ThumbStitchTheme {
                LaunchScreen(
                    patterns = listOf(pattern),
                    selectedPattern = pattern,
                    selectedProject = project,
                    projects = listOf(project),
                    savedProgress = null,
                    errorMessage = error.value,
                    statusMessage = status.value,
                    onOpenProject = { false },
                    onCreateProject = { _, _, _ -> false },
                    onDeleteProject = {},
                    onContinue = {},
                    quickSettings = QuickSettingsState(),
                    onQuickSettingsChange = {},
                    checkpoints = checkpoints.value,
                    onListCheckpoints = { true },
                    onSaveCheckpoint = { name ->
                        saveAttempts += name
                        val success = saveAttempts.size > 1
                        error.value = if (success) null else saveError
                        status.value = if (success) saved else null
                        if (success) checkpoints.value = listOf(checkpoint)
                        success
                    },
                    onRestoreCheckpoint = {
                        restoreAttempts += it
                        val success = restoreAttempts.size > 1
                        error.value = if (success) null else restoreError
                        status.value = if (success) restored else null
                        success
                    },
                )
            }
        }

        val checkpointList = rule.onNodeWithText("Saved progress")
        rule.onNodeWithText("Load progress").performScrollTo().performClick()
        checkpointList.assertIsDisplayed()
        rule.onNodeWithText("No saved progress yet.").assertIsDisplayed()
        rule.onNodeWithText("Restore").assertDoesNotExist()
        pressBack()
        checkpointList.assertDoesNotExist()

        rule.onNodeWithText("Save progress").performScrollTo().performClick()
        rule.onNodeWithText("Name (optional)").performTextInput(checkpointName)
        rule.onNodeWithText("Save").performClick()
        rule.onNodeWithText(saveError).assertIsDisplayed()
        rule.onNodeWithText(saved).assertDoesNotExist()
        rule.onNodeWithText("Save").performClick()
        rule.onNodeWithText("Name (optional)").assertDoesNotExist()
        rule.onNodeWithText(saved).assertExists()
        rule.runOnIdle { assertEquals(listOf(checkpointName, checkpointName), saveAttempts) }

        rule.onNodeWithText("Load progress").performScrollTo().performClick()
        val checkpointRow = rule.onNodeWithText(checkpointName, substring = true)
        checkpointRow.performScrollTo().performClick()
        rule.onNodeWithText("Restore").performClick()
        checkpointList.assertIsDisplayed()
        checkpointRow.assertIsDisplayed()
        rule.onNodeWithText(restoreError).assertIsDisplayed()
        rule.onNodeWithText(restored).assertDoesNotExist()
        checkpointRow.performClick()
        rule.onNodeWithText("Restore").performClick()
        checkpointList.assertDoesNotExist()
        rule.onNodeWithText(restored).assertExists()
        rule.runOnIdle { assertEquals(listOf(checkpoint, checkpoint), restoreAttempts) }
    }

    @Test
    fun brandWordmarkFitsBesideIconAtDifferentWidthsAndFontScales() {
        val width = mutableStateOf(240.dp)
        val fontScale = mutableStateOf(1f)
        rule.setContent {
            val density = LocalDensity.current.density
            val context = LocalContext.current
            val pattern = remember(context) { BuiltInPatterns(context.assets).loadHeart() }
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale.value)) {
                ThumbStitchTheme {
                    LaunchScreen(
                        patterns = listOf(pattern),
                        selectedPattern = pattern,
                        selectedProject = null,
                        projects = emptyList(),
                        savedProgress = null,
                        errorMessage = null,
                        statusMessage = null,
                        onOpenProject = { false },
                        onCreateProject = { _, _, _ -> false },
                        onDeleteProject = {},
                        onContinue = {},
                        quickSettings = QuickSettingsState(),
                        onQuickSettingsChange = {},
                        modifier = Modifier.size(width.value, 700.dp),
                    )
                }

            }
        }

        for (screenWidth in listOf(240.dp, 320.dp)) {
            for (scale in listOf(1f, 2f)) {
                rule.runOnIdle {
                    width.value = screenWidth
                    fontScale.value = scale
                }
                val icon = rule.onNodeWithContentDescription("ThumbStitch app icon").fetchSemanticsNode()
                val wordmark = rule.onNodeWithText("ThumbStitch")
                val textLayoutResults = mutableListOf<TextLayoutResult>()
                wordmark.performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
                    it(textLayoutResults)
                }
                val text = textLayoutResults.single()
                assertEquals(1, text.lineCount)
                assertFalse(text.hasVisualOverflow)
                val textBounds = wordmark.fetchSemanticsNode().boundsInRoot
                assertTrue(icon.boundsInRoot.right <= textBounds.left)
                assertTrue(icon.boundsInRoot.center.y in textBounds.top..textBounds.bottom)
            }
        }
    }

    @Test
    fun patternChooserShowsOnlyItsProjectsAndCanStartNewProject() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val pattern = BuiltInPatterns(context.assets).loadHeart()
        val project = ProjectSummary("one", pattern.id, pattern.revision, "Existing project", 1, 1)
        val other = ProjectSummary("two", "another-pattern", 1, "Other project", 1, 1)
        var createdName: String? = null
        var createdSettings: QuickSettingsState? = null
        var openedProject: ProjectSummary? = null
        rule.setContent {
            ThumbStitchTheme {
                LaunchScreen(
                    patterns = listOf(pattern),
                    selectedPattern = pattern,
                    selectedProject = project,
                    projects = listOf(project, other),
                    savedProgress = null,
                    errorMessage = null,
                    statusMessage = null,
                    onOpenProject = { openedProject = it; true },
                    onCreateProject = { _, name, settings ->
                        createdName = name
                        createdSettings = settings
                        true
                    },
                    onDeleteProject = {},
                    onContinue = {},
                    quickSettings = QuickSettingsState(),
                    onQuickSettingsChange = {},
                )
            }
        }
        rule.onNodeWithText("Choose a pattern").performScrollTo().performClick()
        rule.onNodeWithText("Heart").performClick()
        rule.onNodeWithText("Existing project").assertExists().performClick()
        rule.runOnIdle { assertEquals(project, openedProject) }
        rule.onNodeWithText("Choose a pattern").performScrollTo().performClick()
        rule.onNodeWithText("Heart").performClick()
        rule.onNodeWithText("Other project").assertDoesNotExist()
        rule.onNodeWithText("New project").performScrollTo().performClick()
        rule.onNodeWithText("Project name").performTextInput("  New project name  ")
        rule.onNodeWithText(context.getString(R.string.gameplay_mode_choice_hint)).assertExists()
        rule.onNodeWithText("Gameplay").performScrollTo().performClick()
        rule.onNodeWithText("Strict assist").performScrollTo().performClick()
        rule.onNodeWithText("Start project").performScrollTo().performClick()
        rule.runOnIdle {
            assertEquals("New project name", createdName)
            assertEquals(GameplayMode.SPLIT_SCREEN_EMOJI_KEY, createdSettings?.gameplayMode)
            assertEquals(StitchAcceptancePolicy.STRICT_ASSIST, createdSettings?.acceptancePolicy)
        }
    }

    @Test
    fun deletingProjectRequiresConfirmationAndCanBeCancelled() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val pattern = BuiltInPatterns(context.assets).loadHeart()
        val project = ProjectSummary("one", pattern.id, pattern.revision, "My project", 1, 1)
        var deleted: ProjectSummary? = null
        rule.setContent {
            ThumbStitchTheme {
                LaunchScreen(
                    patterns = listOf(pattern),
                    selectedPattern = pattern,
                    selectedProject = project,
                    projects = listOf(project),
                    savedProgress = null,
                    errorMessage = null,
                    statusMessage = null,
                    onOpenProject = { false },
                    onCreateProject = { _, _, _ -> false },
                    onDeleteProject = { deleted = it },
                    onContinue = {},
                    quickSettings = QuickSettingsState(),
                    onQuickSettingsChange = {},
                )
            }
        }
        rule.onNodeWithText("Choose a pattern").performScrollTo().performClick()
        rule.onNodeWithText("Heart").performClick()
        rule.onNodeWithText("Delete My project").performScrollTo().performClick()
        rule.onNodeWithText("Permanently delete My project, all its checkpoints, and any preserved local copies? This cannot be undone.").assertExists()
        rule.onNodeWithText("Cancel").performClick()
        rule.runOnIdle { assertNull(deleted) }
        rule.onNodeWithText("Delete My project").performScrollTo().performClick()
        rule.onNodeWithText("Delete project").performClick()
        rule.runOnIdle { assertEquals(project, deleted) }
    }

    @Test
    fun duplicateProjectNamesAreDistinguishedBeforeDeletion() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val pattern = BuiltInPatterns(context.assets).loadHeart()
        val first = ProjectSummary("first-id", pattern.id, pattern.revision, "Same name", 1, 1)
        val second = ProjectSummary("second-id", pattern.id, pattern.revision, "Same name", 1, 1)
        var deleted: ProjectSummary? = null
        rule.setContent {
            ThumbStitchTheme {
                LaunchScreen(
                    patterns = listOf(pattern),
                    selectedPattern = pattern,
                    selectedProject = first,
                    projects = listOf(first, second),
                    savedProgress = null,
                    errorMessage = null,
                    statusMessage = null,
                    onOpenProject = { false },
                    onCreateProject = { _, _, _ -> false },
                    onDeleteProject = { deleted = it },
                    onContinue = {},
                    quickSettings = QuickSettingsState(),
                    onQuickSettingsChange = {},
                )
            }
        }
        rule.onNodeWithText("Choose a pattern").performScrollTo().performClick()
        rule.onNodeWithText("Heart").performClick()
        rule.onNodeWithText("Delete Same name (second-id)").performScrollTo().performClick()
        rule.onNodeWithText("Permanently delete Same name (second-id), all its checkpoints, and any preserved local copies? This cannot be undone.").assertExists()
        rule.onNodeWithText("Delete project").performClick()
        rule.runOnIdle { assertEquals(second, deleted) }
    }

    private fun freeformColorLabel(pattern: Pattern, colorIndex: Int): String {
        val emoji = EmojiRandomizer.getEmojiForColor(colorIndex, EmojiRandomizer.patternSeed(pattern.id))
        val color = pattern.palette.first { it.id == colorIndex.toString() }
        return "$emoji ${color.name}"
    }

    @Test
    fun appThemeProvidesExpressiveMotionAndPreservesBundledTypography() {
        var observedMotion: MotionScheme? = null
        var observedTypography: Typography? = null
        var observedPrimary = androidx.compose.ui.graphics.Color.Unspecified
        var clicked = false
        rule.setContent {
            ThumbStitchTheme {
                observedMotion = MaterialTheme.motionScheme
                observedTypography = MaterialTheme.typography
                observedPrimary = MaterialTheme.colorScheme.primary
                Button(onClick = { clicked = true }) { Text("Theme action") }
            }
        }

        rule.onNodeWithText("Theme action").performClick()
        rule.runOnIdle {
            val typography = requireNotNull(observedTypography)
            assertEquals(MotionScheme.expressive(), observedMotion)
            assertEquals(expressiveLightColorScheme().primary, observedPrimary)
            assertEquals(FontFamily(Font(R.font.dongle_regular)), typography.bodyLarge.fontFamily)
            assertEquals(Typography().bodyLarge.fontSize.value + 6f, typography.bodyLarge.fontSize.value, 0.001f)
            assertEquals(Typography().bodyLarge.lineHeight.value + 6f, typography.bodyLarge.lineHeight.value, 0.001f)
            assertTrue(clicked)
        }
    }

    @Test
    fun splitDividerAndPreviewHeightSettingStayInSyncAndRespectBounds() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val pattern = BuiltInPatterns(context.assets).loadHeart()
        val settings = mutableStateOf(QuickSettingsState(gameplayMode = GameplayMode.SPLIT_SCREEN_EMOJI_KEY))
        val showSettings = mutableStateOf(false)
        rule.setContent {
            SplitScreenPatternEditor(
                pattern = pattern,
                modifier = Modifier.size(320.dp, 600.dp),
                quickSettings = settings.value,
                splitScreenConfig = settings.value.splitScreenConfig,
                onQuickSettingsChange = { settings.value = it },
            )
            if (showSettings.value) {
                QuickSettingsDrawer(
                    state = settings.value,
                    onStateChange = { settings.value = it },
                    onDismiss = { showSettings.value = false },
                )
            }
        }
        val description = context.getString(R.string.pattern_grid_description, pattern.name, pattern.width, pattern.height)
        val divider = rule.onNodeWithContentDescription(context.getString(R.string.split_screen_divider))
        fun heights(): Pair<Int, Int> {
            val boards = rule.onAllNodesWithContentDescription(description)
            return boards[0].fetchSemanticsNode().size.height to boards[1].fetchSemanticsNode().size.height
        }
        val initial = heights()
        rule.runOnIdle { showSettings.value = true }
        rule.onNode(
            hasProgressBarRangeInfo(ProgressBarRangeInfo(0.4f, 0.3f..0.7f)) and
                !hasContentDescription(context.getString(R.string.split_screen_divider)),
        )
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0.6f) }
        rule.runOnIdle { showSettings.value = false }
        val fromSetting = heights()
        assertTrue(fromSetting.first > initial.first)
        assertTrue(fromSetting.second < initial.second)

        divider.performTouchInput { swipe(center, center + Offset(0f, 200f), durationMillis = 300) }
        val dragged = heights()
        assertTrue(dragged.first > fromSetting.first)
        assertTrue(dragged.second < fromSetting.second)
        rule.runOnIdle { assertTrue(settings.value.splitScreenConfig.patternViewHeight > 0.6f) }

        divider.performSemanticsAction(SemanticsActions.SetProgress) { it(0.3f) }
        rule.runOnIdle { assertEquals(0.3f, settings.value.splitScreenConfig.patternViewHeight, 0.001f) }
        divider.performTouchInput { swipe(center, center - Offset(0f, 2000f), durationMillis = 300) }
        rule.runOnIdle { assertEquals(0.3f, settings.value.splitScreenConfig.patternViewHeight, 0.001f) }
    }

    @Test
    fun largePatternPreviewNavigationDoesNotChangeCanvasOrProgress() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val pattern = BuiltInPatterns(context.assets).loadLargeCow()
        val state = SavedProgress(PatternProgress(pattern), pattern.palette.first().id)
        var observed = state
        rule.setContent {
            SplitScreenPatternEditor(
                pattern = pattern,
                modifier = Modifier.size(400.dp, 700.dp),
                initialState = state,
                onSharedStateChange = { observed = it },
            )
        }
        val description = context.getString(R.string.pattern_grid_description, pattern.name, pattern.width, pattern.height)
        val boards = rule.onAllNodesWithContentDescription(description)
        val reference = boards[0]
        val canvas = boards[1]
        fun pixels(node: androidx.compose.ui.test.SemanticsNodeInteraction): List<Int> {
            val image = node.captureToImage().toPixelMap()
            return (0 until image.height).flatMap { y -> (0 until image.width).map { x -> image[x, y].toArgb() } }
        }
        val beforePreview = pixels(reference)
        val beforeCanvas = pixels(canvas)
        val size = reference.fetchSemanticsNode().size
        val center = Offset(size.width / 2f, size.height / 2f)
        reference.performTouchInput {
            swipe(center - Offset(30f, 30f), center + Offset(30f, 30f), durationMillis = 300)
        }
        assertEquals(beforePreview, pixels(reference))
        reference.performTouchInput {
            down(0, center - Offset(25f, 0f))
            down(1, center + Offset(25f, 0f))
            moveTo(0, center - Offset(200f, 0f))
            moveTo(1, center + Offset(200f, 0f))
            move()
            up(0)
            up(1)
        }
        assertNotEquals(beforePreview, pixels(reference))
        val padding = minOf(with(rule.density) { 48.dp.toPx() }, size.width / 4f, size.height / 4f)
        val layout = fitBoard(size.width.toFloat(), size.height.toFloat(), pattern.width, pattern.height, padding)
        val viewport = BoardViewport().navigate(
            layout, pattern.width, pattern.height, size.width.toFloat(), size.height.toFloat(), padding,
            ScreenPoint(center.x, center.y), ScreenPoint(0f, 0f), 8f,
        )
        val cell = layout.cellSize * viewport.zoom
        assertTrue("Zoomed clues should have at least 24dp per cell", cell >= with(rule.density) { 24.dp.toPx() })
        val transform = viewport.transform(layout, pattern.width, pattern.height)
        val nearbyClue = (0 until pattern.height).flatMap { row ->
            (0 until pattern.width).map { column -> CellPosition(row, column) }
        }.filter { pattern.targetColorAt(it) != null }.minBy {
            kotlin.math.abs(it.row - pattern.height / 2) + kotlin.math.abs(it.column - pattern.width / 2)
        }
        val topLeft = transform.boardToScreen(BoardPoint(nearbyClue.column.toFloat(), nearbyClue.row.toFloat()))
        val zoomed = reference.captureToImage().toPixelMap()
        assertTrue((topLeft.y.toInt() + 2 until (topLeft.y + cell).toInt() - 2).any { y ->
            (topLeft.x.toInt() + 2 until (topLeft.x + cell).toInt() - 2).any { x ->
                zoomed[x, y].toArgb() != FabricColor.toArgb()
            }
        })
        assertEquals(beforeCanvas, pixels(canvas))
        rule.runOnIdle {
            assertEquals(state.selectedColorId, observed.selectedColorId)
            assertEquals(state.progress.cells, observed.progress.cells)
            assertEquals(state.progress.longStitches, observed.progress.longStitches)
        }
    }

    @Test
    fun heartOffersFabricAndRedAndRemembersSelection() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val pattern = BuiltInPatterns(context.assets).loadHeart()
        val red = freeformColorLabel(pattern, 1)
        rule.setContent {
            PatternEditor(pattern)
        }

        rule.onNodeWithText("Thread: $red").performClick()
        rule.onNodeWithText(red).assertIsSelected()
        rule.onNodeWithText("Fabric (not stitchable)").performClick()
        rule.onNodeWithText("Thread: Fabric (not stitchable)").performClick()
        rule.onNodeWithText("Fabric (not stitchable)").assertIsSelected()
    }

    @Test
    fun cowShowsItsColorsWithoutUnusedFabric() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val pattern = BuiltInPatterns(context.assets).loadSmallCow()
        val grass = freeformColorLabel(pattern, 1)
        val cow = freeformColorLabel(pattern, 2)
        rule.setContent {
            PatternEditor(pattern)
        }

        rule.onNodeWithText("Thread: $grass").performClick()
        rule.onNodeWithText("Fabric (not stitchable)").assertDoesNotExist()
        rule.onNodeWithText(cow).performClick()
        rule.onNodeWithText("Thread: $cow").performClick()
        rule.onNodeWithText(cow).assertIsSelected()
    }

    @Test
    fun editorRestoresAndSavesAcrossRecreation() {
        val generation = mutableIntStateOf(0)
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val pattern = BuiltInPatterns(context.assets).loadHeart()
        val red = freeformColorLabel(pattern, 1)
        lateinit var directory: File
        rule.setContent {
            val context = LocalContext.current
            directory = remember { File(context.cacheDir, "progress-test-${System.nanoTime()}").apply { mkdirs() } }
            val repository = remember { LocalProgressRepository(directory) }
            remember {
                repository.save(
                    SavedProgress(
                        PatternProgress(pattern).withStitch(CellPosition(0, 0), StitchConnection.SLASH, "1"),
                        "1",
                    ),
                )
            }
            key(generation.intValue) { PatternEditor(pattern, repository = repository) }
        }

        try {
            rule.onNodeWithText("Thread: $red").performClick()
            rule.onNodeWithText("Fabric (not stitchable)").performClick()
            rule.runOnIdle { generation.intValue++ }
            rule.onNodeWithText("Thread: Fabric (not stitchable)").assertExists()
            rule.runOnIdle {
                val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
                val pattern = BuiltInPatterns(context.assets).loadHeart()
                val restored = LocalProgressRepository(directory).load(pattern)!!
                assertEquals(null, restored.selectedColorId)
                assertEquals(setOf(StitchConnection.SLASH), restored.progress.cells[CellPosition(0, 0)]?.connections)
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun editorLocksGameplayModeButPersistsAcceptanceChangesAcrossRecreation() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val pattern = BuiltInPatterns(context.assets).loadHeart()
        val directory = File(context.cacheDir, "mode-progress-test-${System.nanoTime()}").apply { mkdirs() }
        val repository = LocalProgressRepository(directory)
        val projectSettings = QuickSettingsState(
            gameplayMode = GameplayMode.SPLIT_SCREEN_EMOJI_KEY,
            acceptancePolicy = StitchAcceptancePolicy.STRICT_ASSIST,
        )
        val initial = SavedProgress(PatternProgress(pattern), "1").withSettings(projectSettings)
        val project = repository.createProject(pattern, "Gameplay project", initial)
        val editorRepository = ProjectProgressRepository(repository, project.projectId)
        val settings = mutableStateOf(QuickSettingsState())
        val generation = mutableIntStateOf(0)
        try {
            rule.setContent {
                key(generation.intValue) {
                    PatternEditor(
                        pattern,
                        repository = editorRepository,
                        quickSettings = settings.value,
                        onQuickSettingsChange = { settings.value = it },
                    )
                }
            }
            rule.onNodeWithContentDescription(context.getString(R.string.quick_settings_title)).performClick()
            rule.onNodeWithText(context.getString(R.string.gameplay_mode_title)).assertDoesNotExist()
            rule.onNodeWithText(context.getString(R.string.gameplay_mode_option)).assertDoesNotExist()
            rule.onNodeWithText(context.getString(R.string.freeform_policy)).performScrollTo().performClick()
            rule.onNodeWithText(context.getString(R.string.freeform_policy)).assertIsSelected()
            rule.runOnIdle {
                val saved = editorRepository.load(pattern).settings
                assertEquals(GameplayMode.SPLIT_SCREEN_EMOJI_KEY, saved?.gameplayMode)
                assertEquals(StitchAcceptancePolicy.FREEFORM, saved?.acceptancePolicy)
                settings.value = QuickSettingsState()
                generation.intValue++
            }
            rule.onNodeWithContentDescription(context.getString(R.string.split_screen_divider)).assertExists()
            rule.runOnIdle {
                assertEquals(GameplayMode.SPLIT_SCREEN_EMOJI_KEY, settings.value.gameplayMode)
                assertEquals(StitchAcceptancePolicy.FREEFORM, settings.value.acceptancePolicy)
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun interruptedWriteDoesNotReplaceSavedProgressOrCreateAPartialFirstSave() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "progress-test-${System.nanoTime()}").apply { mkdirs() }
        try {
            val pattern = BuiltInPatterns(context.assets).loadHeart()
            val repository = LocalProgressRepository(directory)
            val state = SavedProgress(PatternProgress(pattern), "1")
            repository.save(state)
            val base = directory.listFiles()!!.single()
            val pending = File(base.path + ".new")
            pending.writeText("{")
            assertEquals("1", repository.load(pattern)?.selectedColorId)
            base.delete()
            pending.writeText("{")
            assertNull(repository.load(pattern))
            val rejected = assertThrows(UnvalidatedSaveException::class.java) { repository.save(state) }
            repository.replaceUnvalidated(state, rejected.confirmation)
            assertEquals("1", repository.load(pattern)?.selectedColorId)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun failedSavePausesUntilUserRetriesWithoutAnotherEdit() {
        val attempts = AtomicInteger()
        val generation = mutableIntStateOf(0)
        var saved: SavedProgress? = null
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val pattern = BuiltInPatterns(context.assets).loadHeart()
        val session = EditorSaveSession(SavedProgress(PatternProgress(pattern), "1"))
        val red = freeformColorLabel(pattern, 1)
        val repository = object : ProgressRepository {
            override fun load(pattern: Pattern): SavedProgress? = null
            override fun replaceUnvalidated(state: SavedProgress, confirmation: SaveReplacementConfirmation) {
                throw UnsupportedOperationException()
            }
            override fun save(state: SavedProgress) {
                if (attempts.incrementAndGet() == 1) throw java.io.IOException("Temporary failure")
                saved = state
            }
        }
        rule.setContent {
            key(generation.intValue) { PatternEditor(pattern, repository = repository, editorSession = session) }
        }
        rule.onNodeWithText("Thread: $red").performClick()
        rule.onNodeWithText("Fabric (not stitchable)").performClick()
        rule.onNodeWithText(context.getString(R.string.progress_save_failed_title)).assertExists()
        rule.runOnIdle { generation.intValue++ }
        rule.onNodeWithText(context.getString(R.string.progress_save_failed_title)).assertExists()
        assertEquals(1, attempts.get())
        rule.onNodeWithText(context.getString(R.string.progress_retry)).performClick()
        rule.onNodeWithText("Thread: Fabric (not stitchable)").assertExists()
        rule.runOnIdle {
            assertEquals(2, attempts.get())
            assertNull(saved?.selectedColorId)
        }
    }

    @Test
    fun workingProjectCommitAndContinueReopenOnAndroidStorage() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val directory = java.nio.file.Files.createTempDirectory(context.filesDir.toPath(), "project-test-").toFile()
        try {
            val pattern = BuiltInPatterns(context.assets).loadHeart()
            val repository = LocalProgressRepository(directory)
            val project = repository.createProject(pattern, "Test", SavedProgress(PatternProgress(pattern), "1"))
            val initial = repository.openProject(project.projectId, pattern)
            val snapshot = initial.copy(selectedColorId = null)
            val committed = repository.saveProject(project.projectId, snapshot)
            val restarted = LocalProgressRepository(directory)
            assertEquals(project.projectId, restarted.lastOpenedProjectId())
            val reopened = restarted.openProject(project.projectId, pattern)
            assertEquals(committed.saveSequence, reopened.saveSequence)
            assertNull(reopened.selectedColorId)
            assertNull(reopened.metadata.recoveryWarning)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun autosaveKeepsAnAcceptedIncorrectLegButNotACancelledStroke() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val directory = java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(), "leg-test-").toFile()
        try {
            val pattern = BuiltInPatterns(context.assets).loadSmallCow()
            val cell = (0 until pattern.height).asSequence().flatMap { row ->
                (0 until pattern.width).asSequence().map { CellPosition(row, it) }
            }.first { pattern.targetColorAt(it) != null }
            val wrongColor = pattern.palette.first { it.id != pattern.targetColorAt(cell)?.id }.id
            val repository = LocalProgressRepository(directory)
            val project = repository.createProject(pattern, "Test", SavedProgress(PatternProgress(pattern), wrongColor))
            val editorRepository = ProjectProgressRepository(repository, project.projectId)
            rule.setContent { PatternEditor(pattern, repository = editorRepository) }
            val board = rule.onNodeWithContentDescription(
                context.getString(R.string.pattern_grid_description, pattern.name, pattern.width, pattern.height),
            )
            val size = board.fetchSemanticsNode().size
            val padding = minOf(with(rule.density) { 48.dp.toPx() }, size.width / 4f, size.height / 4f)
            val layout = fitBoard(size.width.toFloat(), size.height.toFloat(), pattern.width, pattern.height, padding)
            val start = Offset(layout.left + cell.column * layout.cellSize, layout.top + cell.row * layout.cellSize)
            val end = start + Offset(layout.cellSize, layout.cellSize)
            board.performTouchInput {
                down(start)
                moveTo(end)
                cancel()
            }
            rule.runOnIdle { assertTrue(editorRepository.load(pattern).progress.cells.isEmpty()) }

            board.performTouchInput { swipe(start, end, durationMillis = 300) }
            rule.runOnIdle {
                val reopened = LocalProgressRepository(directory).loadProject(project.projectId, pattern)
                assertEquals(1L, reopened.saveSequence)
                assertEquals(wrongColor, reopened.progress.cells[cell]?.colorId)
                assertEquals(setOf(StitchConnection.BACKSLASH), reopened.progress.cells[cell]?.connections)
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun splitScreenShowsReferenceButNotGuideOnFabricAndKeepsGridAndStitches() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val pattern = BuiltInPatterns(context.assets).loadHeart()
        val coloredCells = (0 until pattern.height).flatMap { row ->
            (0 until pattern.width).mapNotNull { column ->
                CellPosition(row, column).takeIf { pattern.targetColorAt(it) != null }
            }
        }
        val guideCell = coloredCells[0]
        val stitchedCell = coloredCells[1]
        val color = pattern.targetColorAt(stitchedCell)!!
        val state = SavedProgress(
            PatternProgress(pattern).withStitch(stitchedCell, StitchConnection.BACKSLASH, color.id),
            color.id,
        )
        val settings = mutableStateOf(QuickSettingsState(guideOpacity = 0f))
        var observedState = state
        rule.setContent {
            SplitScreenPatternEditor(
                pattern,
                initialState = state,
                quickSettings = settings.value,
                onSharedStateChange = { observedState = it },
            )
        }
        val description = context.getString(
            R.string.pattern_grid_description, pattern.name, pattern.width, pattern.height,
        )

        fun verifyBoards() {
            val boards = rule.onAllNodesWithContentDescription(description)
            val reference = boards[0]
            val canvas = boards[1]
            fun sample(node: androidx.compose.ui.test.SemanticsNodeInteraction, cell: CellPosition, x: Float, y: Float): Int {
                val size = node.fetchSemanticsNode().size
                val padding = minOf(with(rule.density) { 48.dp.toPx() }, size.width / 4f, size.height / 4f)
                val layout = fitBoard(size.width.toFloat(), size.height.toFloat(), pattern.width, pattern.height, padding)
                val pixels = node.captureToImage().toPixelMap()
                return pixels[
                    (layout.left + (cell.column + x) * layout.cellSize).toInt(),
                    (layout.top + (cell.row + y) * layout.cellSize).toInt(),
                ].toArgb()
            }

            assertNotEquals(pattern.targetColorAt(guideCell)!!.argb.toInt(), sample(reference, guideCell, 0.3f, 0.7f))
            assertEquals(FabricColor.toArgb(), sample(canvas, guideCell, 0.3f, 0.7f))
            assertNotEquals(FabricColor.toArgb(), sample(canvas, guideCell, 0f, 0.5f))
            assertEquals(color.argb.toInt(), sample(canvas, stitchedCell, 0.5f, 0.5f))
        }

        verifyBoards()
        rule.runOnIdle { settings.value = settings.value.copy(guideOpacity = 1f) }
        verifyBoards()

        val canvas = rule.onAllNodesWithContentDescription(description)[1]
        val size = canvas.fetchSemanticsNode().size
        val padding = minOf(with(rule.density) { 48.dp.toPx() }, size.width / 4f, size.height / 4f)
        val layout = fitBoard(size.width.toFloat(), size.height.toFloat(), pattern.width, pattern.height, padding)
        val start = Offset(
            layout.left + guideCell.column * layout.cellSize,
            layout.top + guideCell.row * layout.cellSize,
        )
        canvas.performTouchInput {
            swipe(start, start + Offset(layout.cellSize, layout.cellSize), durationMillis = 300)
        }
        rule.runOnIdle {
            assertEquals(
                setOf(StitchConnection.BACKSLASH),
                observedState.progress.cells[guideCell]?.connections,
            )
        }
    }

    @Test
    fun hapticsLabelOpensDetailsWithoutTogglingTheMasterSwitch() {
        val settings = mutableStateOf(QuickSettingsState())
        rule.setContent {
            QuickSettingsDrawer(
                state = settings.value,
                onStateChange = { settings.value = it },
                onDismiss = {},
            )
        }

        rule.onNodeWithContentDescription("Haptics").performScrollTo().performClick()
        rule.onNodeWithText("Haptics settings").assertDoesNotExist()
        rule.runOnIdle { assertFalse(settings.value.hapticsEnabled) }

        rule.onNodeWithText("Haptics").performScrollTo().performClick()
        rule.onNodeWithText("Haptics settings").assertIsDisplayed()
        rule.runOnIdle { assertFalse(settings.value.hapticsEnabled) }
        rule.onNodeWithContentDescription("Feedback per stitch").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Haptic feedback").performScrollTo().performClick()
        rule.onNodeWithText("Back to settings").performScrollTo().performClick()
        rule.onNodeWithText("Haptics").assertExists()
        rule.runOnIdle {
            assertTrue(settings.value.hapticsEnabled)
            assertFalse(settings.value.hapticsPerStitch)
            assertTrue(settings.value.hapticsPerRow)
        }
    }

    @Test
    fun guideOpacitySettingIsHiddenInSplitScreenAndRetainedInFreeform() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val settings = mutableStateOf(QuickSettingsState(guideOpacity = 0.7f))
        rule.setContent {
            QuickSettingsDrawer(
                state = settings.value,
                onStateChange = { settings.value = it },
                onDismiss = {},
            )
        }

        rule.onNodeWithText("Guide opacity: 70%").assertExists()
        rule.onNodeWithText(context.getString(R.string.gameplay_mode_title)).assertDoesNotExist()
        rule.onNodeWithText(context.getString(R.string.gameplay_mode_option)).assertDoesNotExist()
        rule.runOnIdle { settings.value = settings.value.copy(gameplayMode = GameplayMode.SPLIT_SCREEN_EMOJI_KEY) }
        rule.onNodeWithText("Guide opacity:", substring = true).assertDoesNotExist()
        rule.runOnIdle { settings.value = settings.value.copy(gameplayMode = GameplayMode.FREEFORM) }
        rule.onNodeWithText("Guide opacity: 70%").assertExists()
    }

    @Test
    fun separateEditorsUseTheirProjectModeForThreadPickerDespiteSettingsChanges() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val pattern = BuiltInPatterns(context.assets).loadSmallCow()
        val settings = mutableStateOf(QuickSettingsState())
        val generation = mutableIntStateOf(0)
        val freeformEmoji = EmojiRandomizer.getEmojiForColor(1, EmojiRandomizer.patternSeed(pattern.id))
        val key = EmojiRandomizer.gameplayKey(pattern.id, pattern.usedColorIndices())
        rule.setContent {
            key(generation.intValue) { PatternEditor(pattern, quickSettings = settings.value) }
        }

        rule.onNodeWithText("Thread: $freeformEmoji grass green").assertExists()
        rule.runOnIdle {
            settings.value = settings.value.copy(gameplayMode = GameplayMode.SPLIT_SCREEN_EMOJI_KEY)
        }
        rule.onNodeWithText("Thread: $freeformEmoji grass green").assertExists()
        rule.runOnIdle { generation.intValue++ }
        rule.onNodeWithText("Thread: ${key.getValue(1)} grass green").performClick()
        rule.onNodeWithText("${key.getValue(1)} grass green").assertExists()
        rule.onNodeWithText("${key.getValue(2)} cow light").assertExists()
        rule.onNodeWithText("${key.getValue(2)} cow light").performClick()
        rule.runOnIdle { settings.value = settings.value.copy(gameplayMode = GameplayMode.FREEFORM) }
        rule.onNodeWithText("Thread: ${key.getValue(2)} cow light").assertExists()
    }

    @Test
    fun splitScreenReferenceRendersTheSameKeysAsTheColorPicker() {
        val pattern = PatternParser.parse(StringReader("""
            {
              "schemaVersion": 1, "id": "key-test", "revision": 1, "name": "Key test",
              "width": 4, "height": 1,
              "palette": [
                {"id": "1", "name": "one", "argb": "#FF123456"},
                {"id": "2", "name": "two", "argb": "#FF654321"}
              ],
              "rows": ["1x1 2x1 1x1 0x1"]
            }
        """.trimIndent()))
        val showExpected = mutableStateOf(false)
        val expectedSize = mutableStateOf(androidx.compose.ui.unit.IntSize.Zero)
        rule.setContent {
            if (showExpected.value) {
                val width = with(androidx.compose.ui.platform.LocalDensity.current) { expectedSize.value.width.toDp() }
                val height = with(androidx.compose.ui.platform.LocalDensity.current) { expectedSize.value.height.toDp() }
                PatternGrid(
                    progress = PatternProgress(pattern),
                    modifier = Modifier.size(width, height),
                    guideEmojis = EmojiRandomizer.gameplayKey(pattern.id, pattern.usedColorIndices()),
                    gridVisible = false,
                    readOnlyMode = true,
                )
            } else {
                SplitScreenPatternEditor(
                    pattern,
                    modifier = Modifier.size(320.dp, 240.dp),
                    quickSettings = QuickSettingsState(gridVisible = false),
                )
            }
        }
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val description = context.getString(R.string.pattern_grid_description, pattern.name, pattern.width, pattern.height)
        val reference = rule.onAllNodesWithContentDescription(description)[0]
        val size = reference.fetchSemanticsNode().size
        val actual = reference.captureToImage().toPixelMap()
        val padding = minOf(with(rule.density) { 48.dp.toPx() }, size.width / 4f, size.height / 4f)
        val layout = fitBoard(size.width.toFloat(), size.height.toFloat(), 4, 1, padding)

        rule.runOnIdle {
            expectedSize.value = size
            showExpected.value = true
        }
        val expected = rule.onAllNodesWithContentDescription(description)[0].captureToImage().toPixelMap()
        var emojiPixels = 0
        for (y in layout.top.toInt() until (layout.top + layout.cellSize).toInt()) {
            for (x in layout.left.toInt() until (layout.left + 4 * layout.cellSize).toInt()) {
                assertEquals(expected[x, y].toArgb(), actual[x, y].toArgb())
                if (actual[x, y].toArgb() != FabricColor.toArgb()) emojiPixels++
            }
        }
        org.junit.Assert.assertTrue(emojiPixels > 0)
    }
}
