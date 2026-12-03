package com.docsmooth.thumbstitch.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class StitchRecognizerTest {
    private val position = CellPosition(2, 3)
    private val recognizer = StitchRecognizer()

    @Test
    fun recognizesAllFourCornerToOppositeCornerDirections() {
        val cases = listOf(
            points(0f, 0f, 1f, 1f) to StitchConnection.BACKSLASH,
            points(1f, 1f, 0f, 0f) to StitchConnection.BACKSLASH,
            points(0f, 1f, 1f, 0f) to StitchConnection.SLASH,
            points(1f, 0f, 0f, 1f) to StitchConnection.SLASH,
        )

        for ((stroke, connection) in cases) {
            assertEquals(
                StrokeRecognitionResult.Accepted(position, connection),
                recognizer.recognize(StrokeCandidate(position, stroke)),
            )
        }
    }

    @Test
    fun acceptsStartAndEndAtTheCornerToleranceBoundary() {
        val tolerance = StitchRecognizerConfig.DEFAULT_CORNER_TOLERANCE
        assertAccepted(
            points(tolerance, 0f, 1f - tolerance, 1f),
            StitchConnection.BACKSLASH,
        )
        assertAccepted(
            points(0f, 1f - tolerance, 1f, tolerance),
            StitchConnection.SLASH,
        )
    }

    @Test
    fun acceptsStartAndEndJustInsideCornerTolerance() {
        val tolerance = StitchRecognizerConfig.DEFAULT_CORNER_TOLERANCE - 0.001f
        assertAccepted(
            points(tolerance, 0f, 1f - tolerance, 1f),
            StitchConnection.BACKSLASH,
        )
    }

    @Test
    fun rejectsStartOrEndJustOutsideCornerTolerance() {
        val outside = StitchRecognizerConfig.DEFAULT_CORNER_TOLERANCE + 0.001f
        assertRejected(
            points(outside, 0f, 1f, 1f),
            StrokeRejectionReason.TOO_FAR_FROM_CORNER,
        )
        assertRejected(
            points(0f, 0f, 1f - outside, 1f),
            StrokeRejectionReason.TOO_FAR_FROM_CORNER,
        )
    }

    @Test
    fun rejectsOppositeCornerStrokeBelowMinimumTraversal() {
        assertRejected(
            points(0.21f, 0.21f, 0.79f, 0.79f),
            StrokeRejectionReason.TOO_SHORT,
        )
    }

    @Test
    fun acceptsOppositeCornerStrokeJustAboveMinimumTraversal() {
        assertAccepted(
            points(0.1f, 0.1f, 0.801f, 0.801f),
            StitchConnection.BACKSLASH,
        )
    }

    @Test
    fun rejectsMostlyHorizontalAndVerticalStrokes() {
        for (stroke in listOf(
            points(0f, 0f, 1f, 0f),
            points(0f, 1f, 1f, 1f),
            points(0f, 0f, 0f, 1f),
            points(1f, 0f, 1f, 1f),
        )) {
            assertRejected(stroke, StrokeRejectionReason.NOT_OPPOSITE_CORNERS)
        }
    }

    @Test
    fun rejectsEndpointsThatAreNotNearAnyCorner() {
        assertRejected(
            points(0.5f, 0.5f, 1f, 1f),
            StrokeRejectionReason.TOO_FAR_FROM_CORNER,
        )
        assertRejected(
            points(0f, 0f, 0.5f, 0.5f),
            StrokeRejectionReason.TOO_FAR_FROM_CORNER,
        )
    }

    @Test
    fun rejectsNonFiniteEndpointCoordinates() {
        assertRejected(
            points(Float.NaN, 0f, 1f, 1f),
            StrokeRejectionReason.TOO_FAR_FROM_CORNER,
        )
        assertRejected(
            points(0f, 0f, Float.POSITIVE_INFINITY, 1f),
            StrokeRejectionReason.TOO_FAR_FROM_CORNER,
        )
    }

    @Test
    fun rejectsStrokeMarkedAsCrossingMultipleCells() {
        assertEquals(
            StrokeRecognitionResult.Rejected(StrokeRejectionReason.CROSSES_MULTIPLE_CELLS),
            recognizer.recognize(
                StrokeCandidate(position, points(0f, 0f, 1f, 1f), crossesMultipleCells = true),
            ),
        )
    }

    @Test
    fun noisyIntermediatePointsDoNotChangeValidDiagonalClassification() {
        val stroke = listOf(
            NormalizedPoint(0.02f, -0.02f),
            NormalizedPoint(0.18f, 0.31f),
            NormalizedPoint(0.47f, 0.42f),
            NormalizedPoint(0.72f, 0.81f),
            NormalizedPoint(0.99f, 1.02f),
        )

        assertEquals(
            StrokeRecognitionResult.Accepted(position, StitchConnection.BACKSLASH),
            recognizer.recognize(StrokeCandidate(position, stroke)),
        )
    }

    @Test
    fun returnsCancelledWhenCandidateWasCancelledByAnotherPointer() {
        assertEquals(
            StrokeRecognitionResult.Cancelled,
            recognizer.recognize(StrokeCandidate(position, points(0f, 0f, 1f, 1f), cancelled = true)),
        )
    }

    @Test
    fun classificationDependsOnlyOnNormalizedCoordinatesAndRetainsCellPosition() {
        val normalized = points(0.1f, 0.1f, 0.9f, 0.9f)
        assertEquals(
            StrokeRecognitionResult.Accepted(position, StitchConnection.BACKSLASH),
            recognizer.recognize(StrokeCandidate(position, normalized)),
        )
        assertEquals(
            StrokeRecognitionResult.Accepted(CellPosition(0, 0), StitchConnection.BACKSLASH),
            recognizer.recognize(StrokeCandidate(CellPosition(0, 0), normalized)),
        )
    }

    @Test
    fun rejectsMissingOrSinglePointStrokesAsTooShort() {
        for (stroke in listOf(emptyList(), listOf(NormalizedPoint(0f, 0f)))) {
            assertRejected(stroke, StrokeRejectionReason.TOO_SHORT)
        }
    }

    @Test
    fun cancellationTakesPrecedenceOverOtherRejections() {
        assertEquals(
            StrokeRecognitionResult.Cancelled,
            recognizer.recognize(
                StrokeCandidate(position, emptyList(), crossesMultipleCells = true, cancelled = true),
            ),
        )
    }

    @Test
    fun configurationRejectsInvalidToleranceAndTraversalValues() {
        for (tolerance in listOf(-0.1f, 0.51f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertInvalid { StitchRecognizerConfig(cornerTolerance = tolerance) }
        }
        for (traversal in listOf(-0.1f, 1.1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertInvalid { StitchRecognizerConfig(minimumTraversal = traversal) }
        }
    }

    @Test
    fun recognizesOrthogonalEdgesInBothDirectionsWhenAllowedByPolicy() {
        val freeform = StitchRecognizer(StitchValidationPolicy(StitchAcceptancePolicy.FREEFORM).geometryConfig())
        val cases = listOf(
            points(0f, 0f, 1f, 0f) to StitchConnection.TOP,
            points(1f, 0f, 0f, 0f) to StitchConnection.TOP,
            points(0f, 1f, 1f, 1f) to StitchConnection.BOTTOM,
            points(1f, 1f, 0f, 1f) to StitchConnection.BOTTOM,
            points(0f, 0f, 0f, 1f) to StitchConnection.LEFT,
            points(0f, 1f, 0f, 0f) to StitchConnection.LEFT,
            points(1f, 0f, 1f, 1f) to StitchConnection.RIGHT,
            points(1f, 1f, 1f, 0f) to StitchConnection.RIGHT,
        )

        for ((stroke, connection) in cases) {
            assertEquals(
                StrokeRecognitionResult.Accepted(position, connection),
                freeform.recognize(StrokeCandidate(position, stroke)),
            )
        }
    }

    @Test
    fun orthogonalEdgeTraversalScalesAgainstEdgeLengthNotDiagonalLength() {
        val freeform = StitchRecognizer(StitchValidationPolicy(StitchAcceptancePolicy.FREEFORM).geometryConfig())
        assertEquals(
            StrokeRecognitionResult.Accepted(position, StitchConnection.TOP),
            freeform.recognize(StrokeCandidate(position, points(0.2f, 0f, 0.8f, 0f))),
        )
        assertEquals(
            StrokeRecognitionResult.Rejected(StrokeRejectionReason.TOO_SHORT),
            freeform.recognize(StrokeCandidate(position, points(0.2f, 0f, 0.6f, 0f))),
        )
    }

    @Test
    fun rejectsSameCornerStrokesAsTooShort() {
        val freeform = StitchRecognizer(StitchValidationPolicy(StitchAcceptancePolicy.FREEFORM).geometryConfig())
        assertEquals(
            StrokeRecognitionResult.Rejected(StrokeRejectionReason.TOO_SHORT),
            freeform.recognize(StrokeCandidate(position, points(0.1f, 0.1f, 0.2f, 0.2f))),
        )
    }

    private fun assertAccepted(points: List<NormalizedPoint>, connection: StitchConnection) {
        assertEquals(
            StrokeRecognitionResult.Accepted(position, connection),
            recognizer.recognize(StrokeCandidate(position, points)),
        )
    }

    private fun assertRejected(points: List<NormalizedPoint>, reason: StrokeRejectionReason) {
        assertEquals(
            StrokeRecognitionResult.Rejected(reason),
            recognizer.recognize(StrokeCandidate(position, points)),
        )
    }

    private fun points(startX: Float, startY: Float, endX: Float, endY: Float) =
        listOf(NormalizedPoint(startX, startY), NormalizedPoint(endX, endY))

    private fun assertInvalid(block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
        }
    }
}
