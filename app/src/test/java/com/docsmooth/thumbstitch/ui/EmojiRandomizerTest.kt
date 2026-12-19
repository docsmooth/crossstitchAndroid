package com.docsmooth.thumbstitch.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmojiRandomizerTest {
    @Test
    fun gameplayKeyResolvesExistingCollisionsAndIsStableAcrossInputOrder() {
        val patternId = "grandma-cow-003"
        val seed = EmojiRandomizer.patternSeed(patternId)
        assertEquals(
            EmojiRandomizer.getEmojiForColor(5, seed),
            EmojiRandomizer.getEmojiForColor(7, seed),
        )

        val key = EmojiRandomizer.gameplayKey(patternId, setOf(0, 1, 2, 3, 4, 5, 6, 7))
        assertEquals(key, EmojiRandomizer.gameplayKey(patternId, (7 downTo 0).toSet()))
        assertEquals((1..7).toSet(), key.keys)
        assertEquals(key.size, key.values.toSet().size)
        assertNotEquals(key.getValue(5), key.getValue(7))
    }

    @Test
    fun gameplayKeyRemainsDistinctWhenPaletteExceedsEmojiPool() {
        val colors = (1..256).toSet()
        val key = EmojiRandomizer.gameplayKey("large-palette", colors)
        assertEquals(colors, key.keys)
        assertEquals(colors.size, key.values.toSet().size)
        assertTrue(key.values.any { it.last().isDigit() })
    }
}
