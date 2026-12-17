package com.docsmooth.thumbstitch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.docsmooth.thumbstitch.domain.PatternColor

/**
 * Color legend with emojis displayed inline with color names.
 * Uses SHA256 of the pattern to seed emoji randomization for consistency.
 */
@Composable
fun EmojiColorLegend(
    colors: List<PatternColor>,
    showFabric: Boolean,
    patternSha256: String,
    modifier: Modifier = Modifier,
) {
    val fabricEmoji = EmojiRandomizer.randomEmojiForPattern(patternSha256)
    
    LazyColumn(
        modifier = modifier.fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        if (showFabric) {
            item(key = "fabric") {
                EmojiLegendItem(emoji = fabricEmoji, label = "Fabric")
            }
        }
        items(colors, key = { it.id }) { color ->
            val emoji = EmojiRandomizer.randomEmojiForColor(color.id, color.id.toInt())
            EmojiLegendItem(
                emoji = emoji,
                label = color.name,
                colorDot = Color(color.argb),
            )
        }
    }
}

@Composable
private fun EmojiLegendItem(
    emoji: String,
    label: String,
    colorDot: Color? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(emoji, style = MaterialTheme.typography.headlineMedium)
        if (colorDot != null) {
            Box(
                modifier = Modifier
                    .background(colorDot, shape = MaterialTheme.shapes.small)
                    .padding(4.dp)
            )
        }
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}
