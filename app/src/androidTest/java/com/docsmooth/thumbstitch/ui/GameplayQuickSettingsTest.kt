package com.docsmooth.thumbstitch.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import com.docsmooth.thumbstitch.R
import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.GameplayMode
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.StitchConnection
import com.docsmooth.thumbstitch.persistence.PatternParser
import com.docsmooth.thumbstitch.persistence.ProgressRepository
import com.docsmooth.thumbstitch.persistence.SaveReplacementConfirmation
import com.docsmooth.thumbstitch.persistence.SavedProgress
import com.docsmooth.thumbstitch.rendering.FabricColor
import com.docsmooth.thumbstitch.rendering.fitBoard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.StringReader

class GameplayQuickSettingsTest {
    @get:Rule
    val rule = createComposeRule()

    private val pattern = PatternParser.parse(StringReader("""
        {
          "schemaVersion": 1, "id": "live-gameplay-test", "revision": 1, "name": "Live gameplay test",
          "width": 3, "height": 1,
          "palette": [
            {"id": "1", "name": "purple", "argb": "#FF8312BC"},
            {"id": "2", "name": "green", "argb": "#FF01824C"}
          ],
          "rows": ["1x2 2x1"]
        }
    """.trimIndent()))
    private val threadId = "1"
    private val backslash = StitchConnection.BACKSLASH

    @Test
    fun strictAssistRejectsWrongColorButFreeformCommitsTheSameStroke() {
        val repository = showEditor()
        openQuickSettings()
        rule.onNodeWithText(text(R.string.strict_assist_policy)).performScrollTo().performClick()
        pressBack()

        val board = boards()[0]
        drawBackslash(board, column = 2)
        assertCommitted(repository)

        openQuickSettings()
        // The Freeform mode row is already selected; select the other Freeform row (policy).
        rule.onNode(hasText(text(R.string.freeform_policy)) and isNotSelected())
            .performScrollTo().performClick()
        pressBack()

        drawBackslash(board, column = 2)
        assertCommitted(repository, 2)
    }

    @Test
    fun removerSwitchChangesTheSameSwipeFromFirstCrossingToBoth() {
        // Save in reverse order so the assertion distinguishes crossing order from insertion order.
        val repository = showEditor(savedColumns = listOf(1, 0))
        val board = boards()[0]
        assertCommitted(repository, 0, 1)

        openQuickSettings()
        removeOneSwitch().assertIsOn()
        pressBack()

        toggleRemover()
        board.swipeOnBoard(0.1f, 0.85f, 1.9f, 0.15f)
        assertCommitted(repository, 1)

        toggleRemover()
        drawBackslash(board, column = 0)
        assertCommitted(repository, 0, 1)
        openQuickSettings()
        removeOneSwitch().performClick().assertIsOff()
        pressBack()

        toggleRemover()
        board.swipeOnBoard(0.1f, 0.85f, 1.9f, 0.15f)
        assertCommitted(repository)
    }

