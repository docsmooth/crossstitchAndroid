package com.docsmooth.thumbstitch.rendering

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.StitchConnection
import com.docsmooth.thumbstitch.domain.StrokeRecognitionResult
import com.docsmooth.thumbstitch.persistence.BuiltInPatterns
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PatternGridGestureTest {
    @get:Rule
    val rule = createComposeRule()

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
