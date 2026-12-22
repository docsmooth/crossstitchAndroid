package com.docsmooth.thumbstitch.persistence

import com.docsmooth.thumbstitch.domain.Pattern

class ProjectProgressRepository(
    private val projects: ProjectRepository,
    private val projectId: String,
) : ProgressRepository {
    override fun load(pattern: Pattern): SavedProgress = projects.loadProject(projectId, pattern)

    override fun save(state: SavedProgress) {
        saveSnapshot(state)
    }

    override fun saveSnapshot(state: SavedProgress): SavedProgress = projects.saveProject(projectId, state)

    override fun replaceUnvalidated(state: SavedProgress, confirmation: SaveReplacementConfirmation) {
        projects.replaceUnvalidatedProject(projectId, state, confirmation)
    }
}
