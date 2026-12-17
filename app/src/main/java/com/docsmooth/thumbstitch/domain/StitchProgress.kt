package com.docsmooth.thumbstitch.domain

import java.util.Collections

data class CellPosition(val row: Int, val column: Int) {
    fun intersection(corner: CellCorner): GridIntersection =
        GridIntersection(row + corner.rowOffset, column + corner.columnOffset)
}

data class GridIntersection(val row: Int, val column: Int)

enum class CellCorner(val rowOffset: Int, val columnOffset: Int) {
    TOP_LEFT(0, 0),
    TOP_RIGHT(0, 1),
    BOTTOM_LEFT(1, 0),
    BOTTOM_RIGHT(1, 1),
}

enum class StitchConnection(val start: CellCorner, val end: CellCorner) {
    BACKSLASH(CellCorner.TOP_LEFT, CellCorner.BOTTOM_RIGHT),
    SLASH(CellCorner.BOTTOM_LEFT, CellCorner.TOP_RIGHT),
    TOP(CellCorner.TOP_LEFT, CellCorner.TOP_RIGHT),
    BOTTOM(CellCorner.BOTTOM_LEFT, CellCorner.BOTTOM_RIGHT),
    LEFT(CellCorner.TOP_LEFT, CellCorner.BOTTOM_LEFT),
    RIGHT(CellCorner.TOP_RIGHT, CellCorner.BOTTOM_RIGHT),
}

class StitchCellProgress(colorId: String, connections: Set<StitchConnection>) {
    val colorId: String = colorId
    val connections: Set<StitchConnection> = Collections.unmodifiableSet(connections.toSet())

    /** True when both diagonal legs are present, regardless of target-color correctness. */
    val hasCross: Boolean
        get() = StitchConnection.BACKSLASH in this.connections && StitchConnection.SLASH in this.connections

    init {
        require(colorId.isNotBlank()) { "Stitched color ID must not be blank" }
        require(this.connections.isNotEmpty()) { "A stitched cell must have at least one connection" }
    }

    fun withConnection(connection: StitchConnection): StitchCellProgress =
        if (connection in connections) this else StitchCellProgress(colorId, connections + connection)
}

class PatternProgress(
    val pattern: Pattern,
    patternId: String = pattern.id,
    patternRevision: Int = pattern.revision,
    cells: Map<CellPosition, StitchCellProgress> = emptyMap(),
) {
    val patternId: String = patternId
    val patternRevision: Int = patternRevision
    val cells: Map<CellPosition, StitchCellProgress> = Collections.unmodifiableMap(cells.toMap())

    init {
        require(patternId == pattern.id && patternRevision == pattern.revision) {
            "Progress pattern identity and revision must match the pattern"
        }
        for ((position, progress) in this.cells) {
            pattern.requireContains(position)
            require(pattern.palette.any { it.id == progress.colorId }) {
                "Unknown stitched color ID ${progress.colorId}"
            }
        }
    }

    fun cellAt(position: CellPosition): StitchCellProgress? {
        pattern.requireContains(position)
        return cells[position]
    }

    fun isCellComplete(position: CellPosition): Boolean {
        val cell = cellAt(position) ?: return false
        val targetColorId = pattern.targetColorAt(position)?.id ?: return false
        return cell.hasCross && cell.colorId == targetColorId
    }

    val completedCellCount: Int
        get() = cells.keys.count(::isCellComplete)

    /**
     * Records a recognized stitch. The caller is responsible for color validation;
     * this method accepts any provided color without policy enforcement.
     * A null color represents fabric, which can currently be stitched in FREEFORM mode.
     */
    fun withStitch(
        position: CellPosition,
        connection: StitchConnection,
        colorId: String? = pattern.targetColorAt(position)?.id,
    ): PatternProgress {
        require(colorId == null || pattern.palette.any { it.id == colorId }) {
            "Unknown stitched color ID $colorId"
        }
        if (colorId == null) return this
        val existing = cells[position]
        if (existing != null && existing.colorId != colorId) return this
        val updated = existing?.withConnection(connection) ?: StitchCellProgress(colorId, setOf(connection))
        return if (updated === existing) this else withCell(position, updated)
    }

    fun withCell(position: CellPosition, progress: StitchCellProgress?): PatternProgress {
        pattern.requireContains(position)
        val updated = if (progress == null) cells - position else cells + (position to progress)
        return PatternProgress(pattern, patternId, patternRevision, updated)
    }

    /**
     * Returns the adjacent cell and corresponding shared-edge connection for [connection],
     * or null for diagonals and outer board borders.
     */
    fun adjacentEdge(position: CellPosition, connection: StitchConnection): Pair<CellPosition, StitchConnection>? {
        pattern.requireContains(position)
        return when (connection) {
            StitchConnection.TOP ->
                if (position.row > 0) CellPosition(position.row - 1, position.column) to StitchConnection.BOTTOM else null
            StitchConnection.BOTTOM ->
                if (position.row + 1 < pattern.height) CellPosition(position.row + 1, position.column) to StitchConnection.TOP else null
            StitchConnection.LEFT ->
                if (position.column > 0) CellPosition(position.row, position.column - 1) to StitchConnection.RIGHT else null
            StitchConnection.RIGHT ->
                if (position.column + 1 < pattern.width) CellPosition(position.row, position.column + 1) to StitchConnection.LEFT else null
            StitchConnection.BACKSLASH, StitchConnection.SLASH -> null
        }
    }

    /**
     * Records [connection] in [position] with [colorId], or if [position] already holds a different
     * color, falls back to the empty adjacent cell sharing that edge when [canAcceptCell] permits.
     */
    fun withStitchOrEmptyAdjacent(
        position: CellPosition,
        connection: StitchConnection,
        colorId: String?,
        canAcceptCell: (CellPosition) -> Boolean = { true },
    ): PatternProgress {
        val primary = withStitch(position, connection, colorId)
        if (primary !== this || colorId == null) return primary
        val existing = cells[position] ?: return primary
        if (existing.colorId == colorId) return primary
        val (adjacentPos, adjacentConnection) = adjacentEdge(position, connection) ?: return primary
        if (cellAt(adjacentPos) != null || !canAcceptCell(adjacentPos)) return primary
        return withStitch(adjacentPos, adjacentConnection, colorId)
    }

    /**
     * Removes a single connection from a cell (thread ripper behavior).
     * If this is the last connection, the cell is removed entirely.
     * If colors don't match, no change occurs.
     */
    fun removeConnection(position: CellPosition, connection: StitchConnection, colorId: String): PatternProgress {
        pattern.requireContains(position)
        val existing = cells[position] ?: return this
        if (existing.colorId != colorId) return this
        val remaining = existing.connections - connection
        return if (remaining.isEmpty()) {
            withCell(position, null)
        } else {
            withCell(position, StitchCellProgress(existing.colorId, remaining))
        }
    }
}
