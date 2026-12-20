package com.docsmooth.thumbstitch.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.docsmooth.thumbstitch.domain.GameplayMode
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.persistence.ProgressRepository
import com.docsmooth.thumbstitch.persistence.SavedProgress

/**
 * Top-level pattern editor that selects between gameplay modes.
 * Currently supports SPLIT_SCREEN_EMOJI_KEY mode with fallback to FREEFORM.
 */
@Composable
fun GameplayPatternEditor(
    pattern: Pattern,
    modifier: Modifier = Modifier,
    repository: ProgressRepository? = null,
    initialState: SavedProgress? = null,
    onBackToMain: (SavedProgress) -> Unit = {},
    quickSettings: QuickSettingsState = QuickSettingsState(),
    onQuickSettingsChange: (QuickSettingsState) -> Unit = {},
    gameplayMode: GameplayMode = GameplayMode.SPLIT_SCREEN_EMOJI_KEY,
    splitScreenConfig: SplitScreenConfig = SplitScreenConfig(),
) {
    when (gameplayMode) {
        GameplayMode.SPLIT_SCREEN_EMOJI_KEY -> SplitScreenPatternEditor(
            pattern = pattern,
            modifier = modifier,
            repository = repository,
            initialState = initialState,
            onBackToMain = onBackToMain,
            quickSettings = quickSettings,
            onQuickSettingsChange = onQuickSettingsChange,
            splitScreenConfig = splitScreenConfig,
        )
        GameplayMode.FREEFORM -> PatternEditor(
            pattern = pattern,
            modifier = modifier,
            repository = repository,
            initialState = initialState,
            onBackToMain = onBackToMain,
            quickSettings = quickSettings,
            onQuickSettingsChange = onQuickSettingsChange,
        )
    }
}
