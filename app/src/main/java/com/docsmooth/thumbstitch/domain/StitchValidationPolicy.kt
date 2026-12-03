package com.docsmooth.thumbstitch.domain

enum class StitchAcceptancePolicy {
    STRICT_ASSIST,
    FREEFORM,
}

class StitchValidationPolicy(val mode: StitchAcceptancePolicy = StitchAcceptancePolicy.FREEFORM) {

    fun geometryConfig(): StitchRecognizerConfig = when (mode) {
        StitchAcceptancePolicy.STRICT_ASSIST -> StitchRecognizerConfig(
            cornerTolerance = 0.40f,
            minimumTraversal = 0.70f,
            snapDistance = 0.40f,
            allowMultipleCells = false,
            allowedConnections = setOf(StitchConnection.SLASH, StitchConnection.BACKSLASH),
        )
        StitchAcceptancePolicy.FREEFORM -> StitchRecognizerConfig(
            cornerTolerance = 0.50f,
            minimumTraversal = 0.50f,
            snapDistance = 0.50f,
            allowMultipleCells = true,
            allowedConnections = setOf(
                StitchConnection.SLASH,
                StitchConnection.BACKSLASH,
                StitchConnection.TOP,
                StitchConnection.BOTTOM,
                StitchConnection.LEFT,
                StitchConnection.RIGHT,
            ),
        )
    }

    fun removerConfig(): StitchRemoverConfig = when (mode) {
        StitchAcceptancePolicy.STRICT_ASSIST -> StitchRemoverConfig(
            perpAngleTolerance = 45f,
            minimumTraversal = 0.70f,
            removeOnePerStroke = true,
            protectCompletedCells = true,
        )
        StitchAcceptancePolicy.FREEFORM -> StitchRemoverConfig(
            perpAngleTolerance = 45f,
            minimumTraversal = 0.50f,
            removeOnePerStroke = true,
            protectCompletedCells = true,
        )
    }

    fun isColorAccepted(selectedColorId: String?, targetColorId: String?): Boolean = when (mode) {
        StitchAcceptancePolicy.STRICT_ASSIST -> selectedColorId == targetColorId
        StitchAcceptancePolicy.FREEFORM -> true  // Accept any color (including null/fabric)
    }
}
