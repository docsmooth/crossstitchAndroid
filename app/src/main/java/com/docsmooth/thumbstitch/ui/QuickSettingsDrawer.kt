package com.docsmooth.thumbstitch.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.docsmooth.thumbstitch.R
import com.docsmooth.thumbstitch.domain.StitchAcceptancePolicy
import com.docsmooth.thumbstitch.domain.StitchConnection
import com.docsmooth.thumbstitch.domain.GameplayMode
import com.docsmooth.thumbstitch.domain.ProjectSettings
import com.docsmooth.thumbstitch.domain.StitchRecognizerConfig
import com.docsmooth.thumbstitch.domain.StitchRemoverConfig
import com.docsmooth.thumbstitch.persistence.InvalidProgressException
import com.docsmooth.thumbstitch.persistence.SavedProgress

data class QuickSettingsState(
    val acceptancePolicy: StitchAcceptancePolicy = StitchAcceptancePolicy.FREEFORM,
    val cornerTolerance: Float = 0.50f,
    val minimumTraversal: Float = 0.50f,
    val snapDistance: Float = 0.50f,
    val allowedConnections: Set<StitchConnection> = StitchConnection.entries.toSet(),
    val protectCompletedCells: Boolean = true,
    val removerMinimumTraversal: Float = 0.50f,
    val removeOnePerStroke: Boolean = true,
    val perpAngleTolerance: Float = 45f,
    val hapticsEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val guideOpacity: Float = 0.22f,
    val gridVisible: Boolean = true,
    val gameplayMode: GameplayMode = GameplayMode.FREEFORM,
    val splitScreenConfig: SplitScreenConfig = SplitScreenConfig(),
    val hapticsPerStitch: Boolean = ProjectSettings.DEFAULT_HAPTICS_PER_STITCH,
    val hapticsPerRow: Boolean = ProjectSettings.DEFAULT_HAPTICS_PER_ROW,
) {
    fun recognizerConfig(): StitchRecognizerConfig {
        val strictAssist = acceptancePolicy == StitchAcceptancePolicy.STRICT_ASSIST
        return StitchRecognizerConfig(
        cornerTolerance = cornerTolerance,
        minimumTraversal = minimumTraversal,
        snapDistance = snapDistance,
            allowLongStitches = !strictAssist,
            allowedConnections = if (strictAssist) {
                setOf(StitchConnection.SLASH, StitchConnection.BACKSLASH)
            } else {
                allowedConnections
            },
        )
    }

    fun removerConfig() = StitchRemoverConfig(
        perpAngleTolerance = perpAngleTolerance,
        minimumTraversal = removerMinimumTraversal,
        removeOnePerStroke = removeOnePerStroke,
        protectCompletedCells = protectCompletedCells,
    )
}

internal fun QuickSettingsState.toProjectSettings(previous: ProjectSettings? = null): ProjectSettings =
    ProjectSettings(
        acceptancePolicy = acceptancePolicy,
        gameplayMode = gameplayMode,
        autosaveMilestone = previous?.autosaveMilestone ?: ProjectSettings().autosaveMilestone,
        cornerTolerance = cornerTolerance,
        minimumTraversal = minimumTraversal,
        snapDistance = snapDistance,
        allowedConnections = allowedConnections,
        protectCompletedCells = protectCompletedCells,
        removerMinimumTraversal = removerMinimumTraversal,
        removeOnePerStroke = removeOnePerStroke,
        perpAngleTolerance = perpAngleTolerance,
        hapticsEnabled = hapticsEnabled,
        hapticsPerStitch = hapticsPerStitch,
        hapticsPerRow = hapticsPerRow,
        soundEnabled = soundEnabled,
        guideOpacity = guideOpacity,
        gridVisible = gridVisible,
        splitScreenPatternHeight = splitScreenConfig.patternViewHeight,
    )

