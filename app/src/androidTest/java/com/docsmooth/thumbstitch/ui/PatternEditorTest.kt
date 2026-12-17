package com.docsmooth.thumbstitch.ui

import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.docsmooth.thumbstitch.R
import com.docsmooth.thumbstitch.persistence.BuiltInPatterns
import com.docsmooth.thumbstitch.persistence.LocalProgressRepository
import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.StitchConnection
import com.docsmooth.thumbstitch.persistence.SavedProgress
import com.docsmooth.thumbstitch.persistence.ProgressRepository
import com.docsmooth.thumbstitch.rendering.FabricColor
import com.docsmooth.thumbstitch.rendering.fitBoard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class PatternEditorTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun heartOffersFabricAndRedAndRemembersSelection() {
        rule.setContent {
            val assets = LocalContext.current.assets
            val pattern = remember(assets) { BuiltInPatterns(assets).loadHeart() }
            PatternEditor(pattern)
        }

        rule.onNodeWithText("Thread: red").performClick()
        rule.onNodeWithText("red").assertIsSelected()
        rule.onNodeWithText("Fabric (not stitchable)").performClick()
        rule.onNodeWithText("Thread: Fabric (not stitchable)").performClick()
        rule.onNodeWithText("Fabric (not stitchable)").assertIsSelected()
    }

    @Test
    fun cowShowsItsColorsWithoutUnusedFabric() {
        rule.setContent {
            val assets = LocalContext.current.assets
            val pattern = remember(assets) { BuiltInPatterns(assets).loadSmallCow() }
            PatternEditor(pattern)
        }

        rule.onNodeWithText("Thread: grass green").performClick()
        rule.onNodeWithText("Fabric (not stitchable)").assertDoesNotExist()
        rule.onNodeWithText("cow light").performClick()
        rule.onNodeWithText("Thread: cow light").performClick()
        rule.onNodeWithText("cow light").assertIsSelected()
    }

    @Test
    fun editorRestoresAndSavesAcrossRecreation() {
        val generation = mutableIntStateOf(0)
        lateinit var directory: File
        rule.setContent {
            val context = LocalContext.current
            directory = remember { File(context.cacheDir, "progress-test-${System.nanoTime()}").apply { mkdirs() } }
            val pattern = remember { BuiltInPatterns(context.assets).loadHeart() }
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
            rule.onNodeWithText("Thread: red").performClick()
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
            repository.save(state)
            assertEquals("1", repository.load(pattern)?.selectedColorId)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun failedSaveIsRetriedWithoutAnotherEdit() {
        val attempts = AtomicInteger()
        var saved: SavedProgress? = null
        val repository = object : ProgressRepository {
            override fun load(pattern: Pattern): SavedProgress? = null
            override fun save(state: SavedProgress) {
                if (attempts.incrementAndGet() == 1) throw java.io.IOException("Temporary failure")
                saved = state
            }
        }
        rule.setContent {
            val assets = LocalContext.current.assets
            val pattern = remember(assets) { BuiltInPatterns(assets).loadHeart() }
            PatternEditor(pattern, repository = repository)
        }
        rule.onNodeWithText("Thread: red").performClick()
        rule.onNodeWithText("Fabric (not stitchable)").performClick()
        rule.waitUntil(timeoutMillis = 10_000) { attempts.get() >= 2 }
        rule.runOnIdle {
            assertEquals(2, attempts.get())
            assertNull(saved?.selectedColorId)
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

            assertEquals(pattern.targetColorAt(guideCell)!!.argb.toInt(), sample(reference, guideCell, 0.3f, 0.7f))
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
    fun guideOpacitySettingIsHiddenInSplitScreenAndRetainedInFreeform() {
        val settings = mutableStateOf(QuickSettingsState(guideOpacity = 0.7f))
        rule.setContent {
            QuickSettingsDrawer(
                state = settings.value,
                onStateChange = { settings.value = it },
                onDismiss = {},
            )
        }

        rule.onNodeWithText("Guide opacity: 70%").assertExists()
        rule.onNodeWithText("Split-Screen with Emoji Key").performClick()
        rule.onNodeWithText("Guide opacity:", substring = true).assertDoesNotExist()
        rule.onAllNodesWithText("Freeform")[0].performClick()
        rule.onNodeWithText("Guide opacity: 70%").assertExists()
    }
}
