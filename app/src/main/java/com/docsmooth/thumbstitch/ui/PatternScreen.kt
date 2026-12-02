package com.docsmooth.thumbstitch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.StrokeRecognitionResult
import com.docsmooth.thumbstitch.persistence.BuiltInPatterns
import com.docsmooth.thumbstitch.rendering.PatternGrid

@Composable
fun PatternScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var progress by remember(context) {
        mutableStateOf(PatternProgress(BuiltInPatterns(context.assets).loadSmallCow()))
    }
    var selectedColorId by remember(progress.pattern) {
        // Find the first color that appears in the pattern
        val usedColorIds = mutableSetOf<String>()
        progress.pattern.rows.forEach { row ->
            row.forEachRun { _, _, colorIndex ->
                if (colorIndex != 0) {
                    usedColorIds.add(colorIndex.toString())
                }
            }
        }
        mutableStateOf(usedColorIds.firstOrNull() ?: "")
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Color palette selector
        ColorPalette(
            pattern = progress.pattern,
            selectedColorId = selectedColorId,
            onColorSelected = { selectedColorId = it },
            modifier = Modifier
                .fillMaxSize(1f)
                .weight(0.1f)
                .background(Color(0xFFEEEEEE))
                .padding(8.dp)
        )

        // Pattern grid
        PatternGrid(
            progress = progress,
            modifier = Modifier
                .fillMaxSize()
                .weight(0.9f),
            onStrokeResult = { result ->
                if (result is StrokeRecognitionResult.Accepted) {
                    progress = progress.withStitch(result.position, result.connection)
                }
            },
        )
    }
}

@Composable
fun ColorPalette(
    pattern: com.docsmooth.thumbstitch.domain.Pattern,
    selectedColorId: String,
    onColorSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val usedColorIds = remember(pattern) {
        val ids = mutableSetOf<String>()
        pattern.rows.forEach { row ->
            row.forEachRun { _, _, colorIndex ->
                if (colorIndex != 0) {
                    ids.add(colorIndex.toString())
                }
            }
        }
        // Add empty color (canvas) for consistency
        ids.add("0")
        ids.sorted()
    }

    val colorMap = remember(pattern) {
        (listOf(Color(0xFFF4EDE0)) + pattern.palette.map { Color(it.argb) })
            .mapIndexed { index, color -> (if (index == 0) "0" else index.toString()) to color }
            .toMap()
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        usedColorIds.forEach { colorId ->
            val color = colorMap[colorId] ?: Color.Gray
            val colorLabel = if (colorId == "0") "empty" else {
                pattern.palette.find { it.id == colorId }?.name ?: "unknown"
            }

            ThreadSpool(
                colorId = colorId,
                color = color,
                label = colorLabel,
                isSelected = selectedColorId == colorId,
                onClick = { onColorSelected(colorId) },
            )
        }
    }
}

/**
 * Renders a thread spool representation for a single color.
 * Currently displays a simple circular swatch, but can be extended to show
 * actual thread spool imagery or other visual representations.
 */
@Composable
fun ThreadSpool(
    colorId: String,
    color: Color,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.size(44.dp),
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        ColorSwatch(
            color = color,
            isSelected = isSelected,
            modifier = modifier,
        )
    }
}

/**
 * A simple circular color indicator. This component focuses solely on
 * visual representation of a color swatch.
 */
@Composable
fun ColorSwatch(
    color: Color,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
) {
    val borderModifier = if (isSelected) {
        modifier.border(3.dp, Color.Black, CircleShape)
    } else {
        modifier.border(1.dp, Color.Gray, CircleShape)
    }

    androidx.compose.material3.Surface(
        shape = CircleShape,
        modifier = borderModifier,
        color = color,
    ) {}
}