    @Test
    fun freeformGuideOpacitySliderDisplaysAFormattedPercentage() {
        showEditor(settings = QuickSettingsState(guideOpacity = 0.25f))
        openQuickSettings()
        rule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.25f, 0f..1f)))
            .performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
                assertTrue(setProgress(0.65f))
            }

        rule.onNodeWithText("Guide opacity: 65%").assertExists()
    }

    @Test
    fun gameplayReferenceShowsSavedAndLiveStitchesWithoutLosingTheEmojiGuide() {
        val repository = showEditor(
            savedColumns = listOf(0),
            settings = QuickSettingsState(
                gameplayMode = GameplayMode.SPLIT_SCREEN_EMOJI_KEY,
                gridVisible = false,
            ),
        )
        val reference = boards()[0]
        val board = boards()[1]
        val threadArgb = pattern.palette.first { it.id == threadId }.argb.toInt()
        val fabricArgb = FabricColor.toArgb()
        // Sample along the diagonal near its corner, away from the centered emoji.
        fun stitchPatch(column: Int) = reference.cellPatch(column, from = 0.12f, to = 0.24f)
        fun guidePatch() = reference.cellPatch(column = 2, from = 0.10f, to = 0.90f)
        val saved = stitchPatch(0)
        val unstitched = stitchPatch(1)
        val guide = guidePatch()
        assertTrue("Saved stitch is visible in the reference", threadArgb in saved)
        assertTrue("No stitch is visible in the next cell yet", threadArgb !in unstitched)
        assertTrue("The untouched guide shows a symbol on fabric", fabricArgb in guide && guide.any { it != fabricArgb })

        drawBackslash(board, column = 1)
        assertCommitted(repository, 0, 1)
        val added = stitchPatch(1)
        assertTrue("The new stitch is visible in the reference", threadArgb in added)
        assertEquals(guide, guidePatch())

        toggleRemover()
        board.swipeOnBoard(0.1f, 0.9f, 0.9f, 0.1f)
        assertCommitted(repository, 1)
        val removed = stitchPatch(0)
        assertTrue("The removed stitch is no longer visible in the reference", threadArgb !in removed)
        assertEquals(added, stitchPatch(1))
        assertEquals(guide, guidePatch())
    }

    private fun showEditor(
        savedColumns: List<Int> = emptyList(),
        settings: QuickSettingsState = QuickSettingsState(),
    ): RecordingRepository {
        val progress = savedColumns.fold(PatternProgress(pattern)) { progress, column ->
            progress.withStitch(CellPosition(0, column), backslash, threadId)
        }
        val repository = RecordingRepository(SavedProgress(progress, threadId).withSettings(settings))
        rule.setContent {
            var quickSettings by remember { mutableStateOf(settings) }
            ThumbStitchTheme {
                PatternEditor(
                    pattern = pattern,
                    repository = repository,
                    quickSettings = quickSettings,
                    onQuickSettingsChange = { quickSettings = it },
                )
            }
        }
        return repository
    }

    private fun assertCommitted(repository: RecordingRepository, vararg columns: Int) {
        rule.runOnIdle {
            val progress = repository.latest.progress
            assertEquals(
                columns.associate { CellPosition(0, it) to (threadId to setOf(backslash)) },
                progress.cells.mapValues { (_, stitch) -> stitch.colorId to stitch.connections },
            )
            assertTrue("No long stitches were committed", progress.longStitches.isEmpty())
        }
    }

    private fun openQuickSettings() {
        rule.onNodeWithContentDescription(text(R.string.quick_settings_title)).performClick()
    }

    private fun removeOneSwitch(): SemanticsNodeInteraction {
        val label = rule.onNodeWithText(text(R.string.remove_one_per_stroke_setting))
            .performScrollTo().fetchSemanticsNode().boundsInRoot
        // The switch and its visible label are separate semantics nodes in the same row.
        return rule.onNode(isToggleable() and SemanticsMatcher("aligned with the remove-one label") {
            val bounds = it.boundsInRoot
            bounds.height > 0f && bounds.center.y in label.top..label.bottom
        })
    }

    private fun toggleRemover() {
        rule.onNode(
            hasClickAction() and (hasText("Thread:", substring = true) or hasText(text(R.string.stitch_remover_mode))),
        ).performClick()
        rule.onNode(isSelectable() and hasText(text(R.string.stitch_remover))).performClick()
    }

    private fun boards() = rule.onAllNodesWithContentDescription(
        text(R.string.pattern_grid_description, pattern.name, pattern.width, pattern.height),
    )

    private fun text(id: Int, vararg args: Any): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private fun drawBackslash(board: SemanticsNodeInteraction, column: Int) {
        board.swipeOnBoard(column.toFloat(), 0f, column + 1f, 1f)
    }

    private fun SemanticsNodeInteraction.boardLayout() = fetchSemanticsNode().size.let { size ->
        val padding = minOf(with(rule.density) { 48.dp.toPx() }, size.width / 4f, size.height / 4f)
        fitBoard(size.width.toFloat(), size.height.toFloat(), pattern.width, pattern.height, padding)
    }

    private fun SemanticsNodeInteraction.swipeOnBoard(x1: Float, y1: Float, x2: Float, y2: Float) {
        val layout = boardLayout()
        performTouchInput {
            swipe(
                start = Offset(layout.left + x1 * layout.cellSize, layout.top + y1 * layout.cellSize),
                end = Offset(layout.left + x2 * layout.cellSize, layout.top + y2 * layout.cellSize),
                durationMillis = 300,
            )
        }
    }

    private fun SemanticsNodeInteraction.cellPatch(column: Int, from: Float, to: Float): List<Int> {
        val layout = boardLayout()
        val pixels = captureToImage().toPixelMap()
        fun x(fraction: Float) = (layout.left + (column + fraction) * layout.cellSize).toInt()
        fun y(fraction: Float) = (layout.top + fraction * layout.cellSize).toInt()
        return buildList {
            for (row in y(from) until y(to)) {
                for (col in x(from) until x(to)) add(pixels[col, row].toArgb())
            }
        }
    }

    private class RecordingRepository(var latest: SavedProgress) : ProgressRepository {
        override fun load(pattern: Pattern): SavedProgress = latest

        override fun save(state: SavedProgress) {
            latest = state
        }

        override fun replaceUnvalidated(state: SavedProgress, confirmation: SaveReplacementConfirmation) =
            error("The fixture always loads valid progress")
    }
}
