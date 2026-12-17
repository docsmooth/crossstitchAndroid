package com.docsmooth.thumbstitch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.docsmooth.thumbstitch.R
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternColor
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.RemovalResult
import com.docsmooth.thumbstitch.domain.StitchValidationPolicy
import com.docsmooth.thumbstitch.domain.StrokeRecognitionResult
import com.docsmooth.thumbstitch.persistence.BuiltInPatterns
import com.docsmooth.thumbstitch.persistence.LocalProgressRepository
import com.docsmooth.thumbstitch.persistence.ProgressRepository
import com.docsmooth.thumbstitch.persistence.SavedProgress
import com.docsmooth.thumbstitch.persistence.saveIfChanged
import com.docsmooth.thumbstitch.rendering.FabricColor
import com.docsmooth.thumbstitch.rendering.PatternGrid
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

@Composable
fun PatternScreen(
    modifier: Modifier = Modifier,
    pattern: Pattern? = null,
    repository: ProgressRepository? = null,
    initialState: SavedProgress? = null,
    onBackToMain: (SavedProgress) -> Unit = {},
    quickSettingsState: QuickSettingsState? = null,
    onQuickSettingsChange: ((QuickSettingsState) -> Unit)? = null,
) {
    val context = LocalContext.current
    val activePattern = pattern ?: remember(context) { BuiltInPatterns(context.assets).loadSmallCow() }
    val activeRepository = repository ?: remember(context) { LocalProgressRepository(context.filesDir) }
    var localQuickSettings by remember { mutableStateOf(QuickSettingsState()) }
    val activeQuickSettings = quickSettingsState ?: localQuickSettings
    val updateQuickSettings = onQuickSettingsChange ?: { localQuickSettings = it }
    PatternEditor(
        pattern = activePattern,
        modifier = modifier,
        repository = activeRepository,
        initialState = initialState,
        onBackToMain = onBackToMain,
        quickSettings = activeQuickSettings,
        onQuickSettingsChange = updateQuickSettings,
    )
}

