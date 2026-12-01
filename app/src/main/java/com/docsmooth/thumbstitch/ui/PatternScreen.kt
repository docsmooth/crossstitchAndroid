package com.docsmooth.thumbstitch.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.StitchCellProgress
import com.docsmooth.thumbstitch.domain.StrokeRecognitionResult
import com.docsmooth.thumbstitch.persistence.BuiltInPatterns
import com.docsmooth.thumbstitch.rendering.PatternGrid

@Composable
fun PatternScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var progress by remember(context) {
        mutableStateOf(PatternProgress(BuiltInPatterns(context.assets).loadHeart()))
    }
    PatternGrid(
        progress = progress,
        modifier = modifier.fillMaxSize(),
        onStrokeResult = { result ->
            if (result is StrokeRecognitionResult.Accepted) {
                val color = progress.pattern.targetColorAt(result.position) ?: return@PatternGrid
                val existing = progress.cellAt(result.position)
                if (existing == null || existing.colorId == color.id) {
                    val connections = (existing?.connections ?: emptySet()) + result.connection
                    progress = progress.withCell(result.position, StitchCellProgress(color.id, connections))
                }
            }
        },
    )
}
