package com.docsmooth.thumbstitch.rendering

import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.GridIntersection
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternColor
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.PatternRow
import com.docsmooth.thumbstitch.domain.StitchCellProgress
import com.docsmooth.thumbstitch.domain.StitchConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PatternGeometryTest {
    private val pattern = Pattern(
        id = "test",
        revision = 1,
        name = "Test",
        width = 3,
        height = 2,
        palette = listOf(
            PatternColor("1", "Red", 0xFFE53935L),
            PatternColor("2", "Blue", 0xFF0000FFL),
        ),
        rows = listOf(PatternRow(intArrayOf(0, 1, 1, 2)), PatternRow(intArrayOf(2, 3))),
    )

    @Test
    fun fitBoardCentersRectangularPatternWithSquareCells() {
        assertEquals(BoardLayout(10f, 20f, 20f), fitBoard(80f, 80f, 3, 2, 10f))
        assertEquals(BoardLayout(20f, 10f, 20f), fitBoard(100f, 60f, 3, 2, 10f))
        assertEquals(BoardLayout(2f, 2f, 0f), fitBoard(4f, 4f, 3, 2, 10f))
    }

    @Test
    fun runsExposeStartLengthAndPaletteIndexIncludingEmptyAndAdjacentRuns() {
        val runs = mutableListOf<Triple<Int, Int, Int>>()
        PatternRow(intArrayOf(0, 1, 2, 2, 2, 1, 1, 3))
            .forEachRun { start, length, color -> runs.add(Triple(start, length, color)) }
        assertEquals(
            listOf(Triple(0, 1, 0), Triple(1, 2, 2), Triple(3, 1, 2), Triple(4, 3, 1)),
            runs,
        )
    }

    @Test
    fun allConnectionsRenderBetweenTheCellsSurroundingHoles() {
        val position = CellPosition(1, 2)
        val progress = PatternProgress(pattern).withCell(
            position,
            StitchCellProgress("2", StitchConnection.entries.toSet()),
        )
        val threads = threads(progress)
        assertEquals(
            listOf(
                Triple(GridIntersection(1, 2), GridIntersection(2, 3), "2"),
                Triple(GridIntersection(2, 2), GridIntersection(1, 3), "2"),
                Triple(GridIntersection(1, 2), GridIntersection(1, 3), "2"),
                Triple(GridIntersection(2, 2), GridIntersection(2, 3), "2"),
                Triple(GridIntersection(1, 2), GridIntersection(2, 2), "2"),
                Triple(GridIntersection(1, 3), GridIntersection(2, 3), "2"),
            ),
            threads,
        )
        assertEquals(1, progress.cells.size)
        assertEquals(StitchConnection.entries.toSet(), progress.cells.getValue(position).connections)
    }

    @Test
    fun sharedEdgesRemainIndependentAndUseStableCellOrder() {
        val left = CellPosition(0, 0)
        val right = CellPosition(0, 1)
        val progress = PatternProgress(
            pattern,
            cells = linkedMapOf(
                right to StitchCellProgress("2", setOf(StitchConnection.LEFT)),
                left to StitchCellProgress("1", setOf(StitchConnection.RIGHT)),
            ),
        )
        val edge = GridIntersection(0, 1) to GridIntersection(1, 1)
        assertEquals(listOf(Triple(edge.first, edge.second, "1"), Triple(edge.first, edge.second, "2")), threads(progress))
        assertEquals(setOf(StitchConnection.RIGHT), progress.cells.getValue(left).connections)
        assertEquals(setOf(StitchConnection.LEFT), progress.cells.getValue(right).connections)
    }

    @Test
    fun absentProgressProducesNoThreadEvenOnColoredTargets() {
        assertTrue(threads(PatternProgress(pattern)).isEmpty())
    }

    @Test
    fun longStitchRendersAsOneStraightThread() {
        val start = GridIntersection(0, 0)
        val end = GridIntersection(1, 3)
        val progress = PatternProgress(pattern).withLongStitch(start, end, "2")
        assertEquals(listOf(Triple(start, end, "2")), threads(progress))
    }

    private fun threads(progress: PatternProgress): List<Triple<GridIntersection, GridIntersection, String>> {
        val result = mutableListOf<Triple<GridIntersection, GridIntersection, String>>()
        progress.forEachThread { start, end, color -> result.add(Triple(start, end, color)) }
        return result
    }
}
