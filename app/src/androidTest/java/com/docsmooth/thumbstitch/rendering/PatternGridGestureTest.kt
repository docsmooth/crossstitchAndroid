package com.docsmooth.thumbstitch.rendering

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.StitchConnection
import com.docsmooth.thumbstitch.domain.StrokeRecognitionResult
import com.docsmooth.thumbstitch.persistence.BuiltInPatterns
import com.docsmooth.thumbstitch.persistence.PatternParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.StringReader

class PatternGridGestureTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun emojiGuideUsesCellKeysAndLeavesFreeformColorGuideUnchanged() {
        val pattern = PatternParser.parse(StringReader("""
            {
              "schemaVersion": 1, "id": "emoji-test", "revision": 1, "name": "Emoji test",
              "width": 4, "height": 1,
              "palette": [
                {"id": "1", "name": "one", "argb": "#FF123456"},
                {"id": "2", "name": "two", "argb": "#FF654321"}
              ],
              "rows": ["1x1 2x1 1x1 0x1"]
            }
        """.trimIndent()))
        val emojis = mutableStateOf<Map<Int, String>?>(mapOf(1 to "🌸", 2 to "🍎"))
        val progress = mutableStateOf(PatternProgress(pattern))
        val readOnly = mutableStateOf(false)
        val gridVisible = mutableStateOf(false)
        val results = mutableListOf<StrokeRecognitionResult>()
        rule.setContent {
            PatternGrid(
                progress = progress.value,
                modifier = Modifier.size(400.dp).testTag("emoji-board"),
                guideEmojis = emojis.value,
                guideOpacity = 1f,
                gridVisible = gridVisible.value,
                readOnlyMode = readOnly.value,
                onStrokeResult = { results += it },
            )
        }
        val board = rule.onNodeWithTag("emoji-board")
        val size = board.fetchSemanticsNode().size
        val padding = minOf(with(rule.density) { 48.dp.toPx() }, size.width / 4f, size.height / 4f)
        val layout = fitBoard(size.width.toFloat(), size.height.toFloat(), 4, 1, padding)

        fun captureCells(): List<List<Int>> {
            val pixels = board.captureToImage().toPixelMap()
            return (0..3).map { column ->
                val left = (layout.left + (column + 0.1f) * layout.cellSize).toInt()
                val right = (layout.left + (column + 0.9f) * layout.cellSize).toInt()
                val top = (layout.top + 0.1f * layout.cellSize).toInt()
                val bottom = (layout.top + 0.9f * layout.cellSize).toInt()
                (top until bottom).flatMap { y ->
                    (left until right).map { x -> pixels[x, y].toArgb() }
                }
            }
        }

        val original = captureCells()
        assertTrue(original[0].any { it != FabricColor.toArgb() })
        assertTrue(original[1].any { it != FabricColor.toArgb() })
        assertTrue(original[3].all { it == FabricColor.toArgb() })
        assertTrue(original[0].none { it == 0xFF123456.toInt() })
        assertTrue(original[1].none { it == 0xFF654321.toInt() })

        rule.runOnIdle { emojis.value = mapOf(1 to "🍎", 2 to "🌸") }
        val swapped = captureCells()
        assertNotEquals(original[0], swapped[0])
        assertNotEquals(original[1], swapped[1])
        assertNotEquals(original[2], swapped[2])
        assertEquals(original[3], swapped[3])

        rule.runOnIdle { emojis.value = null }
        val freeform = captureCells()
        assertTrue(freeform[0].all { it == 0xFF123456.toInt() })
        assertTrue(freeform[1].all { it == 0xFF654321.toInt() })
        assertTrue(freeform[3].all { it == FabricColor.toArgb() })

