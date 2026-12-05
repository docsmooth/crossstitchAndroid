package com.docsmooth.thumbstitch.rendering

import com.docsmooth.thumbstitch.domain.BoardPoint
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.RemovalResult
import com.docsmooth.thumbstitch.domain.StitchRemover
import com.docsmooth.thumbstitch.input.StrokeListener
import com.docsmooth.thumbstitch.input.StrokeSample

/**
 * Turns live remover stroke input into preview and recognition result.
 * Supports unanchored freeform swipes across stitches on the board.
 */
internal class LiveRemoverController(
    private val transform: BoardTransform,
    private val remover: StitchRemover = StitchRemover(),
    private val progress: PatternProgress,
    private val onPreviewChanged: (StrokePreview?) -> Unit,
    private val onResult: (RemovalResult) -> Unit,
) : StrokeListener {
    private var start: BoardPoint? = null

    override fun onStrokeStarted(sample: StrokeSample) {
        reset()
        val point = transform.screenToBoard(ScreenPoint(sample.x, sample.y))
        if (!point.x.isFinite() || !point.y.isFinite()) return
        start = point
        onPreviewChanged(StrokePreview(point, point))
    }

    override fun onStrokeMoved(sample: StrokeSample) {
        val start = start ?: return
        val point = transform.screenToBoard(ScreenPoint(sample.x, sample.y))
        onPreviewChanged(StrokePreview(start, point))
    }

    override fun onStrokeFinished(sample: StrokeSample) {
        val start = start ?: return
        val end = transform.screenToBoard(ScreenPoint(sample.x, sample.y))
        reset()
        onPreviewChanged(null)
        onResult(remover.recognize(start, end, progress))
    }

    override fun onStrokeCancelled() {
        if (start == null) return
        reset()
        onPreviewChanged(null)
        onResult(RemovalResult.Cancelled)
    }

    private fun reset() {
        start = null
    }
}
