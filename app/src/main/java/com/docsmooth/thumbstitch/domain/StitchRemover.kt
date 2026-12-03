package com.docsmooth.thumbstitch.domain

import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.PI
import kotlin.math.abs

/**
 * Config for stitch remover (thread ripper) behavior.
 * The remover only removes stitches it crosses perpendicularly.
 */
data class StitchRemoverConfig(
    val perpAngleTolerance: Float = DEFAULT_PERP_ANGLE_TOLERANCE,
    val minimumTraversal: Float = DEFAULT_MINIMUM_TRAVERSAL,
    val removeOnePerStroke: Boolean = DEFAULT_REMOVE_ONE_PER_STROKE,
    val protectCompletedCells: Boolean = DEFAULT_PROTECT_COMPLETED_CELLS,
) {
    init {
        require(perpAngleTolerance.isFinite() && perpAngleTolerance in 0f..90f)
        require(minimumTraversal.isFinite() && minimumTraversal in 0f..1f)
    }

    companion object {
        const val DEFAULT_PERP_ANGLE_TOLERANCE = 45f
        const val DEFAULT_MINIMUM_TRAVERSAL = 0.5f
        const val DEFAULT_REMOVE_ONE_PER_STROKE = true
        const val DEFAULT_PROTECT_COMPLETED_CELLS = true
    }
}

sealed interface RemovalResult {
    data class Removed(
        val position: CellPosition,
        val connection: StitchConnection,
        val colorId: String,
    ) : RemovalResult

    data class RemovedNone(val reason: RemovalRejectionReason) : RemovalResult

    data object Cancelled : RemovalResult
}

enum class RemovalRejectionReason {
    TOO_SHORT,
    NOT_CROSSING_DIAGONAL,
    NO_STITCH_AT_LOCATION,
    COMPLETED_CELL_PROTECTED,
}

class StitchRemover(
    private val config: StitchRemoverConfig = StitchRemoverConfig(),
) {
    fun recognize(candidate: StrokeCandidate, progress: PatternProgress): RemovalResult {
        if (candidate.cancelled) return RemovalResult.Cancelled
        if (candidate.points.size < 2) {
            return RemovalResult.RemovedNone(RemovalRejectionReason.TOO_SHORT)
        }

        val start = candidate.points.first()
        val end = candidate.points.last()
        val strokeAngle = atan2((end.y - start.y).toDouble(), (end.x - start.x).toDouble())
        val traversal = hypot((end.x - start.x).toDouble(), (end.y - start.y).toDouble())
        if (traversal < config.minimumTraversal) {
            return RemovalResult.RemovedNone(RemovalRejectionReason.TOO_SHORT)
        }

        val cellPosition = candidate.position
        val cellStitch = progress.cellAt(cellPosition) 
            ?: return RemovalResult.RemovedNone(RemovalRejectionReason.NO_STITCH_AT_LOCATION)

        if (config.protectCompletedCells && cellStitch.isCrossComplete) {
            return RemovalResult.RemovedNone(RemovalRejectionReason.COMPLETED_CELL_PROTECTED)
        }

        for (connection in cellStitch.connections) {
            if (isPerpendicular(strokeAngle, connection)) {
                return RemovalResult.Removed(cellPosition, connection, cellStitch.colorId)
            }
        }

        return RemovalResult.RemovedNone(RemovalRejectionReason.NOT_CROSSING_DIAGONAL)
    }

    private fun isPerpendicular(strokeAngle: Double, connection: StitchConnection): Boolean {
        val connectionAngle = when (connection) {
            StitchConnection.BACKSLASH -> PI / 4
            StitchConnection.SLASH -> -PI / 4
            else -> return false
        }

        val angleDiff = angleDifference(strokeAngle, connectionAngle)
        val toleranceRad = config.perpAngleTolerance * PI / 180f
        return angleDiff <= toleranceRad
    }

    private fun angleDifference(a: Double, b: Double): Double {
        var diff = abs(a - b)
        while (diff > PI) {
            diff = 2 * PI - diff
        }
        diff = abs(diff - PI / 2)
        return diff
    }
}
