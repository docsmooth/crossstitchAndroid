package com.docsmooth.thumbstitch.rendering

import com.docsmooth.thumbstitch.domain.GridIntersection
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.StitchConnection

internal data class BoardLayout(val left: Float, val top: Float, val cellSize: Float)

internal fun fitBoard(
    availableWidth: Float,
    availableHeight: Float,
    columns: Int,
    rows: Int,
    padding: Float,
): BoardLayout {
    require(columns > 0 && rows > 0)
    require(availableWidth >= 0f && availableHeight >= 0f && padding >= 0f)
    val cellSize = minOf(
        (availableWidth - 2 * padding).coerceAtLeast(0f) / columns,
        (availableHeight - 2 * padding).coerceAtLeast(0f) / rows,
    )
    return BoardLayout(
        left = (availableWidth - columns * cellSize) / 2f,
        top = (availableHeight - rows * cellSize) / 2f,
        cellSize = cellSize,
    )
}

internal fun PatternProgress.forEachThread(
    action: (GridIntersection, GridIntersection, String) -> Unit,
) {
    val orderedCells = cells.entries.sortedWith(
        compareBy({ it.key.row }, { it.key.column }),
    )
    for ((position, cell) in orderedCells) {
        for (connection in StitchConnection.entries) {
            if (connection in cell.connections) {
                action(position.intersection(connection.start), position.intersection(connection.end), cell.colorId)
            }
        }
    }
    longStitches.sortedWith(
        compareBy({ it.start.row }, { it.start.column }, { it.end.row }, { it.end.column }, { it.colorId }),
    ).forEach { action(it.start, it.end, it.colorId) }
}
