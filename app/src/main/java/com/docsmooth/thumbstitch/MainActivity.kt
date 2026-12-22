package com.docsmooth.thumbstitch

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.persistence.BuiltInPatterns
import com.docsmooth.thumbstitch.persistence.CheckpointSummary
import com.docsmooth.thumbstitch.persistence.InvalidProgressException
import com.docsmooth.thumbstitch.persistence.LocalProgressRepository
import com.docsmooth.thumbstitch.persistence.ProjectProgressRepository
import com.docsmooth.thumbstitch.persistence.ProjectSummary
import com.docsmooth.thumbstitch.persistence.SavedProgress
import com.docsmooth.thumbstitch.ui.EditorSaveSession
import com.docsmooth.thumbstitch.ui.LaunchScreen
import com.docsmooth.thumbstitch.ui.PatternScreen
import com.docsmooth.thumbstitch.ui.QuickSettingsState
import com.docsmooth.thumbstitch.ui.ThumbStitchTheme
import com.docsmooth.thumbstitch.ui.withSettings
import java.io.IOException

internal data class OpenProjectSession(val project: ProjectSummary, val editor: EditorSaveSession)

internal class ProjectEditorViewModel : ViewModel() {
    var active by mutableStateOf<OpenProjectSession?>(null)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val editorModel = ViewModelProvider(this)[ProjectEditorViewModel::class.java]
        setContent {
            ThumbStitchTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val context = LocalContext.current
                    val resources = LocalResources.current
                    val patterns = remember(context) {
                        val loader = BuiltInPatterns(context.assets)
                        listOf(loader.loadHeart(), loader.loadSmallCow(), loader.loadLargeCow())
                    }
                    val repository = remember(context) { LocalProgressRepository(context.filesDir) }
                    var projects by remember { mutableStateOf<List<ProjectSummary>>(emptyList()) }
                    var selectedProjectId by remember { mutableStateOf<String?>(null) }
                    var savedProgress by remember { mutableStateOf<SavedProgress?>(null) }
                    var quickSettings by remember { mutableStateOf(QuickSettingsState()) }
                    var menuError by remember { mutableStateOf<String?>(null) }
                    var menuStatus by remember { mutableStateOf<String?>(null) }
                    var checkpoints by remember { mutableStateOf<List<CheckpointSummary>>(emptyList()) }
                    val selectedProject = projects.firstOrNull { it.projectId == selectedProjectId }
                    val selectedPattern = selectedProject?.let { project ->
                        patterns.firstOrNull { it.id == project.patternId && it.revision == project.patternRevision }
                    }

                    fun refreshProjects() {
                        try {
                            val listing = repository.inspectProjects()
                            projects = listing.projects
                            val oldSelection = context.getSharedPreferences("project_menu", MODE_PRIVATE)
                                .getString("last_project_id", null)
                            selectedProjectId = repository.lastOpenedProjectId(oldSelection)
                            menuError = if (listing.errors.isNotEmpty()) {
                                resources.getString(R.string.project_menu_error, listing.errors.first().message.orEmpty())
                            } else if (selectedProjectId != null && projects.none { it.projectId == selectedProjectId }) {
                                resources.getString(R.string.last_project_unavailable)
                            } else if (projects.any { project ->
                                    project.projectId == selectedProjectId &&
                                        patterns.none { it.id == project.patternId && it.revision == project.patternRevision }
                                }
                            ) {
                                resources.getString(R.string.project_pattern_unavailable)
                            } else null
                        } catch (e: InvalidProgressException) {
                            menuError = context.getString(R.string.project_menu_error, e.message.orEmpty())
                        } catch (e: IOException) {
                            menuError = context.getString(R.string.project_menu_error, e.message.orEmpty())
                        } catch (e: SecurityException) {
                            menuError = context.getString(R.string.project_menu_error, e.message.orEmpty())
                        }
                    }

                    fun openProject(project: ProjectSummary): Boolean {
                        menuStatus = null
                        val pattern = patterns.firstOrNull {
                            it.id == project.patternId && it.revision == project.patternRevision
                        }
                        if (pattern == null) {
                            menuError = context.getString(R.string.project_pattern_unavailable)
                            return false
                        }
                        try {
                            val state = repository.openProject(project.projectId, pattern)
                            savedProgress = state
                            selectedProjectId = project.projectId
                            menuError = null
                            menuStatus = null
                            editorModel.active = OpenProjectSession(project, EditorSaveSession(state))
                            return true
                        } catch (e: InvalidProgressException) {
                            menuError = context.getString(R.string.project_menu_error, e.message.orEmpty())
                        } catch (e: IOException) {
                            menuError = context.getString(R.string.project_menu_error, e.message.orEmpty())
                        } catch (e: SecurityException) {
                            menuError = context.getString(R.string.project_menu_error, e.message.orEmpty())
                        }
                        return false
                    }

                    fun deleteProject(project: ProjectSummary) {
                        menuStatus = null
                        val pattern = patterns.firstOrNull {
                            it.id == project.patternId && it.revision == project.patternRevision
                        }
                        if (pattern == null) {
                            menuError = context.getString(R.string.project_pattern_unavailable)
                            return
                        }
                        try {
                            repository.deleteProject(project.projectId, pattern)
                            projects = projects.filterNot { it.projectId == project.projectId }
                            if (selectedProjectId == project.projectId) {
                                selectedProjectId = null
                                savedProgress = null
                            }
                            menuError = null
                            menuStatus = context.getString(
                                R.string.project_deleted,
                                project.displayName ?: context.getString(R.string.unnamed_project),
                            )
                        } catch (e: InvalidProgressException) {
                            menuError = context.getString(R.string.project_delete_error, e.message.orEmpty())
                        } catch (e: IOException) {
                            menuError = context.getString(R.string.project_delete_error, e.message.orEmpty())
                        } catch (e: SecurityException) {
                            menuError = context.getString(R.string.project_delete_error, e.message.orEmpty())
                        }
                    }

                    fun checkpointAction(restore: Boolean = false, action: () -> Unit): Boolean {
                        menuError = null
                        menuStatus = null
                        return try {
                            action()
                            true
                        } catch (e: InvalidProgressException) {
                            menuError = context.getString(
                                if (restore) R.string.checkpoint_restore_error else R.string.checkpoint_error,
                                e.message.orEmpty(),
                            )
                            false
                        } catch (e: IOException) {
                            menuError = context.getString(
                                if (restore) R.string.checkpoint_restore_error else R.string.checkpoint_error,
                                e.message.orEmpty(),
                            )
                            false
                        } catch (e: SecurityException) {
                            menuError = context.getString(
                                if (restore) R.string.checkpoint_restore_error else R.string.checkpoint_error,
                                e.message.orEmpty(),
                            )
                            false
                        }
                    }

                    LaunchedEffect(repository) { refreshProjects() }

                    val activeEditor = editorModel.active
                    if (activeEditor != null) {
                        val projectId = activeEditor.project.projectId
                        val projectRepository = remember(repository, projectId) {
                            ProjectProgressRepository(repository, projectId)
                        }
                        PatternScreen(
                            pattern = activeEditor.editor.initialState.progress.pattern,
                            repository = projectRepository,
                            initialState = activeEditor.editor.initialState,
                            editorSession = activeEditor.editor,
                            quickSettingsState = quickSettings,
                            onQuickSettingsChange = { quickSettings = it },
                            onSaveCheckpoint = { snapshot ->
                                repository.createCheckpoint(projectId, null, snapshot)
                            },
                            onLeaveAfterCheckpoint = {
                                savedProgress = null
                                menuError = null
                                menuStatus = resources.getString(R.string.checkpoint_saved)
                                editorModel.active = null
                                refreshProjects()
                            },
                            onBackToMain = {
                                savedProgress = it
                                editorModel.active = null
                                refreshProjects()
                            },
                        )
                    } else {
                        LaunchScreen(
                            patterns = patterns,
                            selectedPattern = selectedPattern,
                            selectedProject = selectedProject,
                            projects = projects,
                            savedProgress = savedProgress,
                            errorMessage = menuError,
                            statusMessage = menuStatus,
                            onOpenProject = ::openProject,
                            onCreateProject = { pattern, name, settings ->
                                menuStatus = null
                                try {
                                    val usedColors = pattern.usedColorIndices()
                                    val selectedColor = pattern.palette.firstOrNull { it.id.toInt() in usedColors }?.id
                                    val initial = SavedProgress(PatternProgress(pattern), selectedColor).withSettings(settings)
                                    val project = repository.createProject(pattern, name, initial)
                                    projects = projects + project
                                    openProject(project)
                                } catch (e: InvalidProgressException) {
                                    menuError = context.getString(R.string.project_menu_error, e.message.orEmpty())
                                    false
                                } catch (e: IOException) {
                                    menuError = context.getString(R.string.project_menu_error, e.message.orEmpty())
                                    false
                                } catch (e: SecurityException) {
                                    menuError = context.getString(R.string.project_menu_error, e.message.orEmpty())
                                    false
                                }
                            },
                            onDeleteProject = ::deleteProject,
                            onContinue = { selectedProject?.let(::openProject) },
                            quickSettings = quickSettings,
                            onQuickSettingsChange = { quickSettings = it },
                            checkpoints = checkpoints,
                            onSaveCheckpoint = { name ->
                                checkpointAction {
                                    val project = requireNotNull(selectedProject)
                                    val pattern = requireNotNull(selectedPattern)
                                    val state = savedProgress?.takeIf { it.metadata.projectId == project.projectId }
                                        ?: repository.loadProject(project.projectId, pattern)
                                    repository.createCheckpoint(project.projectId, name, state)
                                    menuStatus = context.getString(R.string.checkpoint_saved)
                                }
                            },
                            onListCheckpoints = {
                                checkpointAction {
                                    val project = requireNotNull(selectedProject)
                                    checkpoints = repository.listCheckpoints(project.projectId)
                                }
                            },
                            onRestoreCheckpoint = { checkpoint ->
                                checkpointAction(restore = true) {
                                    val project = requireNotNull(selectedProject)
                                    val pattern = requireNotNull(selectedPattern)
                                    if (checkpoint.projectId != project.projectId ||
                                        checkpoint.patternId != pattern.id ||
                                        checkpoint.patternRevision != pattern.revision
                                    ) throw InvalidProgressException("Checkpoint does not match the selected project")
                                    val current = savedProgress?.takeIf { it.metadata.projectId == project.projectId }
                                    val (restored, _) = repository.restoreCheckpoint(
                                        project.projectId, checkpoint.checkpointId, pattern, current,
                                    )
                                    savedProgress = restored
                                    menuStatus = context.getString(R.string.checkpoint_restored)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
