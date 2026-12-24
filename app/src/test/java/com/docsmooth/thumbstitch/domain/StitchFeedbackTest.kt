package com.docsmooth.thumbstitch.domain

import com.docsmooth.thumbstitch.domain.StitchConnection.BACKSLASH
import com.docsmooth.thumbstitch.domain.StitchConnection.SLASH
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StitchFeedbackTest {
    private val pattern = Pattern(
        "color-row", 1, "Color row", 4, 1,
        listOf(PatternColor("1", "Red", 0), PatternColor("2", "Blue", 0)),
        listOf(PatternRow(intArrayOf(1, 1, 0, 1, 2, 1, 1, 1))),
    )
    private val freeform = StitchValidationPolicy()
    private val first = CellPosition(0, 0)
    private val last = CellPosition(0, 3)

    @Test
    fun rowCueRequiresCorrectCrossesOfOnlyTheActiveColorAndCanFireAgainAfterRemoval() {
        val empty = PatternProgress(pattern)
        val leg = empty.applyStitchStroke(stroke(first, BACKSLASH), "1", freeform)
        assertEquals(StitchFeedback.LEG, leg.feedback)
        val cross = leg.progress.applyStitchStroke(stroke(first, SLASH), "1", freeform)
        assertEquals(StitchFeedback.CROSS, cross.feedback)
        val lastLeg = cross.progress.applyStitchStroke(stroke(last, SLASH), "1", freeform)
        assertEquals(StitchFeedback.LEG, lastLeg.feedback)
        val finish = stroke(last, BACKSLASH)
        val row = lastLeg.progress.applyStitchStroke(finish, "1", freeform)
        assertEquals(StitchFeedback.COLOR_ROW, row.feedback)
        assertNull(row.progress.applyStitchStroke(finish, "1", freeform).feedback)

        val reopened = row.progress.removeConnection(last, BACKSLASH, "1")
        assertEquals(StitchFeedback.COLOR_ROW, reopened.applyStitchStroke(finish, "1", freeform).feedback)
    }

    @Test
    fun wrongColorCrossInTheSameColorRowDoesNotCount() {
        val wrongCross = PatternProgress(pattern).withStitch(last, BACKSLASH, "2").withStitch(last, SLASH, "2")
        val nearlyDone = wrongCross.withStitch(first, BACKSLASH, "1")
        val result = nearlyDone.applyStitchStroke(stroke(first, SLASH), "1", freeform)
        assertEquals(StitchFeedback.CROSS, result.feedback)
    }

    @Test
    fun wrongColorsSignalInBothPoliciesWithoutChangingAcceptance() {
        val empty = PatternProgress(pattern)
        val result = stroke(first, BACKSLASH)
        val accepted = empty.applyStitchStroke(result, "2", freeform)
        val blocked = empty.applyStitchStroke(result, "2", StitchValidationPolicy(StitchAcceptancePolicy.STRICT_ASSIST))
        assertEquals(StitchFeedback.WRONG_COLOR, accepted.feedback)
        assertEquals("2", accepted.progress.cells[first]?.colorId)
        assertEquals(StitchFeedback.WRONG_COLOR, blocked.feedback)
        assertTrue(blocked.blockedByColorPolicy)
        assertSame(empty, blocked.progress)
    }

    @Test
    fun rejectionSignalsButCancellationDoesNot() {
        val empty = PatternProgress(pattern)
        val rejected = StrokeRecognitionResult.Rejected(StrokeRejectionReason.TOO_SHORT)
        assertEquals(StitchFeedback.REJECTED, empty.applyStitchStroke(rejected, "1", freeform).feedback)
        val cancelled = empty.applyStitchStroke(StrokeRecognitionResult.Cancelled, "1", freeform)
        assertNull(cancelled.feedback)
        assertSame(empty, cancelled.progress)
    }

    @Test
    fun masterMutesBothChannelsAndRowHasPriorityOnlyWhenEnabled() {
        val row = StitchFeedback.COLOR_ROW
        val rejection = StitchFeedback.WRONG_COLOR
        assertNull(row.hapticCue(enabled = false, perStitch = true, perRow = true))
        assertNull(rejection.hapticCue(enabled = false, perStitch = true, perRow = true))
        assertEquals(row, row.hapticCue(enabled = true, perStitch = true, perRow = true))
        assertEquals(row, row.hapticCue(enabled = true, perStitch = false, perRow = true))
        assertEquals(StitchFeedback.CROSS, row.hapticCue(enabled = true, perStitch = true, perRow = false))
        assertNull(row.hapticCue(enabled = true, perStitch = false, perRow = false))
        assertNull(rejection.hapticCue(enabled = true, perStitch = false, perRow = true))
    }

    private fun stroke(position: CellPosition, connection: StitchConnection) =
        StrokeRecognitionResult.Accepted(position, connection)
}
