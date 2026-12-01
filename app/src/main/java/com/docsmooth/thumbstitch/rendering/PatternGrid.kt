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
        val origin = Offset(layout.left, layout.top)
        val boardSize = Size(pattern.width * cell, pattern.height * cell)
        drawRect(Color(0xFFF4EDE0), origin, boardSize)

        pattern.rows.forEachIndexed { row, patternRow ->
            patternRow.forEachRun { start, length, index ->
                if (index != 0) {
                    val color = colors.getValue(index.toString())
                    drawRect(
                        color = color.copy(alpha = color.alpha * 0.22f),
                        topLeft = Offset(layout.left + start * cell, layout.top + row * cell),
                        size = Size(length * cell, cell),
                    )
                }
            }
        }

        if (cell >= 2f) {
            val gridColor = Color(0xFFBBAF9E)
            for (column in 0..pattern.width) {
                val x = layout.left + column * cell
                drawLine(gridColor, Offset(x, layout.top), Offset(x, layout.top + boardSize.height), 0.5.dp.toPx())
            }
            for (row in 0..pattern.height) {
                val y = layout.top + row * cell
                drawLine(gridColor, Offset(layout.left, y), Offset(layout.left + boardSize.width, y), 0.5.dp.toPx())
            }
        }
        if (cell >= 6f) {
            val radius = minOf(1.5.dp.toPx(), cell * 0.1f)
            for (row in 0..pattern.height) {
                for (column in 0..pattern.width) {
                    drawCircle(
                        color = Color(0xFF8F8070),
                        radius = radius,
                        center = Offset(layout.left + column * cell, layout.top + row * cell),
                    )
                }
            }
        }

        progress.forEachThread { start, end, colorId ->
            drawLine(
                color = colors.getValue(colorId),
                start = Offset(layout.left + start.column * cell, layout.top + start.row * cell),
                end = Offset(layout.left + end.column * cell, layout.top + end.row * cell),
                strokeWidth = (cell * 0.14f).coerceAtLeast(0.75f),
                cap = StrokeCap.Round,
            )
        }
    }
}
