package com.docsmooth.thumbstitch.persistence

import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.StitchAcceptancePolicy
import com.docsmooth.thumbstitch.domain.ProjectSettings
import com.docsmooth.thumbstitch.domain.CheckpointKind

data class SaveMetadata(
    val projectId: String? = null,
    val checkpointId: String? = null,
    val displayName: String? = null,
    val createdAtMillis: Long? = null,
    val updatedAtMillis: Long? = null,
    val recoveryWarning: String? = null,
) {
    companion object {
        val UNKNOWN = SaveMetadata()
    }
}

data class SavedProgress(
    val progress: PatternProgress,
    val selectedColorId: String?,
    val metadata: SaveMetadata = SaveMetadata.UNKNOWN,
    val acceptancePolicy: StitchAcceptancePolicy? = null,
    val gameplayMode: String? = null,
    val settings: ProjectSettings? = null,
    val saveSequence: Long? = null,
    val checkpointKind: CheckpointKind? = null,
)

internal val SavedProgress.recordedGameplayMode: String?
    get() = settings?.gameplayMode?.name ?: gameplayMode

data class ProjectSummary(
    val projectId: String,
    val patternId: String,
    val patternRevision: Int,
    val displayName: String?,
    val createdAtMillis: Long?,
    val updatedAtMillis: Long?,
)

data class CheckpointSummary(
    val checkpointId: String,
    val projectId: String,
    val patternId: String,
    val patternRevision: Int,
    val displayName: String?,
    val createdAtMillis: Long?,
    val checkpointKind: CheckpointKind?,
)

interface ProgressRepository {
    fun load(pattern: Pattern): SavedProgress?
    fun save(state: SavedProgress)
    fun saveSnapshot(state: SavedProgress): SavedProgress {
        save(state)
        return state
    }
    fun replaceUnvalidated(state: SavedProgress, confirmation: SaveReplacementConfirmation)
}

interface ProjectRepository {
    fun listProjects(): List<ProjectSummary>
    fun createProject(pattern: Pattern, displayName: String?, state: SavedProgress): ProjectSummary
    fun loadProject(projectId: String, pattern: Pattern): SavedProgress
    fun saveProject(projectId: String, state: SavedProgress): SavedProgress
    fun deleteProject(projectId: String, pattern: Pattern)
    fun replaceUnvalidatedProject(
        projectId: String,
        state: SavedProgress,
        confirmation: SaveReplacementConfirmation,
    ): ProjectSummary
    fun listCheckpoints(projectId: String): List<CheckpointSummary>
    fun createCheckpoint(
        projectId: String,
        displayName: String?,
        state: SavedProgress,
        kind: CheckpointKind = CheckpointKind.MANUAL,
    ): CheckpointSummary
    fun restoreCheckpoint(
        projectId: String,
        checkpointId: String,
        pattern: Pattern,
        currentState: SavedProgress? = null,
    ): Pair<SavedProgress, CheckpointSummary>
}

fun ProgressRepository.saveIfChanged(previous: SavedProgress, updated: SavedProgress): SavedProgress {
    if (previous.progress !== updated.progress ||
        previous.selectedColorId != updated.selectedColorId ||
        previous.metadata != updated.metadata ||
        previous.acceptancePolicy != updated.acceptancePolicy ||
        previous.gameplayMode != updated.gameplayMode ||
        previous.settings != updated.settings ||
        previous.saveSequence != updated.saveSequence ||
        previous.checkpointKind != updated.checkpointKind
    ) {
        return saveSnapshot(updated)
    }
    return previous
}

open class InvalidProgressException(message: String, cause: Throwable? = null) : Exception(message, cause)

class SaveReplacementConfirmation internal constructor(
    internal val targetPath: String,
    internal val originals: Map<String, ByteArray>,
)

class UnvalidatedSaveException internal constructor(
    val confirmation: SaveReplacementConfirmation,
    cause: Throwable,
) : InvalidProgressException("Existing save cannot be validated; explicit confirmation is required: ${cause.message}", cause)