        rule.runOnIdle {
            emojis.value = mapOf(1 to "🌸", 2 to "🍎")
            progress.value = progress.value.withStitch(CellPosition(0, 0), StitchConnection.BACKSLASH, "1")
            gridVisible.value = true
            readOnly.value = true
        }
        val center = Offset(size.width / 2f, size.height / 2f)
        board.performTouchInput {
            down(0, center - Offset(40f, 0f))
            down(1, center + Offset(40f, 0f))
            moveTo(0, center - Offset(40f, 0f))
            moveTo(1, center + Offset(60f, 0f))
            move()
            up(0)
            up(1)
        }
        val viewport = BoardViewport().navigate(
            layout, 4, 1, size.width.toFloat(), size.height.toFloat(), padding,
            ScreenPoint(center.x, center.y), ScreenPoint(10f, 0f), 1.25f,
        )
        val transform = viewport.transform(layout, 4, 1)
        val pixels = board.captureToImage().toPixelMap()
        fun hasEmoji(column: Int): Boolean {
            val topLeft = transform.boardToScreen(com.docsmooth.thumbstitch.domain.BoardPoint(column + 0.1f, 0.1f))
            val bottomRight = transform.boardToScreen(com.docsmooth.thumbstitch.domain.BoardPoint(column + 0.9f, 0.9f))
            return (topLeft.y.toInt() until bottomRight.y.toInt()).any { y ->
                (topLeft.x.toInt() until bottomRight.x.toInt()).any { x ->
                    pixels[x, y].toArgb() != FabricColor.toArgb()
                }
            }
        }
        assertTrue(hasEmoji(0))
        assertTrue(hasEmoji(1))
        assertTrue(hasEmoji(2))
        assertTrue(!hasEmoji(3))
        val stitchCenter = transform.boardToScreen(com.docsmooth.thumbstitch.domain.BoardPoint(0.5f, 0.5f))
        assertEquals(0xFF123456.toInt(), pixels[stitchCenter.x.toInt(), stitchCenter.y.toInt()].toArgb())
        val gridPoint = transform.boardToScreen(com.docsmooth.thumbstitch.domain.BoardPoint(2f, 0.5f))
        assertNotEquals(FabricColor.toArgb(), pixels[gridPoint.x.toInt(), gridPoint.y.toInt()].toArgb())
        rule.runOnIdle { assertTrue(results.isEmpty()) }
    }

    @Test
    fun navigationCancelsStrokeAndOwnsGestureUntilAllPointersLift() {
        val results = mutableListOf<StrokeRecognitionResult>()
        rule.setContent {
            val assets = LocalContext.current.assets
            val pattern = remember(assets) { BuiltInPatterns(assets).loadHeart() }
            PatternGrid(
                progress = PatternProgress(pattern),
                modifier = Modifier.size(300.dp).testTag("board"),
                onStrokeResult = { results += it },
            )
        }
        val board = rule.onNodeWithTag("board")
        val size = board.fetchSemanticsNode().size
        val center = Offset(size.width / 2f, size.height / 2f)
        val padding = with(rule.density) { 48.dp.toPx() }
        val cell = (size.width - 2f * padding) / 20f

        board.performTouchInput {
            down(0, center)
            down(1, center + Offset(40f, 40f))
            moveTo(0, center - Offset(10f, 10f))
            moveTo(1, center + Offset(70f, 70f))
            move()
            up(0)
            moveTo(1, center + Offset(80f, 80f))
            move()
            up(1)
        }
        rule.runOnIdle {
            assertEquals(listOf(StrokeRecognitionResult.Cancelled), results)
        }

        val start = center - Offset(10f, 10f)
        board.performTouchInput {
            down(0, start)
            moveTo(0, start + Offset(2f * cell, 2f * cell))
            move()
            up(0)
        }
        rule.runOnIdle {
            assertEquals(
                listOf(
                    StrokeRecognitionResult.Cancelled,
                    StrokeRecognitionResult.Accepted(CellPosition(10, 10), StitchConnection.BACKSLASH),
                ),
                results,
            )
        }
    }
}
