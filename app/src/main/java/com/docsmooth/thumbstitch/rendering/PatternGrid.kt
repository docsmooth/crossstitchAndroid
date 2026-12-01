package com.docsmooth.thumbstitch.rendering

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import com.docsmooth.thumbstitch.domain.StrokeRecognitionResult
import com.docsmooth.thumbstitch.input.StrokeSample
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.docsmooth.thumbstitch.R
import com.docsmooth.thumbstitch.domain.PatternProgress

@Composable
fun PatternGrid(
    progress: PatternProgress,
    modifier: Modifier = Modifier,
    onStrokeResult: (StrokeRecognitionResult) -> Unit = {},
) {
    val pattern = progress.pattern
    val colors = remember(pattern) { pattern.palette.associate { it.id to Color(it.argb) } }
    val description = stringResource(R.string.pattern_grid_description, pattern.name, pattern.width, pattern.height)
    var preview by remember { mutableStateOf<StrokePreview?>(null) }
    val currentOnResult by rememberUpdatedState(onStrokeResult)
    val padding = with(LocalDensity.current) { 16.dp.toPx() }

    val inputModifier = Modifier.pointerInput(pattern, padding) {
        val layout = fitBoard(size.width.toFloat(), size.height.toFloat(), pattern.width, pattern.height, padding)
        if (layout.cellSize <= 0f) return@pointerInput
        val controller = LiveStrokeController(
            transform = BoardTransform(layout, pattern.width, pattern.height),
            onPreviewChanged = { preview = it },
            onResult = { currentOnResult(it) },
        )
        awaitEachGesture {
            val down = awaitFirstDown()
            controller.onStrokeStarted(StrokeSample(down.position.x, down.position.y, down.uptimeMillis))
            val primary = down.id
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == primary }
                if (change == null || event.changes.size > 1) {
                    controller.onStrokeCancelled()
                    event.changes.forEach { it.consume() }
                    // Swallow the rest of the gesture so remaining pointers do not start a stroke.
                    do {
                        val rest = awaitPointerEvent()
                    } while (rest.changes.any { it.pressed })
                    return@awaitEachGesture
                }
                change.consume()
                val sample = StrokeSample(change.position.x, change.position.y, change.uptimeMillis)
                if (!change.pressed) {
                    controller.onStrokeFinished(sample)
                    return@awaitEachGesture
                }
                controller.onStrokeMoved(sample)
            }
        }
    }

    Canvas(modifier = modifier.then(inputModifier).semantics { contentDescription = description }) {
        val layout = fitBoard(size.width, size.height, pattern.width, pattern.height, 16.dp.toPx())
        val cell = layout.cellSize
        if (cell <= 0f) return@Canvas
        val transform = BoardTransform(layout, pattern.width, pattern.height)
        fun screenPoint(x: Int, y: Int): Offset {
            val point = transform.boardToScreen(BoardPoint(x.toFloat(), y.toFloat()))
            return Offset(point.x, point.y)
        }
        val origin = screenPoint(0, 0)
        val boardSize = Size(pattern.width * cell, pattern.height * cell)
        drawRect(Color(0xFFF4EDE0), origin, boardSize)

        pattern.rows.forEachIndexed { row, patternRow ->
            patternRow.forEachRun { start, length, index ->
                if (index != 0) {
                    val color = colors.getValue(index.toString())
                    drawRect(
                        color = color.copy(alpha = color.alpha * 0.22f),
                        topLeft = screenPoint(start, row),
                        size = Size(length * cell, cell),
                    )
                }
            }
        }

        if (cell >= 2f) {
            val gridColor = Color(0xFFBBAF9E)
            for (column in 0..pattern.width) {
                drawLine(gridColor, screenPoint(column, 0), screenPoint(column, pattern.height), 0.5.dp.toPx())
            }
            for (row in 0..pattern.height) {
                drawLine(gridColor, screenPoint(0, row), screenPoint(pattern.width, row), 0.5.dp.toPx())
            }
        }
        if (cell >= 6f) {
            val radius = minOf(1.5.dp.toPx(), cell * 0.1f)
            for (row in 0..pattern.height) {
                for (column in 0..pattern.width) {
                    drawCircle(
                        color = Color(0xFF8F8070),
                        radius = radius,
                        center = screenPoint(column, row),
                    )
                }
            }
        }

        progress.forEachThread { start, end, colorId ->
            drawLine(
                color = colors.getValue(colorId),
                start = screenPoint(start.column, start.row),
                end = screenPoint(end.column, end.row),
                strokeWidth = (cell * 0.14f).coerceAtLeast(0.75f),
                cap = StrokeCap.Round,
            )
        }

        preview?.let {
            val from = transform.boardToScreen(it.anchor)
            val to = transform.boardToScreen(it.pointer)
            drawLine(
                color = Color(0xFF3A3A3A),
                start = Offset(from.x, from.y),
                end = Offset(to.x, to.y),
                strokeWidth = (cell * 0.14f).coerceAtLeast(0.75f),
                cap = StrokeCap.Round,
            )
        }
    }
}
