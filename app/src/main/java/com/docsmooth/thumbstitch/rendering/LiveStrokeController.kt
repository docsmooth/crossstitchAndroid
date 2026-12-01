package com.docsmooth.thumbstitch.rendering

import com.docsmooth.thumbstitch.domain.CellPosition`nimport com.docsmooth.thumbstitch.domain.NormalizedPoint
import com.docsmooth.thumbstitch.domain.StitchRecognizer
import com.docsmooth.thumbstitch.domain.StitchRecognizerConfig
import com.docsmooth.thumbstitch.domain.StrokeCandidate
import com.docsmooth.thumbstitch.domain.StrokeRecognitionResult
import com.docsmooth.thumbstitch.domain.StrokeRejectionReason
import com.docsmooth.thumbstitch.input.StrokeListener
import com.docsmooth.thumbstitch.input.StrokeSample
import kotlin.math.hypot
import kotlin.math.round

/** Transient thread: locked to [anchor] (a grid intersection) and following [pointer], both in board coordinates. */
internal data class StrokePreview(val anchor: BoardPoint, val pointer: BoardPoint)

/**
 * Turns live stroke input into a transient preview and, on release only, a recognizer result.
 * A stroke only begins when the pointer lands on a connection point; it completes on release.
 */
internal class LiveStrokeController(
    private val transform: BoardTransform,
    private val recognizer: StitchRecognizer = StitchRecognizer(),
    private val anchorTolerance: Float = StitchRecognizerConfig.DEFAULT_CORNER_TOLERANCE,
    private val onPreviewChanged: (StrokePreview?) -> Unit,
    private val onResult: (StrokeRecognitionResult) -> Unit,
) : StrokeListener {
    private var start: BoardPoint? = null
    private var anchor: BoardPoint? = null

    override fun onStrokeStarted(sample: StrokeSample) {
        reset()
        val point = transform.screenToBoard(ScreenPoint(sample.x, sample.y))
        val snapped = BoardPoint(round(point.x), round(point.y))
        if (hypot(point.x - snapped.x, point.y - snapped.y) > anchorTolerance) return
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
        onResult(recognizer.recognize(StrokeCandidate(CellPosition(0, 0), emptyList(), cancelled = true)))
    }

    private fun recognize(start: BoardPoint, end: BoardPoint): StrokeRecognitionResult {
        val cell = transform.boardToCell(BoardPoint((start.x + end.x) / 2f, (start.y + end.y) / 2f))
            ?: return StrokeRecognitionResult.Rejected(StrokeRejectionReason.TOO_FAR_FROM_CORNER)
        val position = cell.position
        val points = listOf(start, end).map {
            val local = transform.boardToCellLocal(it, position)
            NormalizedPoint(local.x, local.y)
        }
        return recognizer.recognize(StrokeCandidate(position, points))
    }

    private fun reset() {
        start = null
        anchor = null
    }
}
