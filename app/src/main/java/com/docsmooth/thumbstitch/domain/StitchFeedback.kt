package com.docsmooth.thumbstitch.domain

internal enum class StitchFeedback {
    LEG, CROSS, COLOR_ROW, REJECTED, WRONG_COLOR,
}

internal data class StitchStrokeOutcome(
    val progress: PatternProgress,
    val feedback: StitchFeedback? = null,
    val blockedByColorPolicy: Boolean = false,
)

internal fun PatternProgress.applyStitchStroke(
    result: StrokeRecognitionResult,
    colorId: String?,
    policy: StitchValidationPolicy,
): StitchStrokeOutcome = when (result) {
    StrokeRecognitionResult.Cancelled -> StitchStrokeOutcome(this)
    is StrokeRecognitionResult.Rejected -> StitchStrokeOutcome(this, StitchFeedback.REJECTED)
    is StrokeRecognitionResult.AcceptedLong ->
        StitchStrokeOutcome(withLongStitch(result.start, result.end, colorId))
    is StrokeRecognitionResult.Accepted -> applyCellStitch(result, colorId, policy)
}

private fun PatternProgress.applyCellStitch(
    result: StrokeRecognitionResult.Accepted,
    colorId: String?,
    policy: StitchValidationPolicy,
): StitchStrokeOutcome {
    val (position, connection) = result
    val targetColorId = pattern.targetColorAt(position)?.id
    if (!policy.isColorAccepted(colorId, targetColorId)) {
        return StitchStrokeOutcome(this, StitchFeedback.WRONG_COLOR, blockedByColorPolicy = true)
    }
    val updated = withStitchOrEmptyAdjacent(position, connection, colorId) { adjacent ->
        policy.isColorAccepted(colorId, pattern.targetColorAt(adjacent)?.id)
    }
    if (updated === this) {
        val prior = cells[position]
        val duplicate = prior != null && prior.colorId == colorId && connection in prior.connections
        val feedback = when {
            duplicate -> null
            colorId != targetColorId -> StitchFeedback.WRONG_COLOR
            colorId != null -> StitchFeedback.REJECTED
            else -> null
        }
        return StitchStrokeOutcome(this, feedback)
    }

    val stitchedPosition = if (updated.cells[position] !== cells[position]) position
        else checkNotNull(adjacentEdge(position, connection)).first
    val feedback = when {
        colorId != pattern.targetColorAt(stitchedPosition)?.id -> StitchFeedback.WRONG_COLOR
        connection != StitchConnection.BACKSLASH && connection != StitchConnection.SLASH -> null
        !updated.isCellComplete(position) -> StitchFeedback.LEG
        updated.isColorRowComplete(position.row, checkNotNull(colorId)) -> StitchFeedback.COLOR_ROW
        else -> StitchFeedback.CROSS
    }
    return StitchStrokeOutcome(updated, feedback)
}

private fun PatternProgress.isColorRowComplete(row: Int, colorId: String): Boolean {
    var complete = true
    pattern.rows[row].forEachRun { column, length, colorIndex ->
        if (complete && colorIndex.toString() == colorId) {
            for (index in column until column + length) {
                val cell = cells[CellPosition(row, index)]
                if (cell?.colorId != colorId || !cell.hasCross) {
                    complete = false
                    break
                }
            }
        }
    }
    return complete
}

internal fun StitchFeedback.hapticCue(enabled: Boolean, perStitch: Boolean, perRow: Boolean): StitchFeedback? =
    when {
        !enabled -> null
        this == StitchFeedback.COLOR_ROW && perRow -> this
        !perStitch -> null
        this == StitchFeedback.COLOR_ROW -> StitchFeedback.CROSS
        else -> this
    }
