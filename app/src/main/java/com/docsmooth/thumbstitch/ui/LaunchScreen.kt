package com.docsmooth.thumbstitch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Image
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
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
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(R.drawable.thumbstitch_brand),
                    contentDescription = stringResource(R.string.brand_icon_description),
                    modifier = Modifier.size(64.dp),
                )
                BrandWordmark(modifier = Modifier.weight(1f, fill = false))
            }
            Text(
                stringResource(R.string.brand_tagline),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 40.sp,
                    lineHeight = 44.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                textAlign = TextAlign.Center,
            )
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.continue_stitching),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 26.sp),
                )
                Text(
                    stringResource(R.string.selected_pattern, selectedPattern.name),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 24.sp),
                )
                StatusPreviewPlaceholder()
                LinearProgressIndicator(
                    progress = { progressFraction(savedProgress, selectedPattern) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = onContinue, modifier = Modifier.fillMaxWidth()) {
                    MenuButtonLabel(stringResource(R.string.continue_button))
                }
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.pattern_hub_tagline),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 28.sp),
                textAlign = TextAlign.Center,
            )
            OutlinedButton(
                onClick = { showPatternChooser = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                MenuButtonLabel(stringResource(R.string.choose_pattern))
            }
            OutlinedButton(
                onClick = onSave,
                enabled = savedProgress != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                MenuButtonLabel(stringResource(R.string.save_progress))
            }
            OutlinedButton(onClick = onLoad, modifier = Modifier.fillMaxWidth()) {
                MenuButtonLabel(stringResource(R.string.load_progress))
            }
        }
        OutlinedButton(
            onClick = { showSettings = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            MenuButtonLabel(stringResource(R.string.settings))
        }
    }

    if (showPatternChooser) {
        ModalBottomSheet(onDismissRequest = { showPatternChooser = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.choose_pattern),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 30.sp),
                )
                patterns.forEach { pattern ->
                    Button(
                        onClick = {
                            onPatternSelected(pattern)
                            showPatternChooser = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        MenuButtonLabel(pattern.name)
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
private fun BrandWordmark(modifier: Modifier = Modifier) {
    val thumb = stringResource(R.string.brand_thumb)
    val stitch = stringResource(R.string.brand_stitch)
    val wordmark = buildAnnotatedString {
        withStyle(SpanStyle(color = Color.Black)) { append(thumb) }
        withStyle(SpanStyle(color = thumbStitchPurple)) { append(stitch) }
    }

    BasicText(
        text = wordmark,
        modifier = modifier,
        style = MaterialTheme.typography.displaySmall.copy(
            lineHeight = 1.1.em,
            fontWeight = FontWeight.Bold,
        ),
        autoSize = TextAutoSize.StepBased(minFontSize = 1.sp, maxFontSize = 88.sp),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
    )
}

@Composable
private fun MenuButtonLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium.copy(fontSize = 26.sp))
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
