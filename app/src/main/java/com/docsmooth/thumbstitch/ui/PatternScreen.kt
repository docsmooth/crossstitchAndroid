package com.docsmooth.thumbstitch.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.persistence.BuiltInPatterns
import com.docsmooth.thumbstitch.rendering.PatternGrid

@Composable
fun PatternScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val progress = remember(context) {
        PatternProgress(BuiltInPatterns(context.assets).loadHeart())
    }
    PatternGrid(progress = progress, modifier = modifier.fillMaxSize())
}
