package com.docsmooth.thumbstitch.ui

enum class GameplayMode {
    FREEFORM,
    SPLIT_SCREEN_EMOJI_KEY,
}

internal val splitScreenHeightRange = 0.3f..0.7f

data class SplitScreenConfig(
    val patternViewHeight: Float = 0.4f,
) {
    init {
        require(patternViewHeight in splitScreenHeightRange) {
            "Pattern view height must be between 30% and 70% of screen (got $patternViewHeight)"
        }
    }
}
