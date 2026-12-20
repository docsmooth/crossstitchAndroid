package com.docsmooth.thumbstitch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import com.docsmooth.thumbstitch.R
import com.docsmooth.thumbstitch.domain.GameplayMode
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.StitchValidationPolicy
import com.docsmooth.thumbstitch.domain.StrokeRecognitionResult
import com.docsmooth.thumbstitch.persistence.ProgressRepository
import com.docsmooth.thumbstitch.persistence.SavedProgress
import com.docsmooth.thumbstitch.persistence.saveIfChanged
import com.docsmooth.thumbstitch.rendering.FabricColor
import com.docsmooth.thumbstitch.rendering.PatternGrid
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

/**
 * Split-screen pattern editor with pattern preview on top and
 * canvas on bottom with emoji color selection.
 */
@Composable
fun SplitScreenPatternEditor(
    pattern: Pattern,
    modifier: Modifier = Modifier,
    repository: ProgressRepository? = null,
    initialState: SavedProgress? = null,
    onBackToMain: (SavedProgress) -> Unit = {},
    quickSettings: QuickSettingsState = QuickSettingsState(),
    onQuickSettingsChange: (QuickSettingsState) -> Unit = {},
    splitScreenConfig: SplitScreenConfig = SplitScreenConfig(),
    // State from outer PatternEditor for consistency across modes
    sharedState: SavedProgress? = null,
    sharedRemoverMode: Boolean? = null,
    onSharedStateChange: ((SavedProgress) -> Unit)? = null,
    onSharedRemoverModeChange: ((Boolean) -> Unit)? = null,
) {
    val usedIndices = remember(pattern) { pattern.usedColorIndices() }
    val gameplayEmojis = remember(pattern, usedIndices) {
        EmojiRandomizer.gameplayKey(pattern.id, usedIndices)
    }
    val colors = remember(pattern, usedIndices) {
        pattern.palette.filter { it.id.toInt() in usedIndices }
    }
    
    val restored = remember(pattern, repository, initialState) {
        runCatching {
            initialState ?: repository?.load(pattern)
            ?: SavedProgress(PatternProgress(pattern), colors.firstOrNull()?.id)
        }
    }
    
    if (restored.isFailure) return
    
    // Use shared state if provided, otherwise create local state
    // This ensures consistency between split-screen and freeform modes
    var state by remember(pattern, repository, sharedState) {
        mutableStateOf(sharedState ?: restored.getOrThrow())
    }
    // Notify parent when state changes (if callback provided)
    LaunchedEffect(state) {
        if (sharedState == null) onSharedStateChange?.invoke(state)
    }
    
    var removerMode by remember(pattern, sharedRemoverMode) {
        mutableStateOf(sharedRemoverMode ?: false)
    }
    // Notify parent when remover mode changes (if callback provided)
    LaunchedEffect(removerMode) {
        onSharedRemoverModeChange?.invoke(removerMode)
    }
    val progress = state.progress
    val selectedColorId = state.selectedColorId
    val selectedColor = colors.firstOrNull { it.id == selectedColorId }
    val validationPolicy = androidx.compose.runtime.remember(quickSettings) {
        StitchValidationPolicy(quickSettings.acceptancePolicy)
    }
    
    val scope = rememberCoroutineScope()
    var savePending by remember(pattern, repository) { mutableStateOf(false) }
    
    LaunchedEffect(repository, savePending) {
        while (savePending && repository != null) {
            delay(2_000)
            try {
                repository.save(state)
                savePending = false
            } catch (_: Exception) {
                // Retry while the editor remains open.
            }
        }
    }
    
    fun updateState(updated: SavedProgress, settings: QuickSettingsState = quickSettings) {
        val previous = state
        val saved = updated.withSettings(settings)
        state = saved
        if (sharedState != null && onSharedStateChange != null) {
            onSharedStateChange(saved)
            return
        }
        try {
            repository?.saveIfChanged(previous, saved)
            savePending = false
        } catch (_: Exception) {
            savePending = true
        }
    }

    var patternHeight by remember(pattern) { mutableStateOf(splitScreenConfig.patternViewHeight) }
    LaunchedEffect(splitScreenConfig.patternViewHeight) {
        patternHeight = splitScreenConfig.patternViewHeight
    }
    val dividerHeight = 48.dp
    val dividerPixels = with(LocalDensity.current) { dividerHeight.toPx() }
    var contentHeight by remember { mutableStateOf(0f) }
    val dividerDescription = stringResource(R.string.split_screen_divider)
    fun updatePatternHeight(value: Float) {
        val height = value.coerceIn(splitScreenHeightRange)
        patternHeight = height
        val updated = quickSettings.copy(splitScreenConfig = splitScreenConfig.copy(patternViewHeight = height))
        onQuickSettingsChange(updated)
        if (sharedState == null) updateState(state, updated)
    }

    Column(modifier = modifier.fillMaxSize().onSizeChanged { contentHeight = it.height.toFloat() }) {
        // Top: pattern preview (read-only)
        PatternGrid(
            progress = progress,
            modifier = Modifier
                .weight(patternHeight)
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            previewColor = selectedColor?.let { Color(it.argb) } ?: FabricColor,
            recognizerConfig = quickSettings.recognizerConfig(),
            removerMode = false,
            removerConfig = quickSettings.removerConfig(),
            guideOpacity = 1f,
            guideEmojis = gameplayEmojis,
            gridVisible = quickSettings.gridVisible,
            readOnlyMode = true,  // Pattern preview is read-only
            onStrokeResult = {},
            onRemovalResult = {},
        )
        
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(dividerHeight)
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { delta ->
                        val availableHeight = contentHeight - dividerPixels
                        if (availableHeight > 0f) updatePatternHeight(patternHeight + delta / availableHeight)
                    },
                )
                .semantics {
                    contentDescription = dividerDescription
                    progressBarRangeInfo = ProgressBarRangeInfo(patternHeight, splitScreenHeightRange)
                    setProgress { updatePatternHeight(it); true }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(2.dp)
                .background(MaterialTheme.colorScheme.outlineVariant))
        }
        
        // Bottom: canvas (interactive)
        PatternGrid(
            progress = progress,
            modifier = Modifier
                .weight(1f - patternHeight)
                .fillMaxWidth()
                .padding(top = 8.dp),
            previewColor = selectedColor?.let { Color(it.argb) } ?: FabricColor,
            recognizerConfig = quickSettings.recognizerConfig(),
            removerMode = removerMode,
            removerConfig = quickSettings.removerConfig(),
            guideOpacity = 0f,
            gridVisible = quickSettings.gridVisible,
            readOnlyMode = false,  // Canvas is interactive
            onStrokeResult = { result ->
                if (!removerMode && result is StrokeRecognitionResult.AcceptedLong) {
                    val current = state
                    val updated = current.progress.withLongStitch(result.start, result.end, current.selectedColorId)
                    if (updated !== current.progress) updateState(current.copy(progress = updated))
                } else if (!removerMode && result is StrokeRecognitionResult.Accepted) {
                    val current = state
                    val target = pattern.targetColorAt(result.position)
                    if (!validationPolicy.isColorAccepted(current.selectedColorId, target?.id)) {
                        // Wrong color - ignore
                    } else {
                        val updated = current.progress.withStitchOrEmptyAdjacent(
                            result.position,
                            result.connection,
                            current.selectedColorId,
                        ) { adjacentPos ->
                            validationPolicy.isColorAccepted(
                                current.selectedColorId,
                                pattern.targetColorAt(adjacentPos)?.id,
                            )
                        }
                        if (updated !== current.progress) updateState(current.copy(progress = updated))
                    }
                }
            },
            onRemovalResult = { result ->
                val current = state
                val updated = current.progress.withoutRemovals(result)
                if (updated !== current.progress) updateState(current.copy(progress = updated))
            },
        )
    }
}

