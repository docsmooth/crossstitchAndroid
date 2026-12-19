package com.docsmooth.thumbstitch.rendering

import com.docsmooth.thumbstitch.domain.BoardPoint
import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.GridIntersection
import com.docsmooth.thumbstitch.domain.NormalizedPoint
import com.docsmooth.thumbstitch.domain.StitchRecognizer
import com.docsmooth.thumbstitch.domain.StitchRecognizerConfig
import com.docsmooth.thumbstitch.domain.StrokeCandidate
import com.docsmooth.thumbstitch.domain.StrokeRecognitionResult
import com.docsmooth.thumbstitch.domain.StrokeRejectionReason
import com.docsmooth.thumbstitch.input.StrokeListener
import com.docsmooth.thumbstitch.input.StrokeSample
import kotlin.math.abs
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
    private val config: StitchRecognizerConfig = StitchRecognizerConfig(),
    private val onPreviewChanged: (StrokePreview?) -> Unit,
    private val onResult: (StrokeRecognitionResult) -> Unit,
) : StrokeListener {
    private var start: BoardPoint? = null
    private var anchor: BoardPoint? = null

    override fun onStrokeStarted(sample: StrokeSample) {
        reset()
        val point = transform.screenToBoard(ScreenPoint(sample.x, sample.y))
        if (!point.x.isFinite() || !point.y.isFinite()) return
        val sr = round(point.y).toInt().coerceIn(0, transform.rows)
        val sc = round(point.x).toInt().coerceIn(0, transform.columns)
        val snapped = BoardPoint(sc.toFloat(), sr.toFloat())
        if (hypot(point.x - snapped.x, point.y - snapped.y) > config.snapDistance) return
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
        if (!start.x.isFinite() || !start.y.isFinite() || !end.x.isFinite() || !end.y.isFinite()) {
            return StrokeRecognitionResult.Rejected(StrokeRejectionReason.TOO_FAR_FROM_CORNER)
        }
        val sr = round(start.y).toInt().coerceIn(0, transform.rows)
        val sc = round(start.x).toInt().coerceIn(0, transform.columns)
        val er = round(end.y).toInt().coerceIn(0, transform.rows)
        val ec = round(end.x).toInt().coerceIn(0, transform.columns)
        if (hypot(start.x - sc, start.y - sr) > config.cornerTolerance ||
            hypot(end.x - ec, end.y - er) > config.cornerTolerance
        ) {
            return StrokeRecognitionResult.Rejected(StrokeRejectionReason.TOO_FAR_FROM_CORNER)
        }
        if (sr == er && sc == ec) {
            return StrokeRecognitionResult.Rejected(StrokeRejectionReason.TOO_SHORT)
        }

        val dr = er - sr
        val dc = ec - sc
        val midX = (start.x + end.x) / 2f
        val midY = (start.y + end.y) / 2f

        if (abs(dr) <= 1 && abs(dc) <= 1) {
            val position = cellForStep(sr, sc, er, ec, midX, midY)
            val points = listOf(start, end).map {
                val local = transform.boardToCellLocal(it, position)
                NormalizedPoint(local.x, local.y)
            }
            return recognizer.recognize(StrokeCandidate(position, points))
        }

        if (!config.allowLongStitches) {
            return StrokeRecognitionResult.Rejected(StrokeRejectionReason.CROSSES_MULTIPLE_CELLS)
        }

        val totalTraversal = hypot((end.x - start.x).toDouble(), (end.y - start.y).toDouble())
        val requiredTraversal = hypot(dc.toDouble(), dr.toDouble()) * config.minimumTraversal
        if (totalTraversal < requiredTraversal) {
            return StrokeRecognitionResult.Rejected(StrokeRejectionReason.TOO_SHORT)
        }

        return StrokeRecognitionResult.AcceptedLong(GridIntersection(sr, sc), GridIntersection(er, ec))
    }

    private fun cellForStep(
        sr: Int,
        sc: Int,
        er: Int,
        ec: Int,
        midX: Float,
        midY: Float,
    ): CellPosition = when {
        sr != er && sc != ec -> CellPosition(minOf(sr, er), minOf(sc, ec))
        sr == er -> {
            val col = minOf(sc, ec)
            when {
                sr == 0 -> CellPosition(0, col)
                sr == transform.rows -> CellPosition(transform.rows - 1, col)
                midY < sr -> CellPosition(sr - 1, col)
                else -> CellPosition(sr, col)
            }
        }
        else -> {
            val row = minOf(sr, er)
            when {
                sc == 0 -> CellPosition(row, 0)
                sc == transform.columns -> CellPosition(row, transform.columns - 1)
                midX < sc -> CellPosition(row, sc - 1)
                else -> CellPosition(row, sc)
            }
        }
    }

    private fun reset() {
        start = null
        anchor = null
    }
}
