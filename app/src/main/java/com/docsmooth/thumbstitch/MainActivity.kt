package com.docsmooth.thumbstitch

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.persistence.BuiltInPatterns
import com.docsmooth.thumbstitch.persistence.LocalProgressRepository
import com.docsmooth.thumbstitch.persistence.SavedProgress
import com.docsmooth.thumbstitch.ui.LaunchScreen
import com.docsmooth.thumbstitch.ui.PatternScreen
import com.docsmooth.thumbstitch.ui.QuickSettingsState
import com.docsmooth.thumbstitch.ui.ThumbStitchTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ThumbStitchTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val context = LocalContext.current
                    val patterns = remember(context) {
                        val loader = BuiltInPatterns(context.assets)
                        listOf(loader.loadHeart(), loader.loadSmallCow(), loader.loadLargeCow())
                    }
                    val repository = remember(context) { LocalProgressRepository(context.filesDir) }
                    var selectedPattern by remember(patterns) { mutableStateOf(patterns.first()) }
                    var savedProgress by remember { mutableStateOf<SavedProgress?>(null) }
                    var showEditor by remember { mutableStateOf(false) }
                    var quickSettings by remember { mutableStateOf(QuickSettingsState()) }

                    if (showEditor) {
                        PatternScreen(
                            pattern = selectedPattern,
                            repository = repository,
                            initialState = savedProgress,
                            quickSettingsState = quickSettings,
                            onQuickSettingsChange = { quickSettings = it },
                            onBackToMain = {
                                savedProgress = it
                                showEditor = false
                            },
                        )
                    } else {
                        LaunchScreen(
                            patterns = patterns,
                            selectedPattern = selectedPattern,
                            savedProgress = savedProgress,
                            onPatternSelected = {
                                selectedPattern = it
                                savedProgress = null
                            },
                            onContinue = { showEditor = true },
                            onSave = {
                                savedProgress?.let(repository::save)
                            },
                            onLoad = {
                                savedProgress = repository.load(selectedPattern)
                            },
                            quickSettings = quickSettings,
                            onQuickSettingsChange = { quickSettings = it },
                        )
                    }
                }
            }
        }
    }
}
