package com.docsmooth.thumbstitch.ui

import java.security.MessageDigest

object EmojiRandomizer {
    private val EMOJIS = listOf(
        "🌸", "🌺", "🌻", "🌼", "🌷", "🌹", "🥀", "🏵️",
        "🎨", "🎭", "🎪", "🎨", "🎯", "🎲", "🧩", "✨",
        "⭐", "🌟", "💫", "🔆", "🌠", "⚡", "🔥", "🧊",
        "🍎", "🍊", "🍋", "🍌", "🍉", "🍓", "🫐", "🍒",
        "🧿", "💎", "🔮", "🪞", "🎁", "🎀", "🎀", "✨"
    )

    fun randomEmojiForPattern(patternSha256: String): String {
        val bytes = patternSha256.toByteArray()
        val value = bytes.fold(0L) { acc, byte ->
            ((acc shl 8) or (byte.toLong() and 0xFFL)) and Long.MAX_VALUE
        }
        return EMOJIS[(value % EMOJIS.size).toInt()]
    }

    fun getEmojiForColor(colorIndex: Int, patternSha256: String): String {
        // Seed with pattern SHA256 and color index for deterministic randomization per pattern
        val combined = "$patternSha256:$colorIndex"
        val digest = MessageDigest.getInstance("SHA-256")
        val hashBytes = digest.digest(combined.toByteArray())
        val value = hashBytes.fold(0L) { acc, byte ->
            ((acc shl 8) or (byte.toLong() and 0xFFL)) and Long.MAX_VALUE
        }
        return EMOJIS[(value % EMOJIS.size).toInt()]
    }

    fun randomEmojiForColor(colorValue: String, colorIndex: Int): String {
        // Seed with color value and index for deterministic randomization
        val combined = "$colorValue:$colorIndex"
        val digest = MessageDigest.getInstance("SHA-256")
        val hashBytes = digest.digest(combined.toByteArray())
        val value = hashBytes.fold(0L) { acc, byte ->
            ((acc shl 8) or (byte.toLong() and 0xFFL)) and Long.MAX_VALUE
        }
        return EMOJIS[(value % EMOJIS.size).toInt()]
    }
}
