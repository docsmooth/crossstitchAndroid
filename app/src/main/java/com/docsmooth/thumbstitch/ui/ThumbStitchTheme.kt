package com.docsmooth.thumbstitch.ui

import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.docsmooth.thumbstitch.R

val thumbStitchPurple = Color(0xFF6846A1)

private val dongleFontFamily = FontFamily(
    Font(R.font.dongle_regular),
)

private val defaultTypography = Typography()
private val thumbStitchTypography = Typography(
    displayLarge = defaultTypography.displayLarge.withDongle(),
    displayMedium = defaultTypography.displayMedium.withDongle(),
    displaySmall = defaultTypography.displaySmall.withDongle(),
    headlineLarge = defaultTypography.headlineLarge.withDongle(),
    headlineMedium = defaultTypography.headlineMedium.withDongle(),
    headlineSmall = defaultTypography.headlineSmall.withDongle(),
    titleLarge = defaultTypography.titleLarge.withDongle(),
    titleMedium = defaultTypography.titleMedium.withDongle(),
    titleSmall = defaultTypography.titleSmall.withDongle(),
    bodyLarge = defaultTypography.bodyLarge.withDongle(),
    bodyMedium = defaultTypography.bodyMedium.withDongle(),
    bodySmall = defaultTypography.bodySmall.withDongle(),
    labelLarge = defaultTypography.labelLarge.withDongle(),
    labelMedium = defaultTypography.labelMedium.withDongle(),
    labelSmall = defaultTypography.labelSmall.withDongle(),
)

@Composable
fun ThumbStitchTheme(content: @Composable () -> Unit) {
    MaterialExpressiveTheme(
        typography = thumbStitchTypography,
        content = content,
    )
}

private fun TextStyle.withDongle() = copy(
    fontFamily = dongleFontFamily,
    fontSize = (fontSize.value + 6f).sp,
    lineHeight = (lineHeight.value + 6f).sp,
)
