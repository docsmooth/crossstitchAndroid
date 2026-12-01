package com.docsmooth.thumbstitch.rendering

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternColor
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.PatternRow
import com.docsmooth.thumbstitch.domain.StitchCellProgress
import com.docsmooth.thumbstitch.domain.StitchConnection

@Preview(showBackground = true)
@Composable
private fun PatternGridPreview() {
    val pattern = Pattern(
        id = "preview",
        revision = 1,
        name = "Preview",
        width = 3,
        height = 2,
        palette = listOf(
            PatternColor("1", "Red", 0xFFE53935L),
            PatternColor("2", "Blue", 0xFF1565C0L),
        ),
        rows = listOf(
            PatternRow(intArrayOf(1, 3)),
            PatternRow(intArrayOf(0, 1, 2, 2)),
        ),
    )
    val progress = PatternProgress(
        pattern,
        cells = mapOf(
            CellPosition(0, 0) to StitchCellProgress("1", setOf(StitchConnection.SLASH)),
            CellPosition(0, 1) to StitchCellProgress(
                "2",
                setOf(StitchConnection.SLASH, StitchConnection.BACKSLASH, StitchConnection.RIGHT),
            ),
            CellPosition(0, 2) to StitchCellProgress("1", setOf(StitchConnection.LEFT)),
            CellPosition(1, 1) to StitchCellProgress(
                "2",
                setOf(StitchConnection.TOP, StitchConnection.BOTTOM),
            ),
        ),
    )
    PatternGrid(progress, Modifier.size(260.dp))
}
