package com.docsmooth.thumbstitch.ui

import com.docsmooth.thumbstitch.domain.AutosaveMilestone
import com.docsmooth.thumbstitch.domain.GameplayMode
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternColor
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.PatternRow
import com.docsmooth.thumbstitch.domain.ProjectSettings
import com.docsmooth.thumbstitch.domain.StitchAcceptancePolicy
import com.docsmooth.thumbstitch.domain.StitchConnection
import com.docsmooth.thumbstitch.persistence.InvalidProgressException
import com.docsmooth.thumbstitch.persistence.ProgressCodec
import com.docsmooth.thumbstitch.persistence.SavedProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.StringReader
import java.io.StringWriter

class QuickSettingsStateTest {
    private val pattern = Pattern(
        "settings-test", 1, "Settings test", 1, 1,
        listOf(PatternColor("1", "Red", 0)),
        listOf(PatternRow(intArrayOf(1, 1))),
    )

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

    @Test
    fun persistedSettingsRestoreModeAndOptionsWithoutChangingAutosaveMilestone() {
        val settings = QuickSettingsState(
            acceptancePolicy = StitchAcceptancePolicy.STRICT_ASSIST,
            cornerTolerance = 0.3f,
            minimumTraversal = 0.8f,
            snapDistance = 0.2f,
            allowedConnections = setOf(StitchConnection.SLASH),
            protectCompletedCells = false,
            removerMinimumTraversal = 0.6f,
            removeOnePerStroke = false,
            perpAngleTolerance = 30f,
            hapticsEnabled = false,
            hapticsPerStitch = false,
            hapticsPerRow = false,
            soundEnabled = false,
            guideOpacity = 0.7f,
            gridVisible = false,
            gameplayMode = GameplayMode.SPLIT_SCREEN_EMOJI_KEY,
            splitScreenConfig = SplitScreenConfig(0.6f),
        )
        val original = SavedProgress(
            PatternProgress(pattern),
            "1",
            settings = ProjectSettings(autosaveMilestone = AutosaveMilestone.COMPLETED_CORRECT_COLOR_ROW),
        ).withSettings(settings)
        val output = StringWriter()
        ProgressCodec.write(original, output)
        val restored = ProgressCodec.read(pattern, StringReader(output.toString()))

        assertEquals(settings, QuickSettingsState().restoreFrom(restored))
        assertEquals(AutosaveMilestone.COMPLETED_CORRECT_COLOR_ROW, restored.settings?.autosaveMilestone)
        assertEquals(settings.acceptancePolicy, restored.acceptancePolicy)
        assertEquals(settings.gameplayMode.name, restored.gameplayMode)
    }

    @Test
    fun projectSaveWithoutDetailedHapticSettingsPreservesMasterAndUsesDefaults() {
        val saved = SavedProgress(PatternProgress(pattern), "1", settings = ProjectSettings(
            hapticsEnabled = false,
            hapticsPerStitch = false,
            hapticsPerRow = false,
        ))
        val output = StringWriter()
        ProgressCodec.write(saved, output)
        val oldJson = output.toString()
            .replace("\"hapticsPerStitch\":false,", "")
            .replace("\"hapticsPerRow\":false,", "")
        val restored = QuickSettingsState().restoreFrom(ProgressCodec.read(pattern, StringReader(oldJson)))
        assertFalse(restored.hapticsEnabled)
        assertTrue(restored.hapticsPerStitch)
        assertTrue(restored.hapticsPerRow)
    }

    @Test
    fun unknownLegacySettingsRemainUnknownAndUnsupportedModeIsRejected() {
        val current = QuickSettingsState(gameplayMode = GameplayMode.SPLIT_SCREEN_EMOJI_KEY)
        val legacy = SavedProgress(PatternProgress(pattern), null)
        assertEquals(current, current.restoreFrom(legacy))
        assertEquals(null, legacy.settings)
        val knownMode = legacy.copy(
            gameplayMode = GameplayMode.FREEFORM.name,
            acceptancePolicy = StitchAcceptancePolicy.STRICT_ASSIST,
        )
        assertEquals(
            current.copy(gameplayMode = GameplayMode.FREEFORM, acceptancePolicy = StitchAcceptancePolicy.STRICT_ASSIST),
            current.restoreFrom(knownMode),
        )
        assertThrows(InvalidProgressException::class.java) {
            current.restoreFrom(legacy.copy(gameplayMode = "UNRECOGNIZED"))
        }
    }
}