internal fun QuickSettingsState.restoreFrom(state: SavedProgress): QuickSettingsState {
    val settings = state.settings
    if (settings != null) {
        return copy(
            acceptancePolicy = settings.acceptancePolicy,
            gameplayMode = settings.gameplayMode,
            cornerTolerance = settings.cornerTolerance,
            minimumTraversal = settings.minimumTraversal,
            snapDistance = settings.snapDistance,
            allowedConnections = settings.allowedConnections,
            protectCompletedCells = settings.protectCompletedCells,
            removerMinimumTraversal = settings.removerMinimumTraversal,
            removeOnePerStroke = settings.removeOnePerStroke,
            perpAngleTolerance = settings.perpAngleTolerance,
            hapticsEnabled = settings.hapticsEnabled,
            hapticsPerStitch = settings.hapticsPerStitch,
            hapticsPerRow = settings.hapticsPerRow,
            soundEnabled = settings.soundEnabled,
            guideOpacity = settings.guideOpacity,
            gridVisible = settings.gridVisible,
            splitScreenConfig = SplitScreenConfig(settings.splitScreenPatternHeight),
        )
    }
    val mode = state.gameplayMode?.let { name ->
        GameplayMode.entries.firstOrNull { it.name == name }
            ?: throw InvalidProgressException("Unknown gameplay mode: $name")
    }
    return copy(
        gameplayMode = mode ?: gameplayMode,
        acceptancePolicy = state.acceptancePolicy ?: acceptancePolicy,
    )
}

internal fun SavedProgress.withSettings(settings: QuickSettingsState): SavedProgress =
    copy(
        settings = settings.toProjectSettings(this.settings),
        acceptancePolicy = settings.acceptancePolicy,
        gameplayMode = settings.gameplayMode.name,
    )

private enum class SettingsPage { MAIN, ADVANCED, HAPTICS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickSettingsDrawer(
    state: QuickSettingsState,
    onStateChange: (QuickSettingsState) -> Unit,
    onAllSettings: () -> Unit = {},
    onBackToMain: () -> Unit = {},
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onSaveCheckpoint: (() -> Unit)? = null,
    gameplayModeLocked: Boolean = false,
) {
    var page by remember { mutableStateOf(SettingsPage.MAIN) }
    val mainScroll = rememberScrollState()
    val advancedScroll = rememberScrollState()
    val hapticsScroll = rememberScrollState()

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 320.dp)
                .verticalScroll(when (page) {
                    SettingsPage.MAIN -> mainScroll
                    SettingsPage.ADVANCED -> advancedScroll
                    SettingsPage.HAPTICS -> hapticsScroll
                })
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            when (page) {
                SettingsPage.ADVANCED -> AdvancedSettingsContent(
                    state = state,
                    onStateChange = onStateChange,
                    onBack = { page = SettingsPage.MAIN },
                )
                SettingsPage.HAPTICS -> HapticsSettingsContent(
                    state = state,
                    onStateChange = onStateChange,
                    onBack = { page = SettingsPage.MAIN },
                )
                SettingsPage.MAIN -> MainSettingsContent(
                    state = state,
                    onStateChange = onStateChange,
                    onAdvancedSettings = { page = SettingsPage.ADVANCED },
                    onHapticsSettings = { page = SettingsPage.HAPTICS },
                    onAllSettings = onAllSettings,
                    onBackToMain = onBackToMain,
                    onSaveCheckpoint = onSaveCheckpoint,
                    gameplayModeLocked = gameplayModeLocked,
                )
            }
        }
    }
}

