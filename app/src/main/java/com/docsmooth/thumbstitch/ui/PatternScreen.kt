package com.docsmooth.thumbstitch.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.docsmooth.thumbstitch.R
import com.docsmooth.thumbstitch.domain.GameplayMode
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternColor
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.StitchValidationPolicy
import com.docsmooth.thumbstitch.domain.StrokeRecognitionResult
import com.docsmooth.thumbstitch.persistence.BuiltInPatterns
import com.docsmooth.thumbstitch.persistence.LocalProgressRepository
import com.docsmooth.thumbstitch.persistence.InvalidProgressException
import com.docsmooth.thumbstitch.persistence.ProgressRepository
import com.docsmooth.thumbstitch.persistence.SavedProgress
import com.docsmooth.thumbstitch.persistence.UnvalidatedSaveException
import com.docsmooth.thumbstitch.persistence.recordedGameplayMode
import com.docsmooth.thumbstitch.persistence.saveIfChanged
import com.docsmooth.thumbstitch.rendering.FabricColor
import com.docsmooth.thumbstitch.rendering.PatternGrid
import kotlinx.coroutines.launch
import java.io.IOException

@Composable
internal fun PatternScreen(
    modifier: Modifier = Modifier,
    pattern: Pattern? = null,
    repository: ProgressRepository? = null,
    initialState: SavedProgress? = null,
    onBackToMain: (SavedProgress) -> Unit = {},
    quickSettingsState: QuickSettingsState? = null,
    onQuickSettingsChange: ((QuickSettingsState) -> Unit)? = null,
    onSaveCheckpoint: ((SavedProgress) -> Unit)? = null,
    onLeaveAfterCheckpoint: (() -> Unit)? = null,
    editorSession: EditorSaveSession? = null,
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
        onSaveCheckpoint = onSaveCheckpoint,
        onLeaveAfterCheckpoint = onLeaveAfterCheckpoint,
        editorSession = editorSession,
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
    onSaveCheckpoint: ((SavedProgress) -> Unit)? = null,
    onLeaveAfterCheckpoint: (() -> Unit)? = null,
    editorSession: EditorSaveSession? = null,
) {
    val resources = LocalResources.current
    val usedIndices = remember(pattern) { pattern.usedColorIndices() }
    val colors = remember(pattern, usedIndices) {
        pattern.palette.filter { it.id.toInt() in usedIndices }
    }
    
    val patternSha256 = remember(pattern.id) { EmojiRandomizer.patternSeed(pattern.id) }
    val gameplayEmojis = remember(pattern, usedIndices) {
        EmojiRandomizer.gameplayKey(pattern.id, usedIndices)
    }
    val restored = remember(pattern, repository, initialState, editorSession) {
        runCatching {
            val saved = editorSession?.state ?: initialState ?: repository?.load(pattern)
                ?: SavedProgress(PatternProgress(pattern), colors.firstOrNull()?.id)
                    .withSettings(quickSettings)
            saved to quickSettings.restoreFrom(saved)
        }
    }
    if (restored.isFailure) {
        Text(stringResource(R.string.progress_load_error), modifier = modifier.padding(16.dp))
        return
    }
    val (restoredState, restoredSettings) = restored.getOrThrow()
    val projectMode = restoredSettings.gameplayMode
    val activeSettings = quickSettings.copy(gameplayMode = projectMode)
    fun emojiForColor(color: PatternColor): String =
        if (projectMode == GameplayMode.SPLIT_SCREEN_EMOJI_KEY) {
            gameplayEmojis.getValue(color.id.toInt())
        } else {
            EmojiRandomizer.getEmojiForColor(color.id.toInt(), patternSha256)
        }
    fun SavedProgress.withEditorSettings(settings: QuickSettingsState): SavedProgress =
        if (restoredState.recordedGameplayMode == null) this
        else withSettings(settings.copy(gameplayMode = projectMode))

    val session = editorSession ?: remember(pattern, repository, initialState) { EditorSaveSession(restoredState) }
    LaunchedEffect(session) {
        if (restoredSettings != quickSettings) onQuickSettingsChange(restoredSettings)
    }
    val selectedColorId = session.state.selectedColorId
    val progress = session.state.progress
    var showColors by remember(pattern) { mutableStateOf(false) }
    var showQuickSettings by remember(pattern) { mutableStateOf(false) }
    var removerMode by remember(pattern) { mutableStateOf(false) }
    val validationPolicy = StitchValidationPolicy(activeSettings.acceptancePolicy)
    val selectedColor = colors.firstOrNull { it.id == selectedColorId }
    val fabricName = stringResource(R.string.fabric_color)
    val wrongColorMessage = stringResource(R.string.wrong_thread_color)
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun trySave(write: () -> SavedProgress) {
        try {
            session.state = write()
            session.saveFailure = null
            session.checkpointFailure = null
            if (session.leaveAfterSave) onBackToMain(session.state)
            return
        } catch (e: InvalidProgressException) {
            session.saveFailure = e
        } catch (e: IOException) {
            session.saveFailure = e
        } catch (e: SecurityException) {
            session.saveFailure = e
        }
        showQuickSettings = false
        showColors = false
    }

    fun updateState(updated: SavedProgress, settings: QuickSettingsState = activeSettings) {
        if (session.saveFailure != null) return
        val previous = session.state
        val saved = updated.withEditorSettings(settings)
        session.state = saved
        trySave { repository?.saveIfChanged(previous, saved) ?: saved }
    }

    fun leaveForMainScreen() {
        if (session.saveFailure != null) return
        session.leaveAfterSave = true
        val previous = session.state
        val updated = previous.withEditorSettings(activeSettings)
        session.state = updated
        trySave { repository?.saveIfChanged(previous, updated) ?: updated }
    }

    fun updateQuickSettings(updated: QuickSettingsState) {
        val settings = updated.copy(gameplayMode = projectMode)
        if (session.saveFailure == null && settings != activeSettings) {
            onQuickSettingsChange(settings)
            updateState(session.state, settings)
        }
    }

    fun saveCheckpoint(leave: Boolean = false) {
        val writeCheckpoint = onSaveCheckpoint ?: return
        val error = try {
            writeCheckpoint(session.state.withEditorSettings(activeSettings))
            if (leave) onLeaveAfterCheckpoint?.invoke()
            else scope.launch { snackbarHost.showSnackbar(resources.getString(R.string.checkpoint_saved)) }
            return
        } catch (e: InvalidProgressException) {
            e
        } catch (e: IOException) {
            e
        } catch (e: SecurityException) {
            e
        }
        val message = resources.getString(R.string.checkpoint_error, error.message.orEmpty())
        if (session.saveFailure != null) session.checkpointFailure = message
        else scope.launch { snackbarHost.showSnackbar(message) }
    }

    BackHandler(enabled = initialState?.metadata?.projectId != null && !showColors && !showQuickSettings) {
        leaveForMainScreen()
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
                            emojiForColor(selectedColor)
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
            
            when (projectMode) {
                GameplayMode.SPLIT_SCREEN_EMOJI_KEY -> {
                    SplitScreenPatternEditor(
                        pattern = pattern,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        repository = repository,
                        initialState = initialState,
                        onBackToMain = onBackToMain,
                        quickSettings = activeSettings,
                        onQuickSettingsChange = ::updateQuickSettings,
                        splitScreenConfig = activeSettings.splitScreenConfig,
                        sharedState = session.state,
                        sharedRemoverMode = removerMode,
                        onSharedStateChange = { newState -> updateState(newState) },
                        onSharedRemoverModeChange = { newMode -> removerMode = newMode },
                    )
                }
                GameplayMode.FREEFORM -> {
                    PatternGrid(
                        progress = progress,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        previewColor = selectedColor?.let { Color(it.argb) } ?: FabricColor,
                        recognizerConfig = activeSettings.recognizerConfig(),
                        removerMode = removerMode,
                        removerConfig = activeSettings.removerConfig(),
                        guideOpacity = activeSettings.guideOpacity,
                        gridVisible = activeSettings.gridVisible,
                        onStrokeResult = { result ->
                            if (!removerMode && result is StrokeRecognitionResult.AcceptedLong) {
                                val current = session.state
                                val updated = current.progress.withLongStitch(result.start, result.end, current.selectedColorId)
                                if (updated !== current.progress) updateState(current.copy(progress = updated))
                            } else if (!removerMode && result is StrokeRecognitionResult.Accepted) {
                                val current = session.state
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
                            val current = session.state
                            val updated = current.progress.withoutRemovals(result)
                            if (updated !== current.progress) updateState(current.copy(progress = updated))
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
            emojiForColor = ::emojiForColor,
            onSelect = {
                if (it != session.state.selectedColorId) updateState(session.state.copy(selectedColorId = it))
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
            state = activeSettings,
            gameplayModeLocked = true,
            onStateChange = ::updateQuickSettings,
            onAllSettings = { showQuickSettings = false },
            onSaveCheckpoint = onSaveCheckpoint?.let {
                {
                    showQuickSettings = false
                    saveCheckpoint()
                }
            },
            onBackToMain = {
                showQuickSettings = false
                leaveForMainScreen()
            },
            onDismiss = { showQuickSettings = false },
        )
    }

    val failedSave = session.saveFailure
    if (failedSave != null) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.progress_save_failed_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.progress_save_error, failedSave.message.orEmpty()))
                    if (failedSave is UnvalidatedSaveException) Text(stringResource(R.string.progress_replace_warning))
                    session.checkpointFailure?.let { Text(it) }
                    if (onLeaveAfterCheckpoint != null) {
                        TextButton(onClick = { saveCheckpoint(leave = true) }) {
                            Text(stringResource(R.string.progress_checkpoint_and_leave))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (failedSave is UnvalidatedSaveException && repository != null) {
                        trySave {
                            try {
                                repository.replaceUnvalidated(session.state, failedSave.confirmation)
                            } catch (e: IllegalArgumentException) {
                                throw InvalidProgressException(e.message.orEmpty(), e)
                            }
                            repository.load(pattern) ?: throw InvalidProgressException("Replacement save is missing")
                        }
                    } else {
                        trySave { repository?.saveSnapshot(session.state) ?: session.state }
                    }
                }) {
                    Text(stringResource(
                        if (failedSave is UnvalidatedSaveException) R.string.progress_confirm_replace else R.string.progress_retry,
                    ))
                }
            },
        )
    } else {
        session.recoveryWarning?.let { warning ->
            AlertDialog(
                onDismissRequest = { session.recoveryWarning = null },
                title = { Text(stringResource(R.string.progress_recovery_title)) },
                text = { Text(warning) },
                confirmButton = {
                    TextButton(onClick = { session.recoveryWarning = null }) { Text(stringResource(android.R.string.ok)) }
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColorDrawer(
    colors: List<PatternColor>,
    showFabric: Boolean,
    selectedColorId: String?,
    removerMode: Boolean,
    emojiForColor: (PatternColor) -> String,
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
                    emoji = emojiForColor(color),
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
