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
            allowMultipleCells = true,
            allowedConnections = StitchConnection.entries.toSet(),
        )

        val config = state.recognizerConfig()

        assertFalse(config.allowMultipleCells)
        assertEquals(
            setOf(StitchConnection.SLASH, StitchConnection.BACKSLASH),
            config.allowedConnections,
        )
    }

    @Test
    fun freeformRetainsConfiguredConnectionsAndMultipleCells() {
        val state = QuickSettingsState(
            acceptancePolicy = StitchAcceptancePolicy.FREEFORM,
            allowMultipleCells = true,
            allowedConnections = setOf(StitchConnection.TOP),
        )

        val config = state.recognizerConfig()

        assertTrue(config.allowMultipleCells)
        assertEquals(setOf(StitchConnection.TOP), config.allowedConnections)
    }
}
