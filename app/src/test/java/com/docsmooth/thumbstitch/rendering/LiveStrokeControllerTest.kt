package com.docsmooth.thumbstitch.rendering

import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.StitchConnection
import com.docsmooth.thumbstitch.domain.StrokeRecognitionResult
import com.docsmooth.thumbstitch.domain.StrokeRejectionReason
import com.docsmooth.thumbstitch.input.StrokeSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveStrokeControllerTest {
    // 10px cells with no offset: board (x, y) == screen (10x, 10y).
    private val transform = BoardTransform(BoardLayout(0f, 0f, 10f), 3, 3)
    private val previews = mutableListOf<StrokePreview?>()
    private val results = mutableListOf<StrokeRecognitionResult>()
    private val controller = LiveStrokeController(
        transform,
        onPreviewChanged = { previews += it },
        onResult = { results += it },
    )

    private fun s(x: Float, y: Float) = StrokeSample(x, y, 0L)

    @Test
    fun previewStaysAnchoredToStartIntersectionAndFollowsPointer() {
        controller.onStrokeStarted(s(11f, 9f))
        controller.onStrokeMoved(s(17f, 16f))
        assertEquals(StrokePreview(BoardPoint(1f, 1f), BoardPoint(1.7f, 1.6f)), previews.last())
        assertTrue(results.isEmpty())
    }

    @Test
    fun strokeCompletesOnlyOnReleaseBetweenOppositeCorners() {
        controller.onStrokeStarted(s(10f, 10f))
        controller.onStrokeMoved(s(20f, 20f))
        assertTrue(results.isEmpty())
        controller.onStrokeFinished(s(20f, 20f))
        assertEquals(
            listOf<StrokeRecognitionResult>(
                StrokeRecognitionResult.Accepted(CellPosition(1, 1), StitchConnection.BACKSLASH),
            ),
            results,
        )
        assertNull(previews.last())
    }

    @Test
    fun releaseAwayFromConnectionPointIsRejected() {
        controller.onStrokeStarted(s(10f, 10f))
        controller.onStrokeFinished(s(15f, 15f))
        assertEquals(
            StrokeRecognitionResult.Rejected(StrokeRejectionReason.TOO_FAR_FROM_CORNER),
            results.single(),
        )
    }

    @Test
    fun startAwayFromConnectionPointBeginsNoStroke() {
        controller.onStrokeStarted(s(15f, 15f))
        controller.onStrokeFinished(s(20f, 20f))
        assertTrue(previews.isEmpty())
        assertTrue(results.isEmpty())
    }

    @Test
    fun cancellationClearsPreviewAndReportsCancelled() {
        controller.onStrokeStarted(s(10f, 10f))
        controller.onStrokeCancelled()
        assertNull(previews.last())
        assertEquals(StrokeRecognitionResult.Cancelled, results.single())
        controller.onStrokeFinished(s(20f, 20f))
        assertEquals(1, results.size)
    }

    @Test
    fun zoomedAndPannedStrokesPreserveBothDiagonalOrientations() {
        val transformed = BoardTransform(BoardLayout(10f, 20f, 10f), 3, 3, zoom = 3f, panX = -8f, panY = 7f)
        val transformedResults = mutableListOf<StrokeRecognitionResult>()
        val transformedController = LiveStrokeController(
            transformed,
            onPreviewChanged = {},
            onResult = { transformedResults += it },
        )
        fun sample(point: BoardPoint): StrokeSample {
            val screen = transformed.boardToScreen(point)
            return s(screen.x, screen.y)
        }
        transformedController.onStrokeStarted(sample(BoardPoint(1f, 1f)))
        transformedController.onStrokeFinished(sample(BoardPoint(2f, 2f)))
        transformedController.onStrokeStarted(sample(BoardPoint(1f, 2f)))
        transformedController.onStrokeFinished(sample(BoardPoint(2f, 1f)))
        assertEquals(
            listOf(
                StrokeRecognitionResult.Accepted(CellPosition(1, 1), StitchConnection.BACKSLASH),
                StrokeRecognitionResult.Accepted(CellPosition(1, 1), StitchConnection.SLASH),
            ),
            transformedResults,
        )
    }
}
