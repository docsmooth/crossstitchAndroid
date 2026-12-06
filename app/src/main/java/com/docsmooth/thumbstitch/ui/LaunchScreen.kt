package com.docsmooth.thumbstitch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.docsmooth.thumbstitch.R
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.persistence.SavedProgress

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LaunchScreen(
    patterns: List<Pattern>,
    selectedPattern: Pattern,
    savedProgress: SavedProgress?,
    onPatternSelected: (Pattern) -> Unit,
    onContinue: () -> Unit,
    onSave: () -> Unit,
    onLoad: () -> Unit,
    quickSettings: QuickSettingsState,
    onQuickSettingsChange: (QuickSettingsState) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showPatternChooser by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.app_name))
        Text(stringResource(R.string.pattern_hub_tagline))
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.continue_stitching))
                Text(stringResource(R.string.selected_pattern, selectedPattern.name))
                StatusPreviewPlaceholder()
                LinearProgressIndicator(
                    progress = { progressFraction(savedProgress, selectedPattern) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = onContinue, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.continue_button))
                }
            }
        }
        OutlinedButton(
            onClick = { showPatternChooser = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.choose_pattern))
        }
        OutlinedButton(
            onClick = onSave,
            enabled = savedProgress != null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.save_progress))
        }
        OutlinedButton(onClick = onLoad, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.load_progress))
        }
        OutlinedButton(
            onClick = { showSettings = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.settings))
        }
    }

    if (showPatternChooser) {
        ModalBottomSheet(onDismissRequest = { showPatternChooser = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.choose_pattern))
                patterns.forEach { pattern ->
                    Button(
                        onClick = {
                            onPatternSelected(pattern)
                            showPatternChooser = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(pattern.name)
                    }
                }
                if (showSettings) {
                    QuickSettingsDrawer(
                        state = quickSettings,
                        onStateChange = onQuickSettingsChange,
                        onAllSettings = {},
                        onBackToMain = { showSettings = false },
                        onDismiss = { showSettings = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusPreviewPlaceholder() {
    Card(
        modifier = Modifier.fillMaxWidth().height(160.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                stringResource(R.string.status_preview_placeholder),
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

private fun progressFraction(savedProgress: SavedProgress?, pattern: Pattern): Float {
    val completed = savedProgress?.progress?.completedCellCount ?: 0
    return (completed.toFloat() / (pattern.width * pattern.height).coerceAtLeast(1)).coerceIn(0f, 1f)
}
