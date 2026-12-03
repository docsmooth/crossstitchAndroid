package com.docsmooth.thumbstitch.rendering

import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.NormalizedPoint
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.RemovalResult
import com.docsmooth.thumbstitch.domain.StitchRemover
import com.docsmooth.thumbstitch.domain.StitchRemoverConfig
import com.docsmooth.thumbstitch.domain.StrokeCandidate
import com.docsmooth.thumbstitch.input.StrokeListener
import com.docsmooth.thumbstitch.input.StrokeSample
import kotlin.math.hypot
import kotlin.math.round

/**
 * Turns live remover stroke input into preview and recognition result.
 * Similar to LiveStrokeController but uses StitchRemover instead of StitchRecognizer.
 */
internal class LiveRemoverController(
    private val transform: BoardTransform,
    private val remover: StitchRemover = StitchRemover(),
    private val config: StitchRemoverConfig = StitchRemoverConfig(),
    private val progress: PatternProgress,
    private val onPreviewChanged: (StrokePreview?) -> Unit,
    private val onResult: (RemovalResult) -> Unit,
) : StrokeListener {
    private var start: BoardPoint? = null
    private var anchor: BoardPoint? = null

    override fun onStrokeStarted(sample: StrokeSample) {
        reset()
        val point = transform.screenToBoard(ScreenPoint(sample.x, sample.y))
        val snapped = BoardPoint(round(point.x), round(point.y))
        if (hypot(point.x - snapped.x, point.y - snapped.y) > config.minimumTraversal) return
        start = point
        anchor = snapped
        onPreviewChanged(StrokePreview(snapped, point))
    }

    override fun onStrokeMoved(sample: StrokeSample) {
        val anchor = anchor ?: return
        onPreviewChanged(StrokePreview(anchor, transform.screenToBoard(ScreenPoint(sample.x, sample.y))))
    }

    override fun onStrokeFinished(sample: StrokeSample) {
        val start = start ?: return
        val end = transform.screenToBoard(ScreenPoint(sample.x, sample.y))
        reset()
        onPreviewChanged(null)
        onResult(recognize(start, end))
    }

    override fun onStrokeCancelled() {
        if (start == null) return
        reset()
        onPreviewChanged(null)
        onResult(RemovalResult.Cancelled)
    }

    private fun recognize(start: BoardPoint, end: BoardPoint): RemovalResult {
        val cell = transform.boardToCell(BoardPoint((start.x + end.x) / 2f, (start.y + end.y) / 2f))
            ?: return RemovalResult.Cancelled
        val position = cell.position
        val points = listOf(start, end).map {
            val local = transform.boardToCellLocal(it, position)
            NormalizedPoint(local.x, local.y)
        }
        return remover.recognize(StrokeCandidate(position, points), progress)
    }

    private fun reset() {
        start = null
        anchor = null
    }
}
