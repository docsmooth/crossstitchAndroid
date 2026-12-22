package com.docsmooth.thumbstitch.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.docsmooth.thumbstitch.persistence.SavedProgress

internal class EditorSaveSession(val initialState: SavedProgress) {
    var state by mutableStateOf(initialState)
    var saveFailure by mutableStateOf<Exception?>(null)
    var checkpointFailure by mutableStateOf<String?>(null)
    var recoveryWarning by mutableStateOf(initialState.metadata.recoveryWarning)
    var leaveAfterSave = false
}
