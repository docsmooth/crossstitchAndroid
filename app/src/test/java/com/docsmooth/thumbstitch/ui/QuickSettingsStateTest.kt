package com.docsmooth.thumbstitch.ui

import com.docsmooth.thumbstitch.domain.StitchAcceptancePolicy
import com.docsmooth.thumbstitch.domain.StitchConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickSettingsStateTest {
    @Test
    fun strictAssistRestrictsStitchesToDiagonalsAndSingleCells() {
        val state = QuickSettingsState(
            acceptancePolicy = StitchAcceptancePolicy.STRICT_ASSIST,
            allowedConnections = StitchConnection.entries.toSet(),
        )

        val config = state.recognizerConfig()

        assertFalse(config.allowLongStitches)
        assertEquals(
            setOf(StitchConnection.SLASH, StitchConnection.BACKSLASH),
            config.allowedConnections,
        )
    }

    @Test
    fun freeformRetainsConfiguredConnectionsAndAllowsLongStitches() {
        val state = QuickSettingsState(
            acceptancePolicy = StitchAcceptancePolicy.FREEFORM,
            allowedConnections = setOf(StitchConnection.TOP),
        )

        val config = state.recognizerConfig()

        assertTrue(config.allowLongStitches)
        assertEquals(setOf(StitchConnection.TOP), config.allowedConnections)
    }
}
