package com.docsmooth.thumbstitch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.unit.dp
import com.docsmooth.thumbstitch.R
import com.docsmooth.thumbstitch.domain.StitchAcceptancePolicy
import com.docsmooth.thumbstitch.domain.StitchConnection
import com.docsmooth.thumbstitch.domain.StitchRecognizerConfig
import com.docsmooth.thumbstitch.domain.StitchRemoverConfig

data class QuickSettingsState(
    val acceptancePolicy: StitchAcceptancePolicy = StitchAcceptancePolicy.FREEFORM,
    val cornerTolerance: Float = 0.50f,
    val minimumTraversal: Float = 0.50f,
    val snapDistance: Float = 0.50f,
    val allowMultipleCells: Boolean = true,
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
) {
    fun recognizerConfig(): StitchRecognizerConfig {
        val strictAssist = acceptancePolicy == StitchAcceptancePolicy.STRICT_ASSIST
        return StitchRecognizerConfig(
        cornerTolerance = cornerTolerance,
        minimumTraversal = minimumTraversal,
        snapDistance = snapDistance,
            allowMultipleCells = if (strictAssist) false else allowMultipleCells,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickSettingsDrawer(
    state: QuickSettingsState,
    onStateChange: (QuickSettingsState) -> Unit,
    onAllSettings: () -> Unit = {},
    onBackToMain: () -> Unit = {},
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAdvancedSettings by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 320.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (showAdvancedSettings) {
                AdvancedSettingsContent(
                    state = state,
                    onStateChange = onStateChange,
                    onBack = { showAdvancedSettings = false },
                )
            } else {
                MainSettingsContent(
                    state = state,
                    onStateChange = onStateChange,
                    onAdvancedSettings = { showAdvancedSettings = true },
                    onAllSettings = onAllSettings,
                    onBackToMain = onBackToMain,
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
    onAllSettings: () -> Unit,
    onBackToMain: () -> Unit,
) {
    Text(stringResource(R.string.quick_settings_title), modifier = Modifier.padding(vertical = 8.dp))
    
    Text("Gameplay Mode", modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
    GameplayModeOption(
        label = "Freeform",
        selected = state.gameplayMode == GameplayMode.FREEFORM,
        onClick = { onStateChange(state.copy(gameplayMode = GameplayMode.FREEFORM)) },
    )
    GameplayModeOption(
        label = "Split-Screen with Emoji Key",
        selected = state.gameplayMode == GameplayMode.SPLIT_SCREEN_EMOJI_KEY,
        onClick = { onStateChange(state.copy(gameplayMode = GameplayMode.SPLIT_SCREEN_EMOJI_KEY)) },
    )
    
    if (state.gameplayMode == GameplayMode.SPLIT_SCREEN_EMOJI_KEY) {
        SettingSlider(
            label = "Pattern Preview Height",
            value = state.splitScreenConfig.patternViewHeight,
            displayValue = "${(state.splitScreenConfig.patternViewHeight * 100).toInt()}%",
            range = 0.3f..0.7f,
            onValueChange = { 
                onStateChange(state.copy(
                    splitScreenConfig = state.splitScreenConfig.copy(patternViewHeight = it)
                ))
            },
        )
    }
    
    Text(stringResource(R.string.acceptance_policy_title))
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
    QuickSettingSwitch(
        label = stringResource(R.string.multiple_cells_setting),
        checked = state.allowMultipleCells,
        onCheckedChange = { onStateChange(state.copy(allowMultipleCells = it)) },
    )
    Text(stringResource(R.string.remover_settings_title), modifier = Modifier.padding(top = 8.dp))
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
    Text(stringResource(R.string.quick_settings_audio_title), modifier = Modifier.padding(top = 8.dp))
    QuickSettingSwitch(
        label = stringResource(R.string.haptics_setting),
        checked = state.hapticsEnabled,
        onCheckedChange = { onStateChange(state.copy(hapticsEnabled = it)) },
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
        Text(stringResource(R.string.advanced_settings))
    }
    TextButton(onClick = onAllSettings) {
        Text(stringResource(R.string.all_settings))
    }
    TextButton(onClick = onBackToMain) {
        Text(stringResource(R.string.back_to_main_screen))
    }
}

@Composable
private fun AdvancedSettingsContent(
    state: QuickSettingsState,
    onStateChange: (QuickSettingsState) -> Unit,
    onBack: () -> Unit,
) {
    Text(stringResource(R.string.advanced_settings), modifier = Modifier.padding(vertical = 8.dp))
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
    Text(stringResource(R.string.allowed_connections_title))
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
        Text(stringResource(R.string.back_to_settings))
    }
}

@Composable
private fun PolicyOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label)
    }
}

@Composable
private fun QuickSettingSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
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
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(stringResource(R.string.setting_value, label, displayValue))
        Slider(value = value, onValueChange = onValueChange, valueRange = range)
    }
}

@Composable
private fun GameplayModeOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, Modifier.weight(1f))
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
