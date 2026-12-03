package com.docsmooth.thumbstitch.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI

class StitchRemoverTest {
    private val remover = StitchRemover()

    @Test
    fun removesStitchCrossedPerpendicularly() {
        val position = CellPosition(0, 0)
        val progress = PatternProgress(testPattern()).withStitch(
            position, StitchConnection.BACKSLASH, "1"
        )
        
        val perpStroke = listOf(
            NormalizedPoint(0.5f, 0f),  // horizontal stroke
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
    fun removesOnlyFirstMatchingConnection() {
        val remover = StitchRemover(StitchRemoverConfig(protectCompletedCells = false))
        val position = CellPosition(0, 0)
        val progress = PatternProgress(testPattern()).withStitch(
            position, StitchConnection.BACKSLASH, "1"
        ).withStitch(position, StitchConnection.SLASH, "1")
        
        val stroke = listOf(
            NormalizedPoint(0.5f, 0f),
            NormalizedPoint(0.5f, 1f),
        )
        
        val result = remover.recognize(
            StrokeCandidate(position, stroke),
            progress
        )
        
        assert(result is RemovalResult.Removed)
    }

    @Test
    fun rejectsCompletedCell() {
        val config = StitchRemoverConfig(protectCompletedCells = true)
        val remover = StitchRemover(config)
        val position = CellPosition(0, 0)
        
        val progress = PatternProgress(testPattern())
            .withStitch(position, StitchConnection.BACKSLASH, "1")
            .withStitch(position, StitchConnection.SLASH, "1")
        
        val stroke = listOf(
            NormalizedPoint(0.5f, 0f),
            NormalizedPoint(0.5f, 1f),
        )
        
        val result = remover.recognize(
            StrokeCandidate(position, stroke),
            progress
        )
        
        assertEquals(
            RemovalResult.RemovedNone(RemovalRejectionReason.COMPLETED_CELL_PROTECTED),
            result
        )
    }

    @Test
    fun allowsRemovalWhenProtectionDisabled() {
        val config = StitchRemoverConfig(protectCompletedCells = false)
        val remover = StitchRemover(config)
        val position = CellPosition(0, 0)
        
        val progress = PatternProgress(testPattern())
            .withStitch(position, StitchConnection.BACKSLASH, "1")
            .withStitch(position, StitchConnection.SLASH, "1")
        
        val stroke = listOf(
            NormalizedPoint(0.5f, 0f),
            NormalizedPoint(0.5f, 1f),
        )
        
        val result = remover.recognize(
            StrokeCandidate(position, stroke),
            progress
        )
        
        assert(result is RemovalResult.Removed)
    }

    @Test
    fun rejectsNonPerpendicularStroke() {
        val position = CellPosition(0, 0)
        val progress = PatternProgress(testPattern()).withStitch(
            position, StitchConnection.BACKSLASH, "1"
        )
        
        val diagonalStroke = listOf(
            NormalizedPoint(0f, 0f),
            NormalizedPoint(1f, 1f),
        )
        
        val result = remover.recognize(
            StrokeCandidate(position, diagonalStroke),
            progress
        )
        
        assertEquals(
            RemovalResult.RemovedNone(RemovalRejectionReason.NOT_CROSSING_DIAGONAL),
            result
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
            NormalizedPoint(0.5f, 0.6f),
        )
        
        val result = remover.recognize(
            StrokeCandidate(position, shortStroke),
            progress
        )
        
        assertEquals(
            RemovalResult.RemovedNone(RemovalRejectionReason.TOO_SHORT),
            result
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
            progress
        )
        
        assertEquals(
            RemovalResult.RemovedNone(RemovalRejectionReason.NO_STITCH_AT_LOCATION),
            result
        )
    }

    @Test
    fun acceptsCancelledStroke() {
        val position = CellPosition(0, 0)
        val progress = PatternProgress(testPattern())
        
        val result = remover.recognize(
            StrokeCandidate(position, emptyList(), cancelled = true),
            progress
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
                PatternRow(intArrayOf(0, 2)),
                PatternRow(intArrayOf(0, 2)),
            ),
        )
    }
}
