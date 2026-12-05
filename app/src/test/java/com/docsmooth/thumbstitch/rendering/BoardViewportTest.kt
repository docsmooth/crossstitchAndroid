package com.docsmooth.thumbstitch.rendering

import com.docsmooth.thumbstitch.domain.BoardPoint
import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.StitchConnection
import com.docsmooth.thumbstitch.domain.StrokeRecognitionResult
import com.docsmooth.thumbstitch.input.StrokeSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BoardViewportTest {
    private val layout = fitBoard(100f, 100f, 4, 4, 10f)

    @Test
    fun pinchKeepsBoardPointUnderMovingCentroid() {
        val original = BoardViewport()
        val centroid = ScreenPoint(40f, 35f)
        val boardPoint = original.transform(layout, 4, 4).screenToBoard(centroid)
        val updated = original.navigate(layout, 4, 4, 100f, 100f, 10f, centroid, ScreenPoint(5f, 7f), 2f)
        val screenPoint = updated.transform(layout, 4, 4).boardToScreen(boardPoint)
        assertEquals(45f, screenPoint.x, 0.0001f)
        assertEquals(42f, screenPoint.y, 0.0001f)
    }

    @Test
    fun zoomIsClampedAndUsesActualScaleChangeForAnchor() {
        val initial = BoardViewport(zoom = 7f, panX = -200f, panY = -200f)
        val centroid = ScreenPoint(50f, 50f)
        val boardPoint = initial.transform(layout, 4, 4).screenToBoard(centroid)
        val updated = initial.navigate(layout, 4, 4, 100f, 100f, 10f, centroid, ScreenPoint(0f, 0f), 3f)
        assertEquals(8f, updated.zoom, 0f)
        val screenPoint = updated.transform(layout, 4, 4).boardToScreen(boardPoint)
        assertEquals(centroid.x, screenPoint.x, 0.0001f)
        assertEquals(centroid.y, screenPoint.y, 0.0001f)
        assertEquals(1f, updated.navigate(layout, 4, 4, 100f, 100f, 10f, centroid, ScreenPoint(0f, 0f), 0.01f).zoom, 0f)
    }

    @Test
    fun panKeepsLargeBoardEdgesReachableAndCentersSmallerAxis() {
        val rectangular = fitBoard(100f, 100f, 4, 2, 10f)
        val atStart = BoardViewport(zoom = 2f, panX = 500f, panY = 500f)
            .bounded(rectangular, 4, 2, 100f, 100f, 10f)
        val atEnd = BoardViewport(zoom = 2f, panX = -500f, panY = -500f)
            .bounded(rectangular, 4, 2, 100f, 100f, 10f)
        assertEquals(ScreenPoint(10f, 10f), atStart.transform(rectangular, 4, 2).boardToScreen(BoardPoint(0f, 0f)))
        assertEquals(ScreenPoint(90f, 90f), atEnd.transform(rectangular, 4, 2).boardToScreen(BoardPoint(4f, 2f)))

        val resized = atEnd.bounded(rectangular, 4, 2, 200f, 200f, 10f)
        assertEquals(ScreenPoint(20f, 60f), resized.transform(rectangular, 4, 2).boardToScreen(BoardPoint(0f, 0f)))
    }

    @Test
    fun zoomedCornerCellsCanBeStitchedInsideTheBorder() {
        val layout = fitBoard(300f, 240f, 4, 4, 48f)
        for (row in listOf(0, 3)) {
            for (column in listOf(0, 3)) {
                val viewport = BoardViewport(
                    zoom = 4f,
                    panX = if (column == 0) 1000f else -1000f,
                    panY = if (row == 0) 1000f else -1000f,
                ).bounded(layout, 4, 4, 300f, 240f, 48f)
                val transform = viewport.transform(layout, 4, 4)
                val edge = transform.boardToScreen(
                    BoardPoint(if (column == 0) 0f else 4f, if (row == 0) 0f else 4f),
                )
                assertEquals(if (column == 0) 48f else 252f, edge.x, 0.0001f)
                assertEquals(if (row == 0) 48f else 192f, edge.y, 0.0001f)

                val results = mutableListOf<StrokeRecognitionResult>()
                val controller = LiveStrokeController(transform, onPreviewChanged = {}, onResult = { results += it })
                fun sample(x: Float, y: Float): StrokeSample {
                    val screen = transform.boardToScreen(BoardPoint(x, y))
                    return StrokeSample(screen.x, screen.y, 0L)
                }
                controller.onStrokeStarted(sample(column.toFloat(), row.toFloat()))
                controller.onStrokeFinished(sample(column + 1f, row + 1f))
                assertEquals(
                    listOf(StrokeRecognitionResult.Accepted(CellPosition(row, column), StitchConnection.BACKSLASH)),
                    results,
                )
                assertNull(transform.boardToCell(BoardPoint(if (column == 0) -0.5f else 4.5f, row + 0.5f)))
                assertNull(transform.boardToCell(BoardPoint(column + 0.5f, if (row == 0) -0.5f else 4.5f)))
            }
        }
    }

    @Test
    fun boardWiderThanBorderedAreaCanPanEvenWhenItFitsViewport() {
        val layout = BoardLayout(10f, 10f, 20f)
        val start = BoardViewport(panX = 100f).bounded(layout, 4, 4, 100f, 100f, 20f)
        val end = BoardViewport(panX = -100f).bounded(layout, 4, 4, 100f, 100f, 20f)
        assertEquals(20f, start.transform(layout, 4, 4).boardToScreen(BoardPoint(0f, 0f)).x, 0f)
        assertEquals(80f, end.transform(layout, 4, 4).boardToScreen(BoardPoint(4f, 4f)).x, 0f)
    }

    @Test
    fun twoFingerDragMovesBoardWithoutChangingScale() {
        val initial = BoardViewport(zoom = 3f, panX = -80f, panY = -80f)
        val updated = initial.navigate(
            layout, 4, 4, 100f, 100f, 10f, ScreenPoint(50f, 50f), ScreenPoint(12f, -9f), 1f,
        )
        assertEquals(3f, updated.zoom, 0f)
        assertEquals(-68f, updated.panX, 0f)
        assertEquals(-89f, updated.panY, 0f)
    }
}
