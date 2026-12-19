package com.docsmooth.thumbstitch.rendering

import com.docsmooth.thumbstitch.domain.BoardPoint
import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.GridIntersection
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternColor
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.PatternRow
import com.docsmooth.thumbstitch.domain.RemovalResult
import com.docsmooth.thumbstitch.domain.StitchConnection
import com.docsmooth.thumbstitch.input.StrokeSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveRemoverControllerTest {
    // 10px cells with no offset: board (x, y) == screen (10x, 10y).
    private val transform = BoardTransform(BoardLayout(0f, 0f, 10f), 3, 3)
    private val pattern = Pattern(
        id = "test",
        revision = 1,
        name = "Test",
        width = 3,
        height = 3,
        palette = listOf(
            PatternColor("0", "empty", 0xFFFFFFFF),
            PatternColor("1", "color1", 0xFF000000),
        ),
        rows = List(3) { PatternRow(intArrayOf(0, 3)) },
    )
    private val progress = PatternProgress(pattern).withStitch(
        CellPosition(1, 1), StitchConnection.BACKSLASH, "1"
    )

    private val previews = mutableListOf<StrokePreview?>()
    private val results = mutableListOf<RemovalResult>()
    private val controller = LiveRemoverController(
        transform = transform,
        progress = progress,
        onPreviewChanged = { previews += it },
        onResult = { results += it },
    )

    private fun s(x: Float, y: Float) = StrokeSample(x, y, 0L)

    @Test
    fun previewStartsAtFreeformTouchPointAndFollowsPointer() {
        // Touch down in middle of cell (1,1) at screen (15, 15) -> board (1.5, 1.5)
        controller.onStrokeStarted(s(15f, 15f))
        controller.onStrokeMoved(s(15f, 25f))

        assertEquals(StrokePreview(BoardPoint(1.5f, 1.5f), BoardPoint(1.5f, 2.5f)), previews.last())
        assertTrue(results.isEmpty())
    }

    @Test
    fun freeformSwipeRemovesStitchWithoutStartingAtIntersection() {
        // Swipe vertically down across BACKSLASH in cell (1,1) from board (1.5, 1.1) to (1.5, 1.9)
        controller.onStrokeStarted(s(15f, 11f))
        controller.onStrokeMoved(s(15f, 19f))
        controller.onStrokeFinished(s(15f, 19f))

        assertEquals(
            listOf(RemovalResult.Removed(CellPosition(1, 1), StitchConnection.BACKSLASH, "1")),
            results,
        )
        assertNull(previews.last())
    }

    @Test
    fun swipeAcrossLongStitchReportsOneRemoval() {
        val progress = PatternProgress(pattern)
            .withLongStitch(GridIntersection(0, 0), GridIntersection(0, 3), "1")
        val controller = LiveRemoverController(
            transform, progress = progress, onPreviewChanged = { previews += it }, onResult = { results += it },
        )
        controller.onStrokeStarted(s(15f, -5f))
        controller.onStrokeMoved(s(15f, 5f))
        assertTrue(results.isEmpty())
        controller.onStrokeFinished(s(15f, 5f))
        assertEquals(RemovalResult.RemovedLong(progress.longStitches.single()), results.single())
        assertNull(previews.last())
    }

    @Test
    fun cancellationClearsPreviewAndReportsCancelled() {
        controller.onStrokeStarted(s(15f, 11f))
        controller.onStrokeCancelled()

        assertNull(previews.last())
        assertEquals(RemovalResult.Cancelled, results.single())
    }
}
