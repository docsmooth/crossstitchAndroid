package com.docsmooth.thumbstitch.rendering

import com.docsmooth.thumbstitch.domain.CellPosition
import kotlin.math.round

internal data class ScreenPoint(val x: Float, val y: Float)
internal data class BoardPoint(val x: Float, val y: Float)
internal data class CellLocalPoint(val x: Float, val y: Float)
internal data class LocatedCell(val position: CellPosition, val point: CellLocalPoint)

/**
 * Board coordinates are measured in cells from the top-left corner. Zoom is
 * relative to the fitted cell size, and pan is in screen pixels after zoom.
 */
internal class BoardTransform(
    layout: BoardLayout,
    private val columns: Int,
    private val rows: Int,
    zoom: Float = 1f,
    panX: Float = 0f,
    panY: Float = 0f,
) {
    private val originX = layout.left + panX
    private val originY = layout.top + panY
    private val scale = layout.cellSize * zoom

    init {
        require(columns > 0 && rows > 0)
        require(layout.left.isFinite() && layout.top.isFinite())
        require(layout.cellSize.isFinite() && layout.cellSize > 0f)
        require(zoom.isFinite() && zoom > 0f && panX.isFinite() && panY.isFinite())
        require(originX.isFinite() && originY.isFinite() && scale.isFinite() && scale > 0f)
    }

    fun screenToBoard(point: ScreenPoint): BoardPoint =
        BoardPoint(screenToBoardAxis(point.x, originX), screenToBoardAxis(point.y, originY))

    fun boardToScreen(point: BoardPoint): ScreenPoint =
        ScreenPoint(originX + point.x * scale, originY + point.y * scale)

    /** The board is half-open: right and bottom edges are outside. */
    fun boardToCell(point: BoardPoint): LocatedCell? {
        if (!point.x.isFinite() || !point.y.isFinite() ||
            point.x < 0f || point.y < 0f || point.x >= columns || point.y >= rows
        ) return null
        val position = CellPosition(row = point.y.toInt(), column = point.x.toInt())
        return LocatedCell(position, boardToCellLocal(point, position))
    }

    // Local points may lie outside 0..1 when following a stroke beyond its starting cell.
    fun boardToCellLocal(point: BoardPoint, position: CellPosition): CellLocalPoint {
        requireCell(position)
        return CellLocalPoint(point.x - position.column, point.y - position.row)
    }

    fun cellLocalToBoard(position: CellPosition, point: CellLocalPoint): BoardPoint {
        requireCell(position)
        return BoardPoint(position.column + point.x, position.row + point.y)
    }

    private fun screenToBoardAxis(value: Float, origin: Float): Float {
        val coordinate = (value - origin) / scale
        val boundary = round(coordinate)
        // Preserve the exact grid lines produced by boardToScreen despite inverse rounding.
        return if (coordinate.isFinite() && value == origin + boundary * scale) boundary else coordinate
    }

    private fun requireCell(position: CellPosition) {
        require(position.column in 0 until columns && position.row in 0 until rows)
    }
}