@Composable
private fun MainSettingsContent(
    state: QuickSettingsState,
    onStateChange: (QuickSettingsState) -> Unit,
    onAdvancedSettings: () -> Unit,
    onHapticsSettings: () -> Unit,
    onAllSettings: () -> Unit,
    onBackToMain: () -> Unit,
    onSaveCheckpoint: (() -> Unit)?,
    gameplayModeLocked: Boolean,
) {
    Text(
        stringResource(R.string.quick_settings_title),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        style = MaterialTheme.typography.titleLarge.copy(
            fontSize = 42.sp,
            lineHeight = 50.sp,
            fontWeight = FontWeight.Bold,
            color = thumbStitchPurple,
        ),
        textAlign = TextAlign.Center,
    )
    
    QuickSettingsSectionHeading(
        text = stringResource(R.string.gameplay_mode_title),
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
    )
    if (gameplayModeLocked) {
        val mode = when (state.gameplayMode) {
            GameplayMode.SPLIT_SCREEN_EMOJI_KEY -> R.string.gameplay_mode_option
            GameplayMode.FREEFORM -> R.string.freeform_policy
        }
        QuickSettingsBodyText(stringResource(R.string.gameplay_mode_locked, stringResource(mode)))
    } else {
        GameplayModeOption(
            label = stringResource(R.string.gameplay_mode_option),
            selected = state.gameplayMode == GameplayMode.SPLIT_SCREEN_EMOJI_KEY,
            onClick = { onStateChange(state.copy(gameplayMode = GameplayMode.SPLIT_SCREEN_EMOJI_KEY)) },
        )
        GameplayModeOption(
            label = stringResource(R.string.freeform_policy),
            selected = state.gameplayMode == GameplayMode.FREEFORM,
            onClick = { onStateChange(state.copy(gameplayMode = GameplayMode.FREEFORM)) },
        )
    }
    
    if (state.gameplayMode == GameplayMode.SPLIT_SCREEN_EMOJI_KEY) {
        SettingSlider(
            label = "Pattern Preview Height",
            value = state.splitScreenConfig.patternViewHeight,
            displayValue = "${(state.splitScreenConfig.patternViewHeight * 100).toInt()}%",
            range = splitScreenHeightRange,
            onValueChange = { 
                onStateChange(state.copy(
                    splitScreenConfig = state.splitScreenConfig.copy(patternViewHeight = it)
                ))
            },
        )
    }
    
    QuickSettingsSectionHeading(stringResource(R.string.acceptance_policy_title))
    PolicyOption(
        label = stringResource(R.string.strict_assist_policy),
        selected = state.acceptancePolicy == StitchAcceptancePolicy.STRICT_ASSIST,
        onClick = { onStateChange(state.copy(acceptancePolicy = StitchAcceptancePolicy.STRICT_ASSIST)) },
    )
    PolicyOption(
        label = stringResource(R.string.freeform_policy),
        selected = state.acceptancePolicy == StitchAcceptancePolicy.FREEFORM,
        onClick = { onStateChange(state.copy(acceptancePolicy = StitchAcceptancePolicy.FREEFORM)) },
    )
    SettingSlider(
        label = stringResource(R.string.corner_tolerance_setting),
        value = state.cornerTolerance,
        displayValue = "${(state.cornerTolerance * 100).toInt()}%",
        range = 0f..0.5f,
        onValueChange = { onStateChange(state.copy(cornerTolerance = it)) },
    )
    SettingSlider(
        label = stringResource(R.string.recognizer_traversal_setting),
        value = state.minimumTraversal,
        displayValue = "${(state.minimumTraversal * 100).toInt()}%",
        range = 0f..1f,
        onValueChange = { onStateChange(state.copy(minimumTraversal = it)) },
    )
    SettingSlider(
        label = stringResource(R.string.snap_distance_setting),
        value = state.snapDistance,
        displayValue = "${(state.snapDistance * 100).toInt()}%",
        range = 0f..0.5f,
        onValueChange = { onStateChange(state.copy(snapDistance = it)) },
    )
    QuickSettingsSectionHeading(
        text = stringResource(R.string.remover_settings_title),
        modifier = Modifier.padding(top = 8.dp),
    )
    QuickSettingSwitch(
        label = stringResource(R.string.protect_completed_cells_setting),
        checked = state.protectCompletedCells,
        onCheckedChange = { onStateChange(state.copy(protectCompletedCells = it)) },
    )
    QuickSettingSwitch(
        label = stringResource(R.string.remove_one_per_stroke_setting),
        checked = state.removeOnePerStroke,
        onCheckedChange = { onStateChange(state.copy(removeOnePerStroke = it)) },
    )
    QuickSettingsSectionHeading(
        text = stringResource(R.string.quick_settings_audio_title),
        modifier = Modifier.padding(top = 8.dp),
    )
    QuickSettingSwitch(
        label = stringResource(R.string.haptics_setting),
        checked = state.hapticsEnabled,
        onCheckedChange = { onStateChange(state.copy(hapticsEnabled = it)) },
        onLabelClick = onHapticsSettings,
    )
    QuickSettingSwitch(
        label = stringResource(R.string.sound_setting),
        checked = state.soundEnabled,
        onCheckedChange = { onStateChange(state.copy(soundEnabled = it)) },
    )
    if (state.gameplayMode == GameplayMode.FREEFORM) {
        SettingSlider(
            label = stringResource(R.string.guide_opacity_setting),
            value = state.guideOpacity,
            displayValue = "${(state.guideOpacity * 100).toInt()}%",
            range = 0f..1f,
            onValueChange = { onStateChange(state.copy(guideOpacity = it)) },
        )
    }
    QuickSettingSwitch(
        label = stringResource(R.string.grid_visibility_setting),
        checked = state.gridVisible,
        onCheckedChange = { onStateChange(state.copy(gridVisible = it)) },
    )
    TextButton(onClick = onAdvancedSettings) {
        QuickSettingsBodyText(stringResource(R.string.advanced_settings))
    }
    TextButton(onClick = onAllSettings) {
        QuickSettingsBodyText(stringResource(R.string.all_settings))
    }
    if (onSaveCheckpoint != null) {
        TextButton(onClick = onSaveCheckpoint) {
            QuickSettingsBodyText(stringResource(R.string.save_progress))
        }
    }
    TextButton(onClick = onBackToMain) {
        QuickSettingsBodyText(stringResource(R.string.back_to_main_screen))
    }
}

