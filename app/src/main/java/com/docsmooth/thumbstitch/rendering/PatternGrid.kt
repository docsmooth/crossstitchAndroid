package com.docsmooth.thumbstitch.rendering

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import com.docsmooth.thumbstitch.domain.BoardPoint
import com.docsmooth.thumbstitch.domain.RemovalResult
import com.docsmooth.thumbstitch.domain.StrokeRecognitionResult
import com.docsmooth.thumbstitch.input.StrokeSample
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.docsmooth.thumbstitch.R
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.StitchRecognizer
import com.docsmooth.thumbstitch.domain.StitchRecognizerConfig
import com.docsmooth.thumbstitch.domain.StitchRemover
import com.docsmooth.thumbstitch.domain.StitchRemoverConfig

val FabricColor = Color(0xFFF4EDE0)

@Composable
fun PatternGrid(
    progress: PatternProgress,
    modifier: Modifier = Modifier,
    onStrokeResult: (StrokeRecognitionResult) -> Unit = {},
    onRemovalResult: (RemovalResult) -> Unit = {},
    previewColor: Color = Color(0xFF3A3A3A),
    recognizerConfig: StitchRecognizerConfig = StitchRecognizerConfig(),
    removerMode: Boolean = false,
    removerConfig: StitchRemoverConfig = StitchRemoverConfig(),
    guideOpacity: Float = 0.22f,
    gridVisible: Boolean = true,
    readOnlyMode: Boolean = false,
    guideEmojis: Map<Int, String>? = null,
) {
    val pattern = progress.pattern
    val colors = remember(pattern) { pattern.palette.associate { it.id to Color(it.argb) } }
    val description = stringResource(R.string.pattern_grid_description, pattern.name, pattern.width, pattern.height)
    var preview by remember { mutableStateOf<StrokePreview?>(null) }
    var viewport by remember(pattern) { mutableStateOf(BoardViewport()) }
    val currentOnResult by rememberUpdatedState(onStrokeResult)
    val currentOnRemovalResult by rememberUpdatedState(onRemovalResult)
    val currentProgress by rememberUpdatedState(progress)
    val currentRecognizerConfig by rememberUpdatedState(recognizerConfig)
    val currentRemoverConfig by rememberUpdatedState(removerConfig)
    val density = LocalDensity.current
    val border = with(density) { 48.dp.toPx() }
    val textMeasurer = rememberTextMeasurer()

    val inputModifier = Modifier.pointerInput(pattern, border, removerMode, readOnlyMode) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val width = size.width.toFloat()
            val height = size.height.toFloat()
            val padding = minOf(border, width / 4f, height / 4f)
            val layout = fitBoard(width, height, pattern.width, pattern.height, padding)
            if (layout.cellSize <= 0f) return@awaitEachGesture
            viewport = viewport.bounded(layout, pattern.width, pattern.height, width, height, padding)
            val controller = if (readOnlyMode) {
                null
            } else if (removerMode) {
                val activeConfig = currentRemoverConfig
                LiveRemoverController(
                    transform = viewport.transform(layout, pattern.width, pattern.height),
                    remover = StitchRemover(activeConfig),
                    progress = currentProgress,
                    onPreviewChanged = { preview = it },
                    onResult = { currentOnRemovalResult(it) },
                )
            } else {
                val activeConfig = currentRecognizerConfig
                LiveStrokeController(
                    transform = viewport.transform(layout, pattern.width, pattern.height),
                    recognizer = StitchRecognizer(activeConfig),
                    config = activeConfig,
                    onPreviewChanged = { preview = it },
                    onResult = { currentOnResult(it) },
                )
            }
            controller?.onStrokeStarted(StrokeSample(down.position.x, down.position.y, down.uptimeMillis))
            val primary = down.id
            var navigating = false
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == primary }
                    if (!navigating && event.changes.any { it.id != primary && it.pressed }) {
                        controller?.onStrokeCancelled()
                        navigating = true
                    }
                    if (navigating) {
                        if (event.changes.count { it.pressed && it.previousPressed } >= 2) {
                            val centroid = event.calculateCentroid(useCurrent = false)
                            val pan = event.calculatePan()
                            viewport = viewport.navigate(
                                layout, pattern.width, pattern.height, width, height, padding,
                                ScreenPoint(centroid.x, centroid.y),
                                ScreenPoint(pan.x, pan.y),
                                event.calculateZoom(),
                            )
                        }
                        event.changes.forEach { it.consume() }
                        if (event.changes.none { it.pressed }) return@awaitEachGesture
                        continue
                    }
                    if (change == null || change.isConsumed) {
                        controller?.onStrokeCancelled()
                        return@awaitEachGesture
                    }
                    change.consume()
                    val sample = StrokeSample(change.position.x, change.position.y, change.uptimeMillis)
                    if (!change.pressed) {
                        controller?.onStrokeFinished(sample)
                        return@awaitEachGesture
                    }
                    controller?.onStrokeMoved(sample)
                }
            } finally {
                controller?.onStrokeCancelled()
            }
        }
    }

    Canvas(modifier = modifier.clipToBounds().then(inputModifier).semantics { contentDescription = description }) {
        val padding = minOf(border, size.width / 4f, size.height / 4f)
        val layout = fitBoard(size.width, size.height, pattern.width, pattern.height, padding)
        if (layout.cellSize <= 0f) return@Canvas
        val currentViewport = viewport.bounded(layout, pattern.width, pattern.height, size.width, size.height, padding)
        val cell = layout.cellSize * currentViewport.zoom
        val transform = currentViewport.transform(layout, pattern.width, pattern.height)
        fun screenPoint(x: Int, y: Int): Offset {
            val point = transform.boardToScreen(BoardPoint(x.toFloat(), y.toFloat()))
            return Offset(point.x, point.y)
        }
        val origin = screenPoint(0, 0)
        val boardSize = Size(pattern.width * cell, pattern.height * cell)
        drawRect(FabricColor, origin, boardSize)

        if (guideEmojis == null) {
            pattern.rows.forEachIndexed { row, patternRow ->
                patternRow.forEachRun { start, length, index ->
                    if (index != 0) {
                        val color = colors.getValue(index.toString())
                        drawRect(
                            color = color.copy(alpha = color.alpha * guideOpacity.coerceIn(0f, 1f)),
                            topLeft = screenPoint(start, row),
                            size = Size(length * cell, cell),
                        )
                    }
                }
            }
        } else {
            val textStyle = TextStyle(fontSize = with(density) { (cell * 0.8f).toSp() })
            val layouts = guideEmojis.mapValues { (_, emoji) -> textMeasurer.measure(emoji, textStyle) }
            pattern.rows.forEachIndexed { row, patternRow ->
                patternRow.forEachRun { start, length, index ->
                    if (index != 0) {
                        val text = layouts.getValue(index)
                        val textScale = minOf(1f, cell * 0.9f / text.size.width, cell * 0.9f / text.size.height)
                        for (column in start until start + length) {
                            val topLeft = screenPoint(column, row)
                            val center = topLeft + Offset(cell / 2f, cell / 2f)
                            scale(textScale, pivot = center) {
                                drawText(
                                    text,
                                    topLeft = center - Offset(text.size.width / 2f, text.size.height / 2f),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (gridVisible && cell >= 2f) {
            val gridColor = Color(0xFFBBAF9E)
            for (column in 0..pattern.width) {
                drawLine(gridColor, screenPoint(column, 0), screenPoint(column, pattern.height), 0.5.dp.toPx())
            }
            for (row in 0..pattern.height) {
                drawLine(gridColor, screenPoint(0, row), screenPoint(pattern.width, row), 0.5.dp.toPx())
            }
        }
        if (gridVisible && cell >= 6f) {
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

        if (!readOnlyMode) {
            preview?.let {
                val from = transform.boardToScreen(it.anchor)
                val to = transform.boardToScreen(it.pointer)
                drawLine(
                    color = previewColor,
                    start = Offset(from.x, from.y),
                    end = Offset(to.x, to.y),
                    strokeWidth = (cell * 0.14f).coerceAtLeast(0.75f),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
