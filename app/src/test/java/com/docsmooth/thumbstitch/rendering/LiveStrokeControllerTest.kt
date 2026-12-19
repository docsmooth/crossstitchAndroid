package com.docsmooth.thumbstitch.rendering

import com.docsmooth.thumbstitch.domain.BoardPoint
import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.GridIntersection
import com.docsmooth.thumbstitch.domain.StitchAcceptancePolicy
import com.docsmooth.thumbstitch.domain.StitchConnection
import com.docsmooth.thumbstitch.domain.StitchRecognizer
import com.docsmooth.thumbstitch.domain.StitchValidationPolicy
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

    @Test
    fun freeformAcceptsSingleCellOrthogonalEdgesIncludingOuterBorders() {
        val config = StitchValidationPolicy(StitchAcceptancePolicy.FREEFORM).geometryConfig()
        val freeformResults = mutableListOf<StrokeRecognitionResult>()
        val freeform = LiveStrokeController(
            transform,
            recognizer = StitchRecognizer(config),
            config = config,
            onPreviewChanged = {},
            onResult = { freeformResults += it },
        )

        // Top border (slightly outside top edge)
        freeform.onStrokeStarted(s(0f, -1f))
        freeform.onStrokeFinished(s(10f, -1f))
        // Bottom border (exact outer bottom edge y == 30)
        freeform.onStrokeStarted(s(0f, 30f))
        freeform.onStrokeFinished(s(10f, 30f))
        // Left border
        freeform.onStrokeStarted(s(-1f, 10f))
        freeform.onStrokeFinished(s(-1f, 20f))
        // Right border (exact outer right edge x == 30)
        freeform.onStrokeStarted(s(30f, 10f))
        freeform.onStrokeFinished(s(30f, 20f))

        assertEquals(
            listOf(
                StrokeRecognitionResult.Accepted(CellPosition(0, 0), StitchConnection.TOP),
                StrokeRecognitionResult.Accepted(CellPosition(2, 0), StitchConnection.BOTTOM),
                StrokeRecognitionResult.Accepted(CellPosition(1, 0), StitchConnection.LEFT),
                StrokeRecognitionResult.Accepted(CellPosition(1, 2), StitchConnection.RIGHT),
            ),
            freeformResults,
        )
    }

    @Test
    fun freeformRecognizesOneLongStitchFromDownAndUpEndpoints() {
        val config = StitchValidationPolicy(StitchAcceptancePolicy.FREEFORM).geometryConfig()
        val freeformResults = mutableListOf<StrokeRecognitionResult>()
        val freeform = LiveStrokeController(
            transform,
            recognizer = StitchRecognizer(config),
            config = config,
            onPreviewChanged = {},
            onResult = { freeformResults += it },
        )

        val cases = listOf(
            GridIntersection(0, 0) to GridIntersection(0, 3),
            GridIntersection(3, 1) to GridIntersection(0, 1),
            GridIntersection(0, 0) to GridIntersection(3, 3),
            GridIntersection(0, 0) to GridIntersection(1, 2),
        )
        for ((start, end) in cases) {
            freeform.onStrokeStarted(s(start.column * 10f, start.row * 10f))
            freeform.onStrokeMoved(s(30f, 20f))
            assertTrue(freeformResults.isEmpty())
            freeform.onStrokeFinished(s(end.column * 10f, end.row * 10f))
            assertEquals(StrokeRecognitionResult.AcceptedLong(start, end), freeformResults.single())
            freeformResults.clear()
        }
    }

    @Test
    fun longStitchesStillRequireValidEndpointsAndMinimumTraversal() {
        val config = StitchValidationPolicy(StitchAcceptancePolicy.FREEFORM).geometryConfig()
            .copy(minimumTraversal = 0.9f)
        val freeform = LiveStrokeController(
            transform, recognizer = StitchRecognizer(config), config = config,
            onPreviewChanged = {}, onResult = { results += it },
        )
        freeform.onStrokeStarted(s(4f, 0f))
        freeform.onStrokeFinished(s(16f, 0f))
        assertEquals(StrokeRecognitionResult.Rejected(StrokeRejectionReason.TOO_SHORT), results.single())
        results.clear()
        freeform.onStrokeStarted(s(0f, 0f))
        freeform.onStrokeFinished(s(Float.NaN, 0f))
        assertEquals(StrokeRecognitionResult.Rejected(StrokeRejectionReason.TOO_FAR_FROM_CORNER), results.single())
    }

    @Test
    fun cellConnectionFiltersDoNotDisallowLongStitches() {
        val config = StitchValidationPolicy(StitchAcceptancePolicy.FREEFORM).geometryConfig()
            .copy(allowedConnections = setOf(StitchConnection.TOP))
        val freeform = LiveStrokeController(
            transform, recognizer = StitchRecognizer(config), config = config,
            onPreviewChanged = {}, onResult = { results += it },
        )
        freeform.onStrokeStarted(s(0f, 0f))
        freeform.onStrokeFinished(s(20f, 10f))
        assertEquals(
            StrokeRecognitionResult.AcceptedLong(GridIntersection(0, 0), GridIntersection(1, 2)),
            results.single(),
        )
    }

    @Test
    fun strictAssistRejectsMultiCellAndOrthogonalStrokes() {
        val config = StitchValidationPolicy(StitchAcceptancePolicy.STRICT_ASSIST).geometryConfig()
        val strictResults = mutableListOf<StrokeRecognitionResult>()
        val strict = LiveStrokeController(
            transform,
            recognizer = StitchRecognizer(config),
            config = config,
            onPreviewChanged = {},
            onResult = { strictResults += it },
        )

        strict.onStrokeStarted(s(0f, 0f))
        strict.onStrokeFinished(s(20f, 20f))
        strict.onStrokeStarted(s(0f, 0f))
        strict.onStrokeFinished(s(10f, 0f))

        assertEquals(
            listOf(
                StrokeRecognitionResult.Rejected(StrokeRejectionReason.CROSSES_MULTIPLE_CELLS),
                StrokeRecognitionResult.Rejected(StrokeRejectionReason.NOT_OPPOSITE_CORNERS),
            ),
            strictResults,
        )
    }
}