@Composable
internal fun PatternEditor(
    pattern: Pattern,
    modifier: Modifier = Modifier,
    repository: ProgressRepository? = null,
    initialState: SavedProgress? = null,
    onBackToMain: (SavedProgress) -> Unit = {},
    quickSettings: QuickSettingsState = QuickSettingsState(),
    onQuickSettingsChange: (QuickSettingsState) -> Unit = {},
) {
    val usedIndices = remember(pattern) { pattern.usedColorIndices() }
    val colors = remember(pattern, usedIndices) {
        pattern.palette.filter { it.id.toInt() in usedIndices }
    }
    
    // Compute pattern SHA256 for emoji generation
    val patternSha256 = remember(pattern.id) {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        digest.digest(pattern.id.toByteArray()).joinToString("") { "%02x".format(it) }
    }
    val restored = remember(pattern, repository, initialState) {
        runCatching {
            initialState ?: repository?.load(pattern)
            ?: SavedProgress(PatternProgress(pattern), colors.firstOrNull()?.id)
        }
    }
    if (restored.isFailure) {
        Text(stringResource(R.string.progress_load_error), modifier = modifier.padding(16.dp))
        return
    }
    var state by remember(pattern, repository) { mutableStateOf(restored.getOrThrow()) }
    val selectedColorId = state.selectedColorId
    val progress = state.progress
    var showColors by remember(pattern) { mutableStateOf(false) }
    var showQuickSettings by remember(pattern) { mutableStateOf(false) }
    var removerMode by remember(pattern) { mutableStateOf(false) }
    val validationPolicy = StitchValidationPolicy(quickSettings.acceptancePolicy)
    val selectedColor = colors.firstOrNull { it.id == selectedColorId }
    val fabricName = stringResource(R.string.fabric_color)
    val wrongColorMessage = stringResource(R.string.wrong_thread_color)
    val saveErrorMessage = stringResource(R.string.progress_save_error)
    val snackbarHost = remember { SnackbarHostState() }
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

    fun updateState(updated: SavedProgress) {
        val previous = state
        state = updated
        try {
            repository?.saveIfChanged(previous, updated)
            savePending = false
        } catch (_: Exception) {
            savePending = true
            scope.launch { snackbarHost.showSnackbar(saveErrorMessage) }
        }

    }

    fun leaveForMainScreen() {
        try {
            repository?.save(state)
            onBackToMain(state)
        } catch (_: Exception) {
            scope.launch { snackbarHost.showSnackbar(saveErrorMessage) }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHost) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(onClick = { showColors = true }) {
                    if (removerMode) {
                        Text("✂️", modifier = Modifier.padding(end = 4.dp))
                        Text(stringResource(R.string.stitch_remover_mode))
                    } else {
                        ThreadColorSwatch(selectedColor?.let { Color(it.argb) } ?: FabricColor)
                        val emoji = if (selectedColor != null) {
                            remember(selectedColor, patternSha256) {
                                EmojiRandomizer.getEmojiForColor(selectedColor.id.toInt(), patternSha256)
                            }
                        } else ""
                        Text(
                            stringResource(
                                R.string.thread_color_button,
                                "$emoji${if (emoji.isNotEmpty()) " " else ""}${selectedColor?.name ?: fabricName}"
                            ),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
                IconButton(onClick = { showQuickSettings = true }) {
                    Image(
                        painter = painterResource(com.docsmooth.thumbstitch.R.drawable.thumbstitch_gear),
                        contentDescription = stringResource(R.string.quick_settings_title),
                    )
                }
            }
            
            // Route between gameplay modes
            when (quickSettings.gameplayMode) {
                GameplayMode.SPLIT_SCREEN_EMOJI_KEY -> {
                    SplitScreenPatternEditor(
                        pattern = pattern,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        repository = repository,
                        initialState = initialState,
                        onBackToMain = onBackToMain,
                        quickSettings = quickSettings,
                        onQuickSettingsChange = onQuickSettingsChange,
                        splitScreenConfig = quickSettings.splitScreenConfig,
                        sharedState = state,
                        sharedRemoverMode = removerMode,
                        onSharedStateChange = { newState -> state = newState },
                        onSharedRemoverModeChange = { newMode -> removerMode = newMode },
                    )
                }
                GameplayMode.FREEFORM -> {
                    PatternGrid(
                        progress = progress,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        previewColor = selectedColor?.let { Color(it.argb) } ?: FabricColor,
                        recognizerConfig = quickSettings.recognizerConfig(),
                        removerMode = removerMode,
                        removerConfig = quickSettings.removerConfig(),
                        guideOpacity = quickSettings.guideOpacity,
                        gridVisible = quickSettings.gridVisible,
                        onStrokeResult = { result ->
                            // Only handle stroke results when NOT in remover mode
                            if (!removerMode && result is StrokeRecognitionResult.Accepted) {
                                val current = state
                                val target = pattern.targetColorAt(result.position)
                                if (!validationPolicy.isColorAccepted(current.selectedColorId, target?.id)) {
                                    scope.launch { snackbarHost.showSnackbar(wrongColorMessage) }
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
                            val removals = when (result) {
                                is RemovalResult.Removed -> listOf(result)
                                is RemovalResult.RemovedMultiple -> result.removals
                                else -> emptyList()
                            }
                            if (removals.isNotEmpty()) {
                                val current = state
                                val updated = removals.fold(current.progress) { progress, removal ->
                                    progress.removeConnection(removal.position, removal.connection, removal.colorId)
                                }
                                if (updated !== current.progress) updateState(current.copy(progress = updated))
                            }
                        },
                    )
                }
            }
        }
    }

    if (showColors) {
        ColorDrawer(
            colors = colors,
            showFabric = 0 in usedIndices,
            selectedColorId = selectedColorId,
            removerMode = removerMode,
            patternSha256 = patternSha256,
            onSelect = {
                if (it != state.selectedColorId) updateState(state.copy(selectedColorId = it))
                removerMode = false
                showColors = false
            },
            onRemoverToggle = {
                removerMode = !removerMode
                showColors = false
            },
            onDismiss = { showColors = false },
        )
    }
    if (showQuickSettings) {
        QuickSettingsDrawer(
            state = quickSettings,
            onStateChange = onQuickSettingsChange,
            onAllSettings = { showQuickSettings = false },
            onBackToMain = {
                showQuickSettings = false
                leaveForMainScreen()
            },
            onDismiss = { showQuickSettings = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColorDrawer(
    colors: List<PatternColor>,
    showFabric: Boolean,
    selectedColorId: String?,
    removerMode: Boolean,
    patternSha256: String,
    onSelect: (String?) -> Unit,
    onRemoverToggle: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            stringResource(R.string.thread_colors_title),
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        LazyColumn(Modifier.heightIn(max = 480.dp).selectableGroup()) {
            if (showFabric) {
                item(key = "fabric") {
                    ColorOption(
                        name = stringResource(R.string.fabric_color),
                        color = FabricColor,
                        selected = selectedColorId == null && !removerMode,
                        emoji = "",
                        onClick = { onSelect(null) },
                    )
                }
            }
            items(colors, key = { it.id }) { color ->
                ColorOption(
                    name = color.name,
                    color = Color(color.argb),
                    selected = selectedColorId == color.id && !removerMode,
                    emoji = EmojiRandomizer.getEmojiForColor(color.id.toInt(), patternSha256),
                    onClick = { onSelect(color.id) },
                )
            }
            item(key = "remover") {
                RemoverOption(
                    selected = removerMode,
                    onClick = onRemoverToggle,
                )
            }
        }
    }
}

@Composable
private fun ColorOption(name: String, color: Color, selected: Boolean, emoji: String = "", onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ThreadColorSwatch(color)
        Text("${emoji}${if (emoji.isNotEmpty()) " " else ""}$name", Modifier.weight(1f))
        if (selected) Text(stringResource(R.string.selected_color))
    }
}

@Composable
private fun RemoverOption(selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier.size(32.dp)
                .background(Color.LightGray, CircleShape)
                .border(1.dp, Color.DarkGray, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (selected) "✂️" else "🚫", modifier = Modifier.padding(0.dp))
        }
        Text(stringResource(R.string.stitch_remover), Modifier.weight(1f))
        if (selected) Text(stringResource(R.string.selected_color))
    }
}

@Composable
private fun ThreadColorSwatch(color: Color) {
    Box(
        Modifier.size(32.dp)
            .background(color, CircleShape)
            .border(1.dp, Color.DarkGray, CircleShape),
    )
}
