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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import com.docsmooth.thumbstitch.domain.GameplayMode
import com.docsmooth.thumbstitch.domain.StitchAcceptancePolicy
import com.docsmooth.thumbstitch.domain.CheckpointKind
import com.docsmooth.thumbstitch.persistence.CheckpointSummary
import com.docsmooth.thumbstitch.persistence.ProjectSummary
import com.docsmooth.thumbstitch.persistence.SavedProgress

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LaunchScreen(
    patterns: List<Pattern>,
    selectedPattern: Pattern?,
    selectedProject: ProjectSummary?,
    projects: List<ProjectSummary>,
    savedProgress: SavedProgress?,
    errorMessage: String?,
    statusMessage: String?,
    onOpenProject: (ProjectSummary) -> Boolean,
    onCreateProject: (Pattern, String, QuickSettingsState) -> Boolean,
    onDeleteProject: (ProjectSummary) -> Unit,
    onContinue: () -> Unit,
    quickSettings: QuickSettingsState,
    onQuickSettingsChange: (QuickSettingsState) -> Unit,
    modifier: Modifier = Modifier,
    checkpoints: List<CheckpointSummary> = emptyList(),
    onSaveCheckpoint: (String?) -> Boolean = { false },
    onListCheckpoints: () -> Boolean = { false },
    onRestoreCheckpoint: (CheckpointSummary) -> Boolean = { false },
) {
    var showPatternChooser by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var chosenPattern by remember { mutableStateOf<Pattern?>(null) }
    var showNewProject by remember { mutableStateOf(false) }
    var projectName by remember { mutableStateOf("") }
    var newProjectSettings by remember { mutableStateOf(quickSettings) }
    var projectToDelete by remember { mutableStateOf<ProjectSummary?>(null) }
    var showSaveCheckpoint by remember { mutableStateOf(false) }
    var showCheckpoints by remember { mutableStateOf(false) }
    var checkpointName by remember { mutableStateOf("") }
    var checkpointToRestore by remember { mutableStateOf<CheckpointSummary?>(null) }
    val context = LocalContext.current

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
                    if (selectedPattern != null && selectedProject != null) {
                        stringResource(R.string.selected_project, selectedPattern.name, selectedProject.displayName.orEmpty())
                    } else {
                        stringResource(R.string.no_recent_project)
                    },
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 24.sp),
                )
                StatusPreviewPlaceholder()
                if (selectedPattern != null && selectedProject != null &&
                    savedProgress?.metadata?.projectId == selectedProject.projectId
                ) {
                    LinearProgressIndicator(
                        progress = { progressFraction(savedProgress, selectedPattern) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Button(onClick = onContinue, enabled = selectedProject != null, modifier = Modifier.fillMaxWidth()) {
                    MenuButtonLabel(stringResource(R.string.continue_button))
                }
            }
        }
        if (errorMessage != null && !showPatternChooser && !showCheckpoints && !showSaveCheckpoint) {
            Text(errorMessage, color = MaterialTheme.colorScheme.error)
        }
        if (statusMessage != null && !showPatternChooser) Text(statusMessage)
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
                onClick = {
                    chosenPattern = null
                    showNewProject = false
                    showPatternChooser = true
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                MenuButtonLabel(stringResource(R.string.choose_pattern))
            }
            OutlinedButton(
                onClick = {
                    checkpointName = ""
                    showSaveCheckpoint = true
                },
                enabled = selectedProject != null && selectedPattern != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                MenuButtonLabel(stringResource(R.string.save_progress))
            }
            OutlinedButton(
                onClick = { if (onListCheckpoints()) showCheckpoints = true },
                enabled = selectedProject != null && selectedPattern != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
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

    if (showSaveCheckpoint) {
        AlertDialog(
            onDismissRequest = { showSaveCheckpoint = false },
            title = { Text(stringResource(R.string.save_checkpoint_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.save_checkpoint_description))
                    OutlinedTextField(
                        value = checkpointName,
                        onValueChange = { checkpointName = it },
                        label = { Text(stringResource(R.string.checkpoint_optional_name)) },
                        singleLine = true,
                    )
                    if (errorMessage != null) Text(errorMessage, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (onSaveCheckpoint(checkpointName.trim().ifEmpty { null })) showSaveCheckpoint = false
                }) { Text(stringResource(R.string.save_checkpoint_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showSaveCheckpoint = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (showCheckpoints) {
        ModalBottomSheet(onDismissRequest = { showCheckpoints = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.checkpoint_list_title), style = MaterialTheme.typography.titleLarge)
                if (checkpoints.isEmpty()) Text(stringResource(R.string.no_checkpoints))
                checkpoints.sortedByDescending { it.createdAtMillis }.forEach { checkpoint ->
                    val date = checkpoint.createdAtMillis?.let {
                        val value = java.util.Date(it)
                        context.getString(
                            R.string.checkpoint_date_time,
                            android.text.format.DateFormat.getDateFormat(context).format(value),
                            android.text.format.DateFormat.getTimeFormat(context).format(value),
                        )
                    } ?: stringResource(R.string.checkpoint_unknown_date)
                    val kind = when (checkpoint.checkpointKind) {
                        CheckpointKind.MANUAL -> stringResource(R.string.manual_checkpoint)
                        CheckpointKind.RECOVERY -> stringResource(R.string.recovery_checkpoint)
                        CheckpointKind.AUTOSAVE_MILESTONE -> stringResource(R.string.autosave_checkpoint)
                        null -> stringResource(R.string.unknown_checkpoint)
                    }
                    val name = checkpoint.displayName?.takeIf { it.isNotBlank() }
                    val label = if (name == null) "$kind - $date" else "$kind - $date - $name"
                    OutlinedButton(
                        onClick = { checkpointToRestore = checkpoint },
                        modifier = Modifier.fillMaxWidth(),
                    ) { MenuButtonLabel(label) }
                }
                if (errorMessage != null) Text(errorMessage, color = MaterialTheme.colorScheme.error)
            }
        }
    }
    checkpointToRestore?.let { checkpoint ->
        AlertDialog(
            onDismissRequest = { checkpointToRestore = null },
            title = { Text(stringResource(R.string.restore_checkpoint_title)) },
            text = { Text(stringResource(R.string.restore_checkpoint_confirmation)) },
            confirmButton = {
                TextButton(onClick = {
                    if (onRestoreCheckpoint(checkpoint)) showCheckpoints = false
                    checkpointToRestore = null
                }) { Text(stringResource(R.string.restore_checkpoint_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { checkpointToRestore = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (showPatternChooser) {
        ModalBottomSheet(onDismissRequest = { showPatternChooser = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val pattern = chosenPattern
                if (pattern == null) {
                    Text(stringResource(R.string.choose_pattern), style = MaterialTheme.typography.titleLarge)
                    patterns.forEach { choice ->
                        Button(onClick = { chosenPattern = choice }, modifier = Modifier.fillMaxWidth()) {
                            MenuButtonLabel(choice.name)
                        }
                    }
                } else if (showNewProject) {
                    Text(stringResource(R.string.new_project_for_pattern, pattern.name), style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(
                        value = projectName,
                        onValueChange = { projectName = it },
                        label = { Text(stringResource(R.string.project_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(stringResource(R.string.gameplay_mode_title))
                    Text(stringResource(R.string.gameplay_mode_choice_hint))
                    Column(Modifier.selectableGroup()) {
                        listOf(
                            GameplayMode.SPLIT_SCREEN_EMOJI_KEY to R.string.gameplay_mode_option,
                            GameplayMode.FREEFORM to R.string.freeform_policy,
                        ).forEach { (mode, label) ->
                            Row(
                                modifier = Modifier.fillMaxWidth().selectable(
                                    selected = newProjectSettings.gameplayMode == mode,
                                    role = Role.RadioButton,
                                    onClick = { newProjectSettings = newProjectSettings.copy(gameplayMode = mode) },
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = newProjectSettings.gameplayMode == mode, onClick = null)
                                Text(stringResource(label))
                            }
                        }
                    }
                    Text(stringResource(R.string.acceptance_policy_title))
                    Column(Modifier.selectableGroup()) {
                        listOf(
                            StitchAcceptancePolicy.STRICT_ASSIST to R.string.strict_assist_policy,
                            StitchAcceptancePolicy.FREEFORM to R.string.freeform_policy,
                        ).forEach { (policy, label) ->
                            Row(
                                modifier = Modifier.fillMaxWidth().selectable(
                                    selected = newProjectSettings.acceptancePolicy == policy,
                                    role = Role.RadioButton,
                                    onClick = { newProjectSettings = newProjectSettings.copy(acceptancePolicy = policy) },
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = newProjectSettings.acceptancePolicy == policy, onClick = null)
                                Text(stringResource(label))
                            }
                        }
                    }
                    Button(
                        onClick = {
                            if (onCreateProject(pattern, projectName.trim(), newProjectSettings)) {
                                showPatternChooser = false
                            }
                        },
                        enabled = projectName.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        MenuButtonLabel(stringResource(R.string.start_project))
                    }
                    OutlinedButton(onClick = { showNewProject = false }, modifier = Modifier.fillMaxWidth()) {
                        MenuButtonLabel(stringResource(R.string.back_to_projects))
                    }
                } else {
                    Text(stringResource(R.string.projects_for_pattern, pattern.name), style = MaterialTheme.typography.titleLarge)
                    val matchingProjects = projects.filter {
                        it.patternId == pattern.id && it.patternRevision == pattern.revision
                    }
                    if (matchingProjects.isEmpty()) Text(stringResource(R.string.no_projects_for_pattern))
                    matchingProjects.forEach { project ->
                        val name = project.displayName ?: stringResource(R.string.unnamed_project)
                        val projectLabel = if (matchingProjects.count { it.displayName == project.displayName } > 1) {
                            stringResource(R.string.project_name_with_id, name, project.projectId)
                        } else {
                            name
                        }
                        Button(
                            onClick = { if (onOpenProject(project)) showPatternChooser = false },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            MenuButtonLabel(projectLabel)
                        }
                        OutlinedButton(
                            onClick = { projectToDelete = project },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            MenuButtonLabel(stringResource(R.string.delete_named_project, projectLabel))
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            projectName = ""
                            newProjectSettings = quickSettings
                            showNewProject = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        MenuButtonLabel(stringResource(R.string.new_project))
                    }
                    OutlinedButton(onClick = { chosenPattern = null }, modifier = Modifier.fillMaxWidth()) {
                        MenuButtonLabel(stringResource(R.string.back_to_patterns))
                    }
                }
                if (errorMessage != null) Text(errorMessage, color = MaterialTheme.colorScheme.error)
                if (statusMessage != null) Text(statusMessage)
            }
        }
    }
    projectToDelete?.let { project ->
        val name = project.displayName ?: stringResource(R.string.unnamed_project)
        val duplicates = projects.count {
            it.patternId == project.patternId && it.patternRevision == project.patternRevision &&
                it.displayName == project.displayName
        } > 1
        val projectLabel = if (duplicates) stringResource(R.string.project_name_with_id, name, project.projectId) else name
        AlertDialog(
            onDismissRequest = { projectToDelete = null },
            title = { Text(stringResource(R.string.delete_project_title)) },
            text = { Text(stringResource(R.string.delete_project_confirmation, projectLabel)) },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteProject(project)
                    projectToDelete = null
                }) { Text(stringResource(R.string.delete_project_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { projectToDelete = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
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
