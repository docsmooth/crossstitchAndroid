package com.docsmooth.thumbstitch.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class StitchProgressTest {
    private val pattern = Pattern(
        id = "test",
        revision = 2,
        name = "Test",
        width = 2,
        height = 2,
        palette = listOf(
            PatternColor("1", "Red", 0xFFE53935L),
            PatternColor("2", "Blue", 0xFF0000FFL),
        ),
        rows = listOf(PatternRow(intArrayOf(0, 1, 1, 1)), PatternRow(intArrayOf(2, 2))),
    )

    @Test
    fun longStitchesAreUndirectedIndependentOfCellCompletionAndSurviveCellUpdates() {
        val first = GridIntersection(0, 0)
        val last = GridIntersection(2, 1)
        val initial = PatternProgress(pattern)
        val stitched = initial.withLongStitch(first, last, "1")
        assertTrue(stitched === stitched.withLongStitch(last, first, "1"))
        assertTrue(stitched === stitched.withLongStitch(first, last, null))
        assertEquals(0, stitched.completedCellCount)
        assertTrue(stitched.cells.isEmpty())
        val updated = stitched.withStitch(CellPosition(1, 0), StitchConnection.SLASH, "2")
        assertEquals(stitched.longStitches, updated.longStitches)
        assertTrue(updated.removeLongStitch(stitched.longStitches.single()).longStitches.isEmpty())
        assertInvalid { initial.withLongStitch(first, GridIntersection(3, 0), "1") }
        assertInvalid { initial.withLongStitch(first, GridIntersection(1, 1), "1") }
        assertInvalid { initial.withLongStitch(first, last, "missing") }
    }

    @Test
    fun patternLookupUsesRunIndexesAndChecksBounds() {
        assertNull(pattern.targetColorAt(CellPosition(0, 0)))
        assertEquals("1", pattern.targetColorAt(CellPosition(0, 1))?.id)
        assertEquals("2", pattern.targetColorAt(CellPosition(1, 1))?.id)
        for (position in listOf(CellPosition(-1, 0), CellPosition(0, -1), CellPosition(2, 0), CellPosition(0, 2))) {
            assertInvalid { pattern.targetColorAt(position) }
        }
    }

    @Test
    fun usedColorsComeFromRunsIncludingFabricButNotUnusedPaletteEntries() {
        val withUnusedColor = pattern.copy(
            palette = listOf(pattern.palette[1], pattern.palette[0], PatternColor("3", "Unused", 0xFFFFFFFFL)),
        )
        assertEquals(setOf(0, 1, 2), withUnusedColor.usedColorIndices())
        assertEquals(setOf(2), pattern.copy(rows = listOf(PatternRow(intArrayOf(2, 2)))).usedColorIndices())
        assertEquals(setOf(0), pattern.copy(rows = listOf(PatternRow(intArrayOf(0, 2)))).usedColorIndices())
    }

    @Test
    fun selectedColorCanBeDifferentFromTarget() {
        val red = CellPosition(0, 1)
        val empty = CellPosition(0, 0)
        val progress = PatternProgress(pattern)
        
        // Domain now accepts ANY color (policy enforcement is UI's job)
        // Stitch with wrong color "2" (target is "1")
        val wrongColor = progress.withStitch(red, StitchConnection.SLASH, "2")
        assertEquals("2", wrongColor.cellAt(red)?.colorId)
        
        // Stitch with null/fabric color
        val fabric = progress.withStitch(red, StitchConnection.SLASH, null)
        assertTrue(progress === fabric)  // null doesn't place (domain rejects it)
        
        // Invalid color still fails (not in palette)
        assertInvalid { progress.withStitch(red, StitchConnection.SLASH, "missing") }

        // Once a cell has a color, can't stitch a different color on the same cell
        val firstLeg = progress.withStitch(red, StitchConnection.SLASH, "1")
        assertEquals("1", firstLeg.cellAt(red)?.colorId)
        assertTrue(firstLeg === firstLeg.withStitch(red, StitchConnection.BACKSLASH, "2"))
        assertTrue(firstLeg.withStitch(red, StitchConnection.BACKSLASH, "1").isCellComplete(red))

        val existingOtherColor = progress.withCell(red, StitchCellProgress("2", setOf(StitchConnection.SLASH)))
        assertTrue(existingOtherColor === existingOtherColor.withStitch(red, StitchConnection.BACKSLASH, "1"))
    }

    @Test
    fun twoOppositeDiagonalsCompleteCellInEitherOrderAndAcrossSkippedCells() {
        val a = CellPosition(0, 1)
        val b = CellPosition(1, 1)
        var progress = PatternProgress(pattern)
            .withStitch(a, StitchConnection.BACKSLASH)
            .withStitch(b, StitchConnection.SLASH)
        assertFalse(progress.isCellComplete(a))
        assertFalse(progress.isCellComplete(b))
        progress = progress
            .withStitch(b, StitchConnection.BACKSLASH)
            .withStitch(a, StitchConnection.SLASH)
        assertTrue(progress.isCellComplete(a))
        assertTrue(progress.isCellComplete(b))
        assertEquals(2, progress.completedCellCount)
    }

    @Test
    fun repeatedLegDoesNotCompleteAndWrongColorOrEmptyCellsAreIgnored() {
        val position = CellPosition(0, 1)
        val once = PatternProgress(pattern).withStitch(position, StitchConnection.SLASH)
        assertFalse(once.withStitch(position, StitchConnection.SLASH).isCellComplete(position))
        assertNull(once.withStitch(CellPosition(0, 0), StitchConnection.SLASH).cellAt(CellPosition(0, 0)))
        val wrongColor = PatternProgress(pattern)
            .withCell(position, StitchCellProgress("2", setOf(StitchConnection.SLASH)))
            .withStitch(position, StitchConnection.BACKSLASH)
        assertFalse(wrongColor.isCellComplete(position))
    }

    @Test
    fun geometricCrossIsDistinctFromTargetCorrectCellCompletion() {
        val wrongColorPosition = CellPosition(0, 1)
        val correctPosition = CellPosition(1, 1)
        val wrongColorCross = PatternProgress(pattern)
            .withCell(
                wrongColorPosition,
                StitchCellProgress(
                    "2",
                    setOf(StitchConnection.BACKSLASH, StitchConnection.SLASH),
                ),
            )
            .withStitch(correctPosition, StitchConnection.BACKSLASH)
            .withStitch(correctPosition, StitchConnection.SLASH)

        assertTrue(wrongColorCross.cellAt(wrongColorPosition)?.hasCross == true)
        assertFalse(wrongColorCross.isCellComplete(wrongColorPosition))
        assertTrue(wrongColorCross.isCellComplete(correctPosition))
        assertEquals(1, wrongColorCross.completedCellCount)

        val emptyPosition = CellPosition(0, 0)
        val emptyCellCross = PatternProgress(pattern).withCell(
            emptyPosition,
            StitchCellProgress(
                "1",
                setOf(StitchConnection.BACKSLASH, StitchConnection.SLASH),
            ),
        )
        assertTrue(emptyCellCross.cellAt(emptyPosition)?.hasCross == true)
        assertFalse(emptyCellCross.isCellComplete(emptyPosition))
        assertEquals(0, emptyCellCross.completedCellCount)
    }

    @Test
    fun allConnectionCombinationsAreRepresentable() {
        val connections = StitchConnection.entries
        assertEquals(6, connections.size)
        val progress = PatternProgress(pattern)
        val position = CellPosition(0, 1)
        for (mask in 0 until (1 shl connections.size)) {
            val selected = connections.filterIndexed { index, _ -> mask and (1 shl index) != 0 }.toSet()
            val cell = if (selected.isEmpty()) null else StitchCellProgress("1", selected)
            assertEquals(selected, progress.withCell(position, cell).cellAt(position)?.connections ?: emptySet<StitchConnection>())
        }
        assertNull(progress.cellAt(position))
    }

    @Test
    fun listedShapesHaveDistinctConnections() {
        val shapes = listOf(
            emptySet(),
            setOf(StitchConnection.BACKSLASH),
            setOf(StitchConnection.SLASH),
            setOf(StitchConnection.BACKSLASH, StitchConnection.SLASH),
            setOf(StitchConnection.BOTTOM),
            setOf(StitchConnection.TOP),
            setOf(StitchConnection.TOP, StitchConnection.BOTTOM),
            setOf(StitchConnection.LEFT),
            setOf(StitchConnection.RIGHT),
            setOf(StitchConnection.LEFT, StitchConnection.RIGHT),
        )
        assertEquals(10, shapes.toSet().size)
        val position = CellPosition(0, 0)
        for (shape in shapes) {
            val cell = if (shape.isEmpty()) null else StitchCellProgress("1", shape)
            assertEquals(shape, PatternProgress(pattern).withCell(position, cell).cellAt(position)?.connections ?: emptySet<StitchConnection>())
        }
    }

    @Test
    fun connectionsMapToFourCorners() {
        val position = CellPosition(0, 0)
        val expected = mapOf(
            StitchConnection.BACKSLASH to (GridIntersection(0, 0) to GridIntersection(1, 1)),
            StitchConnection.SLASH to (GridIntersection(1, 0) to GridIntersection(0, 1)),
            StitchConnection.TOP to (GridIntersection(0, 0) to GridIntersection(0, 1)),
            StitchConnection.BOTTOM to (GridIntersection(1, 0) to GridIntersection(1, 1)),
            StitchConnection.LEFT to (GridIntersection(0, 0) to GridIntersection(1, 0)),
            StitchConnection.RIGHT to (GridIntersection(0, 1) to GridIntersection(1, 1)),
        )
        for ((connection, endpoints) in expected) {
            assertEquals(endpoints.first, position.intersection(connection.start))
            assertEquals(endpoints.second, position.intersection(connection.end))
        }
    }

    @Test
    fun neighboringCellsShareHolesButNotThread() {
        val left = CellPosition(0, 0)
        val right = CellPosition(0, 1)
        val below = CellPosition(1, 0)
        assertEquals(left.intersection(CellCorner.TOP_RIGHT), right.intersection(CellCorner.TOP_LEFT))
        assertEquals(left.intersection(CellCorner.BOTTOM_RIGHT), right.intersection(CellCorner.BOTTOM_LEFT))
        assertEquals(left.intersection(CellCorner.BOTTOM_LEFT), below.intersection(CellCorner.TOP_LEFT))
        assertEquals(left.intersection(CellCorner.BOTTOM_RIGHT), below.intersection(CellCorner.TOP_RIGHT))

        val progress = PatternProgress(pattern).withCell(left, StitchCellProgress("1", setOf(StitchConnection.RIGHT)))
        assertEquals(setOf(StitchConnection.RIGHT), progress.cellAt(left)?.connections)
        assertNull(progress.cellAt(right))
        val both = progress.withCell(right, StitchCellProgress("2", setOf(StitchConnection.LEFT)))
        assertEquals("1", both.cellAt(left)?.colorId)
        assertEquals("2", both.cellAt(right)?.colorId)
    }

    @Test
    fun validatesProgressWithoutEnforcingGameplayPolicy() {
        val position = CellPosition(0, 0)
        assertInvalid { StitchCellProgress("", setOf(StitchConnection.SLASH)) }
        assertInvalid { StitchCellProgress("1", emptySet()) }
        assertInvalid { PatternProgress(pattern, patternId = "other") }
        assertInvalid { PatternProgress(pattern, patternRevision = 1) }
        assertInvalid { PatternProgress(pattern, cells = mapOf(CellPosition(2, 0) to StitchCellProgress("1", setOf(StitchConnection.SLASH)))) }
        assertInvalid { PatternProgress(pattern).withCell(position, StitchCellProgress("missing", setOf(StitchConnection.SLASH))) }
        assertInvalid { PatternProgress(pattern).cellAt(CellPosition(-1, 0)) }
        assertInvalid { PatternProgress(pattern).withCell(CellPosition(0, 2), null) }

        // A palette color on an empty target is representable; legality is a later policy.
        val cell = StitchCellProgress("2", setOf(StitchConnection.TOP, StitchConnection.SLASH))
        assertEquals(cell, PatternProgress(pattern).withCell(position, cell).cellAt(position))
    }

    @Test
    fun progressCopiesInputsAndSupportsRemovingCells() {
        val connections = mutableSetOf(StitchConnection.SLASH)
        val cell = StitchCellProgress("1", connections)
        val position = CellPosition(1, 1)
        val cells = mutableMapOf(position to cell)
        val progress = PatternProgress(pattern, cells = cells)
        connections.add(StitchConnection.TOP)
        cells.clear()
        assertEquals(setOf(StitchConnection.SLASH), progress.cellAt(position)?.connections)
        assertTrue(progress.cells.containsKey(position))
        assertFalse(progress.withCell(position, null).cells.containsKey(position))
        assertTrue(progress.cells.containsKey(position))
    }

    @Test
    fun removeConnectionDeletesCellWhenLastConnectionRemoved() {
        val position = CellPosition(0, 1)
        val progress = PatternProgress(pattern).withStitch(position, StitchConnection.SLASH, "1")
        
        assertTrue(progress.cells.containsKey(position))
        val removed = progress.removeConnection(position, StitchConnection.SLASH, "1")
        assertFalse(removed.cells.containsKey(position))
        assertTrue(progress.cells.containsKey(position))
    }

    @Test
    fun removeConnectionKeepsCellWhenConnectionRemainsAfterRemoval() {
        val position = CellPosition(0, 1)
        val progress = PatternProgress(pattern)
            .withStitch(position, StitchConnection.SLASH, "1")
            .withStitch(position, StitchConnection.BACKSLASH, "1")
        
        val removed = progress.removeConnection(position, StitchConnection.SLASH, "1")
        assertTrue(removed.cells.containsKey(position))
        assertEquals(setOf(StitchConnection.BACKSLASH), removed.cellAt(position)?.connections)
        assertFalse(removed.isCellComplete(position))
    }

    @Test
    fun removeConnectionIgnoresWrongColorMatch() {
        val position = CellPosition(0, 1)
        val progress = PatternProgress(pattern).withStitch(position, StitchConnection.SLASH, "1")
        
        val attempted = progress.removeConnection(position, StitchConnection.SLASH, "2")
        assertEquals(progress, attempted)
        assertTrue(attempted.cells.containsKey(position))
    }

    @Test
    fun removeConnectionFromEmptyCellHasNoEffect() {
        val position = CellPosition(0, 1)
        val progress = PatternProgress(pattern)
        
        val attempted = progress.removeConnection(position, StitchConnection.SLASH, "1")
        assertEquals(progress, attempted)
    }

    @Test
    fun largePatternKeepsProgressSparseAndUsesLastIntersection() {
        val width = 4096
        val height = 4096
        val large = Pattern("large", 1, "Large", width, height, pattern.palette, List(height) { PatternRow(intArrayOf(0, width)) })
        val last = CellPosition(height - 1, width - 1)
        val progress = PatternProgress(large).withCell(last, StitchCellProgress("1", setOf(StitchConnection.BACKSLASH)))
        assertEquals(1, progress.cells.size)
        assertNull(progress.cellAt(CellPosition(0, 0)))
        assertEquals(GridIntersection(height, width), last.intersection(CellCorner.BOTTOM_RIGHT))
    }

    @Test
    fun adjacentEdgeMapsSharedBordersAndReturnsNullForDiagonalsAndOuterBorders() {
        val progress = PatternProgress(pattern)
        assertEquals(
            CellPosition(0, 0) to StitchConnection.BOTTOM,
            progress.adjacentEdge(CellPosition(1, 0), StitchConnection.TOP),
        )
        assertEquals(
            CellPosition(1, 0) to StitchConnection.TOP,
            progress.adjacentEdge(CellPosition(0, 0), StitchConnection.BOTTOM),
        )
        assertEquals(
            CellPosition(0, 0) to StitchConnection.RIGHT,
            progress.adjacentEdge(CellPosition(0, 1), StitchConnection.LEFT),
        )
        assertEquals(
            CellPosition(0, 1) to StitchConnection.LEFT,
            progress.adjacentEdge(CellPosition(0, 0), StitchConnection.RIGHT),
        )
        assertNull(progress.adjacentEdge(CellPosition(0, 0), StitchConnection.TOP))
        assertNull(progress.adjacentEdge(CellPosition(1, 0), StitchConnection.BOTTOM))
        assertNull(progress.adjacentEdge(CellPosition(0, 0), StitchConnection.LEFT))
        assertNull(progress.adjacentEdge(CellPosition(0, 1), StitchConnection.RIGHT))
        assertNull(progress.adjacentEdge(CellPosition(0, 0), StitchConnection.SLASH))
        assertNull(progress.adjacentEdge(CellPosition(0, 0), StitchConnection.BACKSLASH))
    }

    @Test
    fun withStitchOrEmptyAdjacentFallsBackOnlyToEmptyAdjacentCellOnColorConflict() {
        val top = CellPosition(0, 0)
        val bottom = CellPosition(1, 0)
        val initial = PatternProgress(pattern).withStitch(top, StitchConnection.BACKSLASH, "1")

        // Primary cell has color "1" and adjacent cell is empty -> commits "2" to bottom's TOP edge.
        val fallenBack = initial.withStitchOrEmptyAdjacent(top, StitchConnection.BOTTOM, "2")
        assertEquals(setOf(StitchConnection.BACKSLASH), fallenBack.cellAt(top)?.connections)
        assertEquals("1", fallenBack.cellAt(top)?.colorId)
        assertEquals(setOf(StitchConnection.TOP), fallenBack.cellAt(bottom)?.connections)
        assertEquals("2", fallenBack.cellAt(bottom)?.colorId)

        // When adjacent cell is NOT empty, no fallback occurs.
        val bothOccupied = fallenBack.withStitchOrEmptyAdjacent(top, StitchConnection.BOTTOM, "2")
        assertTrue(bothOccupied === fallenBack)

        // When primary cell already has the same color and connection, it does not duplicate into empty neighbor.
        val sameColor = PatternProgress(pattern).withStitch(top, StitchConnection.BOTTOM, "1")
        assertTrue(sameColor === sameColor.withStitchOrEmptyAdjacent(top, StitchConnection.BOTTOM, "1"))

        // When adjacent policy denies the fallback cell, no fallback occurs.
        val policyDenied = initial.withStitchOrEmptyAdjacent(top, StitchConnection.BOTTOM, "2") { false }
        assertTrue(policyDenied === initial)
    }

    private fun assertInvalid(block: () -> Unit) {
        try {
            block()
            fail("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
        }
    }
}
