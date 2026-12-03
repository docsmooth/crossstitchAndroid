package com.docsmooth.thumbstitch.persistence

import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternProgress

data class SavedProgress(val progress: PatternProgress, val selectedColorId: String?)

interface ProgressRepository {
    fun load(pattern: Pattern): SavedProgress?
    fun save(state: SavedProgress)
}

fun ProgressRepository.saveIfChanged(previous: SavedProgress, updated: SavedProgress) {
    if (previous.progress !== updated.progress || previous.selectedColorId != updated.selectedColorId) {
        save(updated)
    }
}

class InvalidProgressException(message: String, cause: Throwable? = null) : Exception(message, cause)
