package com.docsmooth.thumbstitch.domain

import kotlin.math.hypot

data class NormalizedPoint(val x: Float, val y: Float)

data class StrokeCandidate(
    val position: CellPosition,
    val points: List<NormalizedPoint>,
    val crossesMultipleCells: Boolean = false,
    val cancelled: Boolean = false,
)

sealed interface StrokeRecognitionResult {
    data class Accepted(
        val position: CellPosition,
        val connection: StitchConnection,
    ) : StrokeRecognitionResult

    data class AcceptedLong(val start: GridIntersection, val end: GridIntersection) : StrokeRecognitionResult

    data class Rejected(val reason: StrokeRejectionReason) : StrokeRecognitionResult

    data object Cancelled : StrokeRecognitionResult
}

enum class StrokeRejectionReason {
    NOT_OPPOSITE_CORNERS,
    TOO_SHORT,
    TOO_FAR_FROM_CORNER,
    CROSSES_MULTIPLE_CELLS,
}

data class StitchRecognizerConfig(
    val cornerTolerance: Float = DEFAULT_CORNER_TOLERANCE,
    val minimumTraversal: Float = DEFAULT_MINIMUM_TRAVERSAL,
    val snapDistance: Float = DEFAULT_SNAP_DISTANCE,
    val allowLongStitches: Boolean = false,
    val allowedConnections: Set<StitchConnection> = DEFAULT_ALLOWED_CONNECTIONS,
) {
    init {
        require(cornerTolerance.isFinite() && cornerTolerance in 0f..0.5f)
        require(minimumTraversal.isFinite() && minimumTraversal in 0f..1f)
        require(snapDistance.isFinite() && snapDistance in 0f..0.5f)
        require(allowedConnections.isNotEmpty())
    }

    companion object {
        const val DEFAULT_CORNER_TOLERANCE = 0.30f
        const val DEFAULT_MINIMUM_TRAVERSAL = 0.70f
        const val DEFAULT_SNAP_DISTANCE = 0.30f
        val DEFAULT_ALLOWED_CONNECTIONS = setOf(StitchConnection.SLASH, StitchConnection.BACKSLASH)
    }
}

class StitchRecognizer(
    private val config: StitchRecognizerConfig = StitchRecognizerConfig(),
) {
    fun recognize(candidate: StrokeCandidate): StrokeRecognitionResult {
        if (candidate.cancelled) return StrokeRecognitionResult.Cancelled
        if (candidate.crossesMultipleCells) {
            return StrokeRecognitionResult.Rejected(StrokeRejectionReason.CROSSES_MULTIPLE_CELLS)
        }
        if (candidate.points.size < 2) {
            return StrokeRecognitionResult.Rejected(StrokeRejectionReason.TOO_SHORT)
        }

        val start = candidate.points.first()
        val end = candidate.points.last()
        val startCorner = nearestCorner(start)
        val endCorner = nearestCorner(end)
        if (startCorner == null || endCorner == null ||
            !isNearCorner(start, startCorner) || !isNearCorner(end, endCorner)
        ) {
            return StrokeRecognitionResult.Rejected(StrokeRejectionReason.TOO_FAR_FROM_CORNER)
        }

        val connection = connectionFor(startCorner, endCorner)
            ?: return StrokeRecognitionResult.Rejected(StrokeRejectionReason.TOO_SHORT)

        if (connection !in config.allowedConnections) {
            return StrokeRecognitionResult.Rejected(StrokeRejectionReason.NOT_OPPOSITE_CORNERS)
        }

        val traversal = hypot((end.x - start.x).toDouble(), (end.y - start.y).toDouble())
        val idealDistance = hypot(
            (endCorner.columnOffset - startCorner.columnOffset).toDouble(),
            (endCorner.rowOffset - startCorner.rowOffset).toDouble(),
        )
        val minimumTraversal = idealDistance * config.minimumTraversal
        if (traversal < minimumTraversal) {
            return StrokeRecognitionResult.Rejected(StrokeRejectionReason.TOO_SHORT)
        }

        return StrokeRecognitionResult.Accepted(candidate.position, connection)
    }

    private fun nearestCorner(point: NormalizedPoint): CellCorner? {
        if (!point.x.isFinite() || !point.y.isFinite()) return null
        return CellCorner.entries.minByOrNull { corner ->
            val dx = point.x - corner.columnOffset
            val dy = point.y - corner.rowOffset
            dx * dx + dy * dy
        }
    }

    private fun isNearCorner(point: NormalizedPoint, corner: CellCorner): Boolean =
        hypot(
            (point.x - corner.columnOffset).toDouble(),
            (point.y - corner.rowOffset).toDouble(),
        ) <= config.cornerTolerance

    private fun connectionFor(start: CellCorner, end: CellCorner): StitchConnection? =
        when {
            (start == CellCorner.TOP_LEFT && end == CellCorner.BOTTOM_RIGHT) ||
                (start == CellCorner.BOTTOM_RIGHT && end == CellCorner.TOP_LEFT) -> StitchConnection.BACKSLASH
            (start == CellCorner.BOTTOM_LEFT && end == CellCorner.TOP_RIGHT) ||
                (start == CellCorner.TOP_RIGHT && end == CellCorner.BOTTOM_LEFT) -> StitchConnection.SLASH
            (start == CellCorner.TOP_LEFT && end == CellCorner.TOP_RIGHT) ||
                (start == CellCorner.TOP_RIGHT && end == CellCorner.TOP_LEFT) -> StitchConnection.TOP
            (start == CellCorner.BOTTOM_LEFT && end == CellCorner.BOTTOM_RIGHT) ||
                (start == CellCorner.BOTTOM_RIGHT && end == CellCorner.BOTTOM_LEFT) -> StitchConnection.BOTTOM
            (start == CellCorner.TOP_LEFT && end == CellCorner.BOTTOM_LEFT) ||
                (start == CellCorner.BOTTOM_LEFT && end == CellCorner.TOP_LEFT) -> StitchConnection.LEFT
            (start == CellCorner.TOP_RIGHT && end == CellCorner.BOTTOM_RIGHT) ||
                (start == CellCorner.BOTTOM_RIGHT && end == CellCorner.TOP_RIGHT) -> StitchConnection.RIGHT
            else -> null
        }
}
