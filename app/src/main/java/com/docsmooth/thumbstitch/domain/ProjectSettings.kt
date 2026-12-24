package com.docsmooth.thumbstitch.domain

enum class GameplayMode {
    FREEFORM,
    SPLIT_SCREEN_EMOJI_KEY,
}

enum class AutosaveMilestone {
    EVERY_ACCEPTED_DIAGONAL_LEG,
    COMPLETED_CORRECT_COLOR_ROW,
}

enum class CheckpointKind {
    MANUAL,
    AUTOSAVE_MILESTONE,
    RECOVERY,
}

data class ProjectSettings(
    val acceptancePolicy: StitchAcceptancePolicy = StitchAcceptancePolicy.FREEFORM,
    val gameplayMode: GameplayMode = GameplayMode.FREEFORM,
    val autosaveMilestone: AutosaveMilestone = AutosaveMilestone.EVERY_ACCEPTED_DIAGONAL_LEG,
    val cornerTolerance: Float = 0.50f,
    val minimumTraversal: Float = 0.50f,
    val snapDistance: Float = 0.50f,
    val allowedConnections: Set<StitchConnection> = StitchConnection.entries.toSet(),
    val protectCompletedCells: Boolean = true,
    val removerMinimumTraversal: Float = 0.50f,
    val removeOnePerStroke: Boolean = true,
    val perpAngleTolerance: Float = 45f,
    val hapticsEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val guideOpacity: Float = 0.22f,
    val gridVisible: Boolean = true,
    val splitScreenPatternHeight: Float = 0.40f,
    val hapticsPerStitch: Boolean = DEFAULT_HAPTICS_PER_STITCH,
    val hapticsPerRow: Boolean = DEFAULT_HAPTICS_PER_ROW,
) {
    companion object {
        const val DEFAULT_HAPTICS_PER_STITCH = true
        const val DEFAULT_HAPTICS_PER_ROW = true
    }

    init {
        require(cornerTolerance in 0f..1f)
        require(minimumTraversal in 0f..1f)
        require(snapDistance in 0f..1f)
        require(removerMinimumTraversal in 0f..1f)
        require(perpAngleTolerance in 0f..180f)
        require(guideOpacity in 0f..1f)
        require(splitScreenPatternHeight in 0.3f..0.7f)
    }
}
