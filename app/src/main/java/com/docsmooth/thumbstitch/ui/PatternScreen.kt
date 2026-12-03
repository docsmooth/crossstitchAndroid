package com.docsmooth.thumbstitch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.docsmooth.thumbstitch.R
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternColor
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.RemovalResult
import com.docsmooth.thumbstitch.domain.StitchAcceptancePolicy
import com.docsmooth.thumbstitch.domain.StitchValidationPolicy
import com.docsmooth.thumbstitch.domain.StrokeRecognitionResult
import com.docsmooth.thumbstitch.persistence.BuiltInPatterns
import com.docsmooth.thumbstitch.rendering.FabricColor
import com.docsmooth.thumbstitch.rendering.PatternGrid
import kotlinx.coroutines.launch

@Composable
fun PatternScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val pattern = remember(context) { BuiltInPatterns(context.assets).loadSmallCow() }
    PatternEditor(pattern, modifier)
}

@Composable
internal fun PatternEditor(pattern: Pattern, modifier: Modifier = Modifier) {
    val usedIndices = remember(pattern) { pattern.usedColorIndices() }
    val colors = remember(pattern, usedIndices) {
        pattern.palette.filter { it.id.toInt() in usedIndices }
    }
    var selectedColorId by remember(pattern) { mutableStateOf(colors.firstOrNull()?.id) }
    var progress by remember(pattern) { mutableStateOf(PatternProgress(pattern)) }
    var showColors by remember(pattern) { mutableStateOf(false) }
    var removerMode by remember(pattern) { mutableStateOf(false) }
    val validationPolicy = StitchValidationPolicy(StitchAcceptancePolicy.FREEFORM)
    val selectedColor = colors.firstOrNull { it.id == selectedColorId }
    val fabricName = stringResource(R.string.fabric_color)
    val wrongColorMessage = stringResource(R.string.wrong_thread_color)
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHost) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Button(
                onClick = { showColors = true },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                if (removerMode) {
                    Text("✂️", modifier = Modifier.padding(end = 4.dp))
                    Text(stringResource(R.string.stitch_remover_mode))
                } else {
                    ThreadColorSwatch(selectedColor?.let { Color(it.argb) } ?: FabricColor)
                    Text(
                        stringResource(R.string.thread_color_button, selectedColor?.name ?: fabricName),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            PatternGrid(
                progress = progress,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                previewColor = selectedColor?.let { Color(it.argb) } ?: FabricColor,
                recognizerConfig = validationPolicy.geometryConfig(),
                removerMode = removerMode,
                removerConfig = validationPolicy.removerConfig(),
                onStrokeResult = { result ->
                    if (!removerMode && result is StrokeRecognitionResult.Accepted) {
                        val target = pattern.targetColorAt(result.position)
                        if (!validationPolicy.isColorAccepted(selectedColorId, target?.id)) {
                            scope.launch { snackbarHost.showSnackbar(wrongColorMessage) }
                        } else {
                            progress = progress.withStitch(result.position, result.connection, selectedColorId)
                        }
                    }
                },
                onRemovalResult = { result ->
                    if (result is RemovalResult.Removed) {
                        progress = progress.removeConnection(result.position, result.connection, result.colorId)
                    }
                },
            )
        }
    }

    if (showColors) {
        ColorDrawer(
            colors = colors,
            showFabric = 0 in usedIndices,
            selectedColorId = selectedColorId,
            removerMode = removerMode,
            onSelect = {
                selectedColorId = it
                removerMode = false
                showColors = false
            },
            onRemoverToggle = {
                removerMode = !removerMode
                showColors = false
            },
            onDismiss = { showColors = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColorDrawer(
    colors: List<PatternColor>,
    showFabric: Boolean,
    selectedColorId: String?,
    removerMode: Boolean,
    onSelect: (String?) -> Unit,
    onRemoverToggle: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            stringResource(R.string.thread_colors_title),
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        LazyColumn(Modifier.heightIn(max = 480.dp).selectableGroup()) {
            if (showFabric) {
                item(key = "fabric") {
                    ColorOption(
                        name = stringResource(R.string.fabric_color),
                        color = FabricColor,
                        selected = selectedColorId == null && !removerMode,
                        onClick = { onSelect(null) },
                    )
                }
            }
            items(colors, key = { it.id }) { color ->
                ColorOption(
                    name = color.name,
                    color = Color(color.argb),
                    selected = selectedColorId == color.id && !removerMode,
                    onClick = { onSelect(color.id) },
                )
            }
            item(key = "remover") {
                RemoverOption(
                    selected = removerMode,
                    onClick = onRemoverToggle,
                )
            }
        }
    }
}

@Composable
private fun ColorOption(name: String, color: Color, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ThreadColorSwatch(color)
        Text(name, Modifier.weight(1f))
        if (selected) Text(stringResource(R.string.selected_color))
    }
}

@Composable
private fun RemoverOption(selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier.size(32.dp)
                .background(Color.LightGray, CircleShape)
                .border(1.dp, Color.DarkGray, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (selected) "✂️" else "🚫", modifier = Modifier.padding(0.dp))
        }
        Text(stringResource(R.string.stitch_remover), Modifier.weight(1f))
        if (selected) Text(stringResource(R.string.selected_color))
    }
}

@Composable
private fun ThreadColorSwatch(color: Color) {
    Box(
        Modifier.size(32.dp)
            .background(color, CircleShape)
            .border(1.dp, Color.DarkGray, CircleShape),
    )
}