@Composable
private fun HapticsSettingsContent(
    state: QuickSettingsState,
    onStateChange: (QuickSettingsState) -> Unit,
    onBack: () -> Unit,
) {
    QuickSettingsSectionHeading(
        text = stringResource(R.string.haptics_settings_title),
        modifier = Modifier.padding(vertical = 8.dp),
    )
    QuickSettingSwitch(
        label = stringResource(R.string.haptics_enabled_setting),
        checked = state.hapticsEnabled,
        onCheckedChange = { onStateChange(state.copy(hapticsEnabled = it)) },
    )
    QuickSettingSwitch(
        label = stringResource(R.string.haptics_per_stitch_setting),
        checked = state.hapticsPerStitch,
        onCheckedChange = { onStateChange(state.copy(hapticsPerStitch = it)) },
    )
    QuickSettingSwitch(
        label = stringResource(R.string.haptics_per_row_setting),
        checked = state.hapticsPerRow,
        onCheckedChange = { onStateChange(state.copy(hapticsPerRow = it)) },
    )
    TextButton(onClick = onBack) {
        QuickSettingsBodyText(stringResource(R.string.back_to_settings))
    }
}

@Composable
private fun AdvancedSettingsContent(
    state: QuickSettingsState,
    onStateChange: (QuickSettingsState) -> Unit,
    onBack: () -> Unit,
) {
    QuickSettingsSectionHeading(
        text = stringResource(R.string.advanced_settings),
        modifier = Modifier.padding(vertical = 8.dp),
    )
    SettingSlider(
        label = stringResource(R.string.remover_traversal_setting),
        value = state.removerMinimumTraversal,
        displayValue = "${(state.removerMinimumTraversal * 100).toInt()}%",
        range = 0f..1f,
        onValueChange = { onStateChange(state.copy(removerMinimumTraversal = it)) },
    )
    SettingSlider(
        label = stringResource(R.string.remover_angle_setting),
        value = state.perpAngleTolerance,
        displayValue = "${state.perpAngleTolerance.toInt()}°",
        range = 0f..90f,
        onValueChange = { onStateChange(state.copy(perpAngleTolerance = it)) },
    )
    QuickSettingsSectionHeading(stringResource(R.string.allowed_connections_title))
    StitchConnection.entries.forEach { connection ->
        QuickSettingSwitch(
            label = connectionLabel(connection),
            checked = connection in state.allowedConnections,
            onCheckedChange = { checked ->
                val updated = if (checked) {
                    state.allowedConnections + connection
                } else {
                    state.allowedConnections - connection
                }
                if (updated.isNotEmpty()) onStateChange(state.copy(allowedConnections = updated))
            },
        )
    }
    TextButton(onClick = onBack) {
        QuickSettingsBodyText(stringResource(R.string.back_to_settings))
    }
}

@Composable
private fun PolicyOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        QuickSettingsBodyText(label)
    }
}

@Composable
private fun QuickSettingsSectionHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.titleMedium.copy(
            fontSize = 36.sp,
            lineHeight = 44.sp,
            fontWeight = FontWeight.Bold,
        ),
    )
}

@Composable
private fun QuickSettingsBodyText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontSize = 34.sp,
            lineHeight = 42.sp,
        ),
    )
}

@Composable
private fun QuickSettingSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onLabelClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onLabelClick == null) {
            QuickSettingsBodyText(label, Modifier.weight(1f))
        } else {
            Box(
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onLabelClick),
                contentAlignment = Alignment.CenterStart,
            ) {
                QuickSettingsBodyText(label)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}

@Composable
private fun SettingSlider(
    label: String,
    value: Float,
    displayValue: String,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        QuickSettingsBodyText(stringResource(R.string.setting_value, label, displayValue))
        Slider(value = value, onValueChange = onValueChange, valueRange = range)
    }
}

@Composable
private fun GameplayModeOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 24.dp)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        QuickSettingsBodyText(label, Modifier.weight(1f))
    }
}

private fun connectionLabel(connection: StitchConnection): String = when (connection) {
    StitchConnection.SLASH -> "Slash diagonal"
    StitchConnection.BACKSLASH -> "Backslash diagonal"
    StitchConnection.TOP -> "Top edge"
    StitchConnection.BOTTOM -> "Bottom edge"
    StitchConnection.LEFT -> "Left edge"
    StitchConnection.RIGHT -> "Right edge"
}
