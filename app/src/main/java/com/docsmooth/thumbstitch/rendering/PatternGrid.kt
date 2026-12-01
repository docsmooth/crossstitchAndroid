package com.docsmooth.thumbstitch.rendering

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
fun PatternGrid(progress: PatternProgress, modifier: Modifier = Modifier) {
    val pattern = progress.pattern
    val colors = remember(pattern) { pattern.palette.associate { it.id to Color(it.argb) } }
    val description = stringResource(R.string.pattern_grid_description, pattern.name, pattern.width, pattern.height)

    Canvas(modifier = modifier.semantics { contentDescription = description }) {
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
    }
}
