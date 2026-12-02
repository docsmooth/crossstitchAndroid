package com.docsmooth.thumbstitch.rendering

import org.junit.Assert.assertEquals
import org.junit.Test

class BoardViewportTest {
    private val layout = fitBoard(100f, 100f, 4, 4, 10f)

    @Test
    fun pinchKeepsBoardPointUnderMovingCentroid() {
        val original = BoardViewport()
        val centroid = ScreenPoint(40f, 35f)
        val boardPoint = original.transform(layout, 4, 4).screenToBoard(centroid)
        val updated = original.navigate(layout, 4, 4, 100f, 100f, centroid, ScreenPoint(5f, 7f), 2f)
        val screenPoint = updated.transform(layout, 4, 4).boardToScreen(boardPoint)
        assertEquals(45f, screenPoint.x, 0.0001f)
        assertEquals(42f, screenPoint.y, 0.0001f)
    }

    @Test
    fun zoomIsClampedAndUsesActualScaleChangeForAnchor() {
        val initial = BoardViewport(zoom = 7f, panX = -200f, panY = -200f)
        val centroid = ScreenPoint(50f, 50f)
        val boardPoint = initial.transform(layout, 4, 4).screenToBoard(centroid)
        val updated = initial.navigate(layout, 4, 4, 100f, 100f, centroid, ScreenPoint(0f, 0f), 3f)
        assertEquals(8f, updated.zoom, 0f)
        val screenPoint = updated.transform(layout, 4, 4).boardToScreen(boardPoint)
        assertEquals(centroid.x, screenPoint.x, 0.0001f)
        assertEquals(centroid.y, screenPoint.y, 0.0001f)
        assertEquals(1f, updated.navigate(layout, 4, 4, 100f, 100f, centroid, ScreenPoint(0f, 0f), 0.01f).zoom, 0f)
    }

    @Test
    fun panKeepsLargeBoardEdgesReachableAndCentersSmallerAxis() {
        val rectangular = fitBoard(100f, 100f, 4, 2, 10f)
        val atStart = BoardViewport(zoom = 2f, panX = 500f, panY = 500f)
            .bounded(rectangular, 4, 2, 100f, 100f)
        val atEnd = BoardViewport(zoom = 2f, panX = -500f, panY = -500f)
            .bounded(rectangular, 4, 2, 100f, 100f)
        assertEquals(ScreenPoint(0f, 10f), atStart.transform(rectangular, 4, 2).boardToScreen(BoardPoint(0f, 0f)))
        assertEquals(ScreenPoint(100f, 90f), atEnd.transform(rectangular, 4, 2).boardToScreen(BoardPoint(4f, 2f)))

        val resized = atEnd.bounded(rectangular, 4, 2, 200f, 200f)
        assertEquals(ScreenPoint(20f, 60f), resized.transform(rectangular, 4, 2).boardToScreen(BoardPoint(0f, 0f)))
    }

    @Test
    fun twoFingerDragMovesBoardWithoutChangingScale() {
        val initial = BoardViewport(zoom = 3f, panX = -80f, panY = -80f)
        val updated = initial.navigate(
            layout, 4, 4, 100f, 100f, ScreenPoint(50f, 50f), ScreenPoint(12f, -9f), 1f,
        )
        assertEquals(3f, updated.zoom, 0f)
        assertEquals(-68f, updated.panX, 0f)
        assertEquals(-89f, updated.panY, 0f)
    }
}
