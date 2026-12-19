package com.docsmooth.thumbstitch.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StitchRemoverTest {
    private val remover = StitchRemover()

    @Test
    fun removesLongStitchAsOneAndKeepsExistingCellStitch() {
        val cell = CellPosition(1, 0)
        val progress = PatternProgress(testPattern())
            .withStitch(cell, StitchConnection.BACKSLASH, "1")
            .withLongStitch(GridIntersection(0, 0), GridIntersection(0, 2), "1")
        val result = remover.recognize(BoardPoint(0.5f, -0.5f), BoardPoint(0.5f, 2f), progress)
        assertEquals(RemovalResult.RemovedLong(progress.longStitches.single()), result)
        val updated = progress.withoutRemovals(result)
        assertTrue(updated.longStitches.isEmpty())
        assertEquals(progress.cellAt(cell)?.connections, updated.cellAt(cell)?.connections)
    }

    @Test
    fun removeAllHandlesLongAndCellStitchesInSwipeOrder() {
        val cell = CellPosition(1, 0)
        val progress = PatternProgress(testPattern())
            .withStitch(cell, StitchConnection.BACKSLASH, "1")
            .withLongStitch(GridIntersection(0, 0), GridIntersection(0, 2), "1")
        val result = StitchRemover(StitchRemoverConfig(removeOnePerStroke = false))
            .recognize(BoardPoint(0.5f, -0.5f), BoardPoint(0.5f, 2f), progress)
        assertEquals(
            RemovalResult.RemovedMultiple(
                listOf(
                    RemovalResult.RemovedLong(progress.longStitches.single()),
                    RemovalResult.Removed(cell, StitchConnection.BACKSLASH, "1"),
                ),
            ),
            result,
        )
        val updated = progress.withoutRemovals(result)
        assertTrue(updated.longStitches.isEmpty())
        assertTrue(updated.cells.isEmpty())
    }

    @Test
    fun completedCellProtectionDoesNotProtectOverlappingLongStitch() {
        val cell = CellPosition(0, 0)
        val progress = PatternProgress(testPattern())
            .withStitch(cell, StitchConnection.BACKSLASH, "1")
            .withStitch(cell, StitchConnection.SLASH, "1")
            .withLongStitch(GridIntersection(0, 0), GridIntersection(2, 2), "1")
        val result = remover.recognize(BoardPoint(0.5f, 0f), BoardPoint(0.5f, 1f), progress)
        assertEquals(RemovalResult.RemovedLong(progress.longStitches.single()), result)
        assertTrue(progress.withoutRemovals(result).isCellComplete(cell))
    }

    @Test
    fun removesStitchCrossedPerpendicularlyOrVertically() {
        val position = CellPosition(0, 0)
        val progress = PatternProgress(testPattern()).withStitch(
            position, StitchConnection.BACKSLASH, "1"
        )

        val perpStroke = listOf(
            NormalizedPoint(0.5f, 0f), // vertical stroke down x=0.5
            NormalizedPoint(0.5f, 1f),
        )

        val result = remover.recognize(
            StrokeCandidate(position, perpStroke),
            progress
        )

        assertEquals(
            RemovalResult.Removed(position, StitchConnection.BACKSLASH, "1"),
            result
        )
    }

    @Test
    fun removesStitchWithFreeformBoardPointsVerticalAndHorizontal() {
        val position = CellPosition(0, 0)
        val progress = PatternProgress(testPattern()).withStitch(
            position, StitchConnection.BACKSLASH, "1"
        )

        // Vertical swipe across cell (0,0)
        val vResult = remover.recognize(
            start = BoardPoint(0.5f, 0.1f),
            end = BoardPoint(0.5f, 0.9f),
            progress = progress,
        )
        assertEquals(RemovalResult.Removed(position, StitchConnection.BACKSLASH, "1"), vResult)

        // Horizontal swipe across cell (0,0)
        val hResult = remover.recognize(
            start = BoardPoint(0.1f, 0.5f),
            end = BoardPoint(0.9f, 0.5f),
            progress = progress,
        )
        assertEquals(RemovalResult.Removed(position, StitchConnection.BACKSLASH, "1"), hResult)
    }

    @Test
    fun protectsCompletedCellByDefault() {
        val position = CellPosition(0, 0)
        val progress = PatternProgress(testPattern())
            .withStitch(position, StitchConnection.BACKSLASH, "1")
            .withStitch(position, StitchConnection.SLASH, "1")

        val result = remover.recognize(
            start = BoardPoint(0.5f, 0f),
            end = BoardPoint(0.5f, 1f),
            progress = progress,
        )

        assertEquals(
            RemovalResult.RemovedNone(RemovalRejectionReason.COMPLETED_CELL_PROTECTED),
            result,
        )
    }

    @Test
    fun doesNotProtectWrongColorCross() {
        val position = CellPosition(0, 0)
        val progress = PatternProgress(testPattern())
            .withStitch(position, StitchConnection.BACKSLASH, "0")
            .withStitch(position, StitchConnection.SLASH, "0")

        val result = remover.recognize(
            start = BoardPoint(0.5f, 0.05f),
            end = BoardPoint(0.5f, 0.95f),
            progress = progress,
        )

        assertTrue(result is RemovalResult.Removed)
    }

    @Test
    fun removesExtraConnectionFromCompletedCellByDefault() {
        val position = CellPosition(0, 0)
        val progress = PatternProgress(testPattern())
            .withStitch(position, StitchConnection.BACKSLASH, "1")
            .withStitch(position, StitchConnection.SLASH, "1")
            .withStitch(position, StitchConnection.TOP, "1")

        val result = remover.recognize(
            start = BoardPoint(0.1f, 0f),
            end = BoardPoint(0.9f, 0f),
            progress = progress,
        )

        assertEquals(RemovalResult.Removed(position, StitchConnection.TOP, "1"), result)

        val updated = progress.removeConnection(position, StitchConnection.TOP, "1")
        assertEquals(
            setOf(StitchConnection.BACKSLASH, StitchConnection.SLASH),
            updated.cellAt(position)?.connections,
        )
        assertTrue(updated.isCellComplete(position))
    }

    @Test
    fun protectsCompletedDiagonalsWhenCellHasExtraConnections() {
        val position = CellPosition(0, 0)
        val progress = PatternProgress(testPattern())
            .withStitch(position, StitchConnection.BACKSLASH, "1")
            .withStitch(position, StitchConnection.SLASH, "1")
            .withStitch(position, StitchConnection.TOP, "1")

        val result = remover.recognize(
            start = BoardPoint(0.1f, 0.25f),
            end = BoardPoint(0.9f, 0.25f),
            progress = progress,
        )

        assertEquals(
            RemovalResult.RemovedNone(RemovalRejectionReason.COMPLETED_CELL_PROTECTED),
            result,
        )
    }

    @Test
    fun allowsRemovalWhenProtectionDisabled() {
        val unprotectedRemover = StitchRemover(StitchRemoverConfig(protectCompletedCells = false))
        val position = CellPosition(0, 0)
        val progress = PatternProgress(testPattern())
            .withStitch(position, StitchConnection.BACKSLASH, "1")
            .withStitch(position, StitchConnection.SLASH, "1")

        val result = unprotectedRemover.recognize(
            start = BoardPoint(0.5f, 0f),
            end = BoardPoint(0.5f, 1f),
            progress = progress,
        )

        assertTrue(result is RemovalResult.Removed)
    }

    @Test
    fun removesAllCrossedStitchesWhenConfigured() {
        val remover = StitchRemover(
            StitchRemoverConfig(
                removeOnePerStroke = false,
                protectCompletedCells = false,
            ),
        )
        val first = CellPosition(0, 0)
        val second = CellPosition(0, 1)
        val progress = PatternProgress(testPattern())
            .withStitch(first, StitchConnection.BACKSLASH, "1")
            .withStitch(second, StitchConnection.BACKSLASH, "1")

        val result = remover.recognize(
            start = BoardPoint(0f, 0.5f),
            end = BoardPoint(2f, 0.5f),
            progress = progress,
        )

        assertEquals(
            RemovalResult.RemovedMultiple(
                listOf(
                    RemovalResult.Removed(first, StitchConnection.BACKSLASH, "1"),
                    RemovalResult.Removed(second, StitchConnection.BACKSLASH, "1"),
                ),
            ),
            result,
        )
    }

    @Test
    fun removesStitchAdjacentToCompletedCell() {
        val posCompleted = CellPosition(0, 0)
        val posAdjacent = CellPosition(0, 1)

        val progress = PatternProgress(testPattern())
            .withStitch(posCompleted, StitchConnection.BACKSLASH, "1")
            .withStitch(posCompleted, StitchConnection.SLASH, "1")
            .withStitch(posAdjacent, StitchConnection.BACKSLASH, "1")

        // Vertical swipe in the adjacent cell (0,1)
        val result = remover.recognize(
            start = BoardPoint(1.5f, 0.1f),
            end = BoardPoint(1.5f, 0.9f),
            progress = progress,
        )

        assertEquals(
            RemovalResult.Removed(posAdjacent, StitchConnection.BACKSLASH, "1"),
            result,
        )
    }

    @Test
    fun rejectsCompletedCellWhenProtectionExplicitlyEnabled() {
        val config = StitchRemoverConfig(protectCompletedCells = true)
        val protectedRemover = StitchRemover(config)
        val position = CellPosition(0, 0)

        val progress = PatternProgress(testPattern())
            .withStitch(position, StitchConnection.BACKSLASH, "1")
            .withStitch(position, StitchConnection.SLASH, "1")

        val stroke = listOf(
            NormalizedPoint(0.5f, 0f),
            NormalizedPoint(0.5f, 1f),
        )

        val result = protectedRemover.recognize(
            StrokeCandidate(position, stroke),
            progress,
        )

        assertEquals(
            RemovalResult.RemovedNone(RemovalRejectionReason.COMPLETED_CELL_PROTECTED),
            result,
        )
    }

    @Test
    fun rejectsStrokeThatMissesStitchSegment() {
        val position = CellPosition(0, 0)
        val progress = PatternProgress(testPattern()).withStitch(
            position, StitchConnection.BACKSLASH, "1"
        )

        // Stroke in top-right corner (0.5,0.0)->(1.0,0.5) missing BACKSLASH (0,0)->(1,1)
        val result = remover.recognize(
            start = BoardPoint(0.5f, 0.0f),
            end = BoardPoint(1.0f, 0.5f),
            progress = progress,
        )

        assertEquals(
            RemovalResult.RemovedNone(RemovalRejectionReason.NOT_CROSSING_DIAGONAL),
            result,
        )
    }

    @Test
    fun rejectsTooShortStroke() {
        val position = CellPosition(0, 0)
        val progress = PatternProgress(testPattern()).withStitch(
            position, StitchConnection.BACKSLASH, "1"
        )

        val shortStroke = listOf(
            NormalizedPoint(0.5f, 0.4f),
            NormalizedPoint(0.5f, 0.5f),
        )

        val result = remover.recognize(
            StrokeCandidate(position, shortStroke),
            progress,
        )

        assertEquals(
            RemovalResult.RemovedNone(RemovalRejectionReason.TOO_SHORT),
            result,
        )
    }

    @Test
    fun rejectsNoStitchAtLocation() {
        val position = CellPosition(0, 0)
        val progress = PatternProgress(testPattern())

        val stroke = listOf(
            NormalizedPoint(0.5f, 0f),
            NormalizedPoint(0.5f, 1f),
        )

        val result = remover.recognize(
            StrokeCandidate(position, stroke),
            progress,
        )

        assertEquals(
            RemovalResult.RemovedNone(RemovalRejectionReason.NO_STITCH_AT_LOCATION),
            result,
        )
    }

    @Test
    fun acceptsCancelledStroke() {
        val position = CellPosition(0, 0)
        val progress = PatternProgress(testPattern())

        val result = remover.recognize(
            StrokeCandidate(position, emptyList(), cancelled = true),
            progress,
        )

        assertEquals(RemovalResult.Cancelled, result)
    }

    private fun testPattern(): Pattern {
        return Pattern(
            id = "test",
            revision = 1,
            name = "Test",
            width = 2,
            height = 2,
            palette = listOf(
                PatternColor("0", "empty", 0xFFFFFFFF),
                PatternColor("1", "color1", 0xFF000000),
            ),
            rows = listOf(
                PatternRow(intArrayOf(1, 2)),
                PatternRow(intArrayOf(1, 2)),
            ),
        )
    }
}
