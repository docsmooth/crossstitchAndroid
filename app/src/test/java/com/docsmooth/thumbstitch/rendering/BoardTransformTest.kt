package com.docsmooth.thumbstitch.rendering

import com.docsmooth.thumbstitch.domain.BoardPoint
import com.docsmooth.thumbstitch.domain.CellPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class BoardTransformTest {
    private val layout = fitBoard(100f, 60f, columns = 3, rows = 2, padding = 10f)

    @Test
    fun fittedLayoutAndPanZoomRoundTripBetweenScreenAndBoard() {
        val transform = BoardTransform(layout, 3, 2, zoom = 2f, panX = 7f, panY = -3f)
        assertEquals(ScreenPoint(27f, 7f), transform.boardToScreen(BoardPoint(0f, 0f)))
        assertEquals(ScreenPoint(87f, 57f), transform.boardToScreen(BoardPoint(1.5f, 1.25f)))
        for (point in listOf(BoardPoint(0f, 0f), BoardPoint(1.5f, 1.25f), BoardPoint(-0.5f, 3f))) {
            val result = transform.screenToBoard(transform.boardToScreen(point))
            assertEquals(point.x, result.x, 0.00001f)
            assertEquals(point.y, result.y, 0.00001f)
        }
        val screen = ScreenPoint(42f, -12f)
        val result = transform.boardToScreen(transform.screenToBoard(screen))
        assertEquals(screen.x, result.x, 0.00001f)
        assertEquals(screen.y, result.y, 0.00001f)
    }

    @Test
    fun zoomAndPanPreserveCellLocalGeometry() {
        val board = BoardPoint(1.25f, 0.75f)
        val expected = LocatedCell(CellPosition(0, 1), CellLocalPoint(0.25f, 0.75f))
        for (transform in listOf(
            BoardTransform(layout, 3, 2),
            BoardTransform(layout, 3, 2, zoom = 4f, panX = -25f, panY = 13f),
        )) {
            assertEquals(expected, transform.boardToCell(transform.screenToBoard(transform.boardToScreen(board))))
        }
    }

    @Test
    fun cellBoundariesAreHalfOpenAndOutsidePointsAreRejected() {
        val transform = BoardTransform(layout, 3, 2)
        assertEquals(LocatedCell(CellPosition(0, 0), CellLocalPoint(0f, 0f)), transform.boardToCell(BoardPoint(0f, 0f)))
        assertEquals(LocatedCell(CellPosition(1, 1), CellLocalPoint(0f, 0f)), transform.boardToCell(BoardPoint(1f, 1f)))
        assertEquals(
            LocatedCell(CellPosition(1, 2), CellLocalPoint(0.5f, 0.5f)),
            transform.boardToCell(BoardPoint(2.5f, 1.5f)),
        )
        for (point in listOf(
            BoardPoint(-0.001f, 0f), BoardPoint(0f, -0.001f),
            BoardPoint(3f, 1f), BoardPoint(1f, 2f), BoardPoint(3f, 2f),
            BoardPoint(Float.NaN, 0f), BoardPoint(0f, Float.POSITIVE_INFINITY),
        )) {
            assertNull(transform.boardToCell(point))
        }
    }

    @Test
    fun renderedBoundariesRoundTripWithFractionalCellSizes() {
        val fractionalLayout = fitBoard(1080f, 1080f, columns = 20, rows = 20, padding = 48f)
        for (transform in listOf(
            BoardTransform(fractionalLayout, 20, 20),
            BoardTransform(fractionalLayout, 20, 20, zoom = 1.3f, panX = 7.5f, panY = -11.25f),
        )) {
            for (index in 0..20) {
                val boundary = BoardPoint(index.toFloat(), index.toFloat())
                val roundTrip = transform.screenToBoard(transform.boardToScreen(boundary))
                assertEquals(boundary, roundTrip)
                if (index < 20) {
                    assertEquals(
                        LocatedCell(CellPosition(index, index), CellLocalPoint(0f, 0f)),
                        transform.boardToCell(roundTrip),
                    )
                } else {
                    assertNull(transform.boardToCell(roundTrip))
                }
            }
        }
    }

    @Test
    fun localCoordinatesRoundTripIncludingCornersAndOutOfCellStrokePoints() {
        val transform = BoardTransform(layout, 3, 2)
        val cell = CellPosition(1, 2)
        for (point in listOf(CellLocalPoint(0f, 0f), CellLocalPoint(1f, 1f), CellLocalPoint(-0.5f, 1.25f))) {
            val board = transform.cellLocalToBoard(cell, point)
            assertEquals(point, transform.boardToCellLocal(board, cell))
        }
        assertThrows(IllegalArgumentException::class.java) {
            transform.cellLocalToBoard(CellPosition(2, 0), CellLocalPoint(0f, 0f))
        }
    }

    @Test
    fun rejectsNonInvertibleOrInvalidTransforms() {
        for (invalidLayout in listOf(
            BoardLayout(0f, 0f, 0f), BoardLayout(0f, 0f, -1f), BoardLayout(Float.NaN, 0f, 1f),
        )) {
            assertThrows(IllegalArgumentException::class.java) { BoardTransform(invalidLayout, 3, 2) }
        }
        for (zoom in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY, Float.MAX_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) { BoardTransform(layout, 3, 2, zoom = zoom) }
        }
        assertThrows(IllegalArgumentException::class.java) { BoardTransform(layout, 0, 2) }
        assertThrows(IllegalArgumentException::class.java) { BoardTransform(layout, 3, 2, panX = Float.NaN) }
    }
}
