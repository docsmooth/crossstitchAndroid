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

    fun patternSeed(patternId: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(patternId.toByteArray())
            .joinToString("") { "%02x".format(it) }

    fun gameplayKey(patternId: String, colorIndices: Set<Int>): Map<Int, String> {
        val seed = patternSeed(patternId)
        val choices = EMOJIS.distinct()
        val used = mutableSetOf<String>()
        return colorIndices.filter { it != 0 }.sorted().associateWith { index ->
            val first = choices.indexOf(getEmojiForColor(index, seed))
            val available = choices.indices
                .asSequence()
                .map { choices[(first + it) % choices.size] }
                .firstOrNull { it !in used }
            val emoji = available ?: run {
                val base = choices[first]
                var suffix = 2
                while ("$base$suffix" in used) suffix++
                "$base$suffix"
            }
            used.add(emoji)
            emoji
        }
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
