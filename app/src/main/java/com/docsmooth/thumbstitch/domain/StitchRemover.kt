package com.docsmooth.thumbstitch.domain

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Config for stitch remover (thread ripper) behavior.
 * The remover removes stitches that its swipe line segment crosses.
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
    sealed interface Removal : RemovalResult

    data class Removed(
        val position: CellPosition,
        val connection: StitchConnection,
        val colorId: String,
    ) : Removal

    data class RemovedLong(val stitch: LongStitch) : Removal

    data class RemovedMultiple(val removals: List<Removal>) : RemovalResult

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
    fun recognize(
        start: BoardPoint,
        end: BoardPoint,
        progress: PatternProgress,
        cancelled: Boolean = false,
    ): RemovalResult {
        if (cancelled) return RemovalResult.Cancelled

        val traversal = hypot((end.x - start.x).toDouble(), (end.y - start.y).toDouble()).toFloat()
        if (traversal < config.minimumTraversal) {
            return RemovalResult.RemovedNone(RemovalRejectionReason.TOO_SHORT)
        }

        val candidates = mutableListOf<RemovalCandidate>()
        var foundProtectedCompletedCell = false

        for ((position, cellStitch) in progress.cells) {
            val protectCompletedCross =
                config.protectCompletedCells && progress.isCellComplete(position)

            for (connection in cellStitch.connections) {
                val (p3, p4) = connectionSegment(position, connection)
                val t = lineSegmentsIntersect(start, end, p3, p4)
                if (t != null) {
                    if (
                        protectCompletedCross &&
                        (connection == StitchConnection.BACKSLASH || connection == StitchConnection.SLASH)
                    ) {
                        foundProtectedCompletedCell = true
                    } else {
                        candidates.add(RemovalCandidate(RemovalResult.Removed(position, connection, cellStitch.colorId), t))
                    }
                }
            }
        }

        for (stitch in progress.longStitches) {
            val from = BoardPoint(stitch.start.column.toFloat(), stitch.start.row.toFloat())
            val to = BoardPoint(stitch.end.column.toFloat(), stitch.end.row.toFloat())
            val t = lineSegmentsIntersect(start, end, from, to)
            if (t != null) candidates.add(RemovalCandidate(RemovalResult.RemovedLong(stitch), t))
        }

        if (candidates.isNotEmpty()) {
            candidates.sortBy { it.t }
            val removals = candidates.map { it.removal }
            return if (config.removeOnePerStroke || removals.size == 1) {
                removals.first()
            } else {
                RemovalResult.RemovedMultiple(removals)
            }
        }

        if (foundProtectedCompletedCell) {
            return RemovalResult.RemovedNone(RemovalRejectionReason.COMPLETED_CELL_PROTECTED)
        }

        if (progress.cells.isEmpty() && progress.longStitches.isEmpty()) {
            return RemovalResult.RemovedNone(RemovalRejectionReason.NO_STITCH_AT_LOCATION)
        }

        return RemovalResult.RemovedNone(RemovalRejectionReason.NOT_CROSSING_DIAGONAL)
    }

    fun recognize(candidate: StrokeCandidate, progress: PatternProgress): RemovalResult {
        if (candidate.cancelled) return RemovalResult.Cancelled
        if (candidate.points.size < 2) {
            return RemovalResult.RemovedNone(RemovalRejectionReason.TOO_SHORT)
        }

        val first = candidate.points.first()
        val last = candidate.points.last()
        val start = BoardPoint(candidate.position.column + first.x, candidate.position.row + first.y)
        val end = BoardPoint(candidate.position.column + last.x, candidate.position.row + last.y)
        return recognize(start, end, progress, candidate.cancelled)
    }

    private fun connectionSegment(
        position: CellPosition,
        connection: StitchConnection,
    ): Pair<BoardPoint, BoardPoint> {
        val c = position.column.toFloat()
        val r = position.row.toFloat()
        return when (connection) {
            StitchConnection.BACKSLASH -> BoardPoint(c, r) to BoardPoint(c + 1f, r + 1f)
            StitchConnection.SLASH -> BoardPoint(c, r + 1f) to BoardPoint(c + 1f, r)
            StitchConnection.TOP -> BoardPoint(c, r) to BoardPoint(c + 1f, r)
            StitchConnection.BOTTOM -> BoardPoint(c, r + 1f) to BoardPoint(c + 1f, r + 1f)
            StitchConnection.LEFT -> BoardPoint(c, r) to BoardPoint(c, r + 1f)
            StitchConnection.RIGHT -> BoardPoint(c + 1f, r) to BoardPoint(c + 1f, r + 1f)
        }
    }

    private fun lineSegmentsIntersect(
        p1: BoardPoint,
        p2: BoardPoint,
        p3: BoardPoint,
        p4: BoardPoint,
    ): Float? {
        val d = (p1.x - p2.x) * (p3.y - p4.y) - (p1.y - p2.y) * (p3.x - p4.x)
        val eps = 1e-5f
        if (abs(d) < eps) {
            val cross = (p2.x - p1.x) * (p3.y - p1.y) - (p2.y - p1.y) * (p3.x - p1.x)
            if (abs(cross) < 0.1f) {
                val minSx = minOf(p1.x, p2.x) - eps
                val maxSx = maxOf(p1.x, p2.x) + eps
                val minSy = minOf(p1.y, p2.y) - eps
                val maxSy = maxOf(p1.y, p2.y) + eps
                val minLx = minOf(p3.x, p4.x)
                val maxLx = maxOf(p3.x, p4.x)
                val minLy = minOf(p3.y, p4.y)
                val maxLy = maxOf(p3.y, p4.y)
                if (maxSx >= minLx && minSx <= maxLx && maxSy >= minLy && minSy <= maxLy) {
                    return 0f
                }
            }
            return null
        }

        val t = ((p1.x - p3.x) * (p3.y - p4.y) - (p1.y - p3.y) * (p3.x - p4.x)) / d
        val u = ((p1.x - p3.x) * (p1.y - p2.y) - (p1.y - p3.y) * (p1.x - p2.x)) / d

        if (t in -eps..(1f + eps) && u in -eps..(1f + eps)) {
            return t.coerceIn(0f, 1f)
        }
        return null
    }

    private data class RemovalCandidate(val removal: RemovalResult.Removal, val t: Float)
}
