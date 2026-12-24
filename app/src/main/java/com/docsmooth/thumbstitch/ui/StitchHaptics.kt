package com.docsmooth.thumbstitch.ui

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.docsmooth.thumbstitch.domain.StitchFeedback
import com.docsmooth.thumbstitch.domain.hapticCue

internal fun interface StitchHaptics {
    fun play(cue: StitchFeedback)
}

@Composable
internal fun rememberStitchHaptics(): StitchHaptics {
    val context = LocalContext.current.applicationContext
    return remember(context) { AndroidStitchHaptics(context) }
}

internal fun StitchHaptics.play(feedback: StitchFeedback?, settings: QuickSettingsState) {
    feedback?.hapticCue(settings.hapticsEnabled, settings.hapticsPerStitch, settings.hapticsPerRow)?.let(::play)
}

private data class HapticPattern(val timingsMs: LongArray, val amplitudes: IntArray) {
    fun effect(amplitudeControl: Boolean): VibrationEffect = VibrationEffect.createWaveform(
        timingsMs,
        if (amplitudeControl) amplitudes
        else amplitudes.map { if (it == 0) 0 else VibrationEffect.DEFAULT_AMPLITUDE }.toIntArray(),
        -1,
    )
}

private class AndroidStitchHaptics(private val context: Context) : StitchHaptics {
    private val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        context.getSystemService(Vibrator::class.java)
    }
    private val effects by lazy {
        val amplitudeControl = vibrator?.hasAmplitudeControl() == true
        StitchFeedback.entries.associateWith { cue ->
            when (cue) {
                StitchFeedback.LEG -> legPattern
                StitchFeedback.CROSS -> crossPattern
                StitchFeedback.COLOR_ROW -> rowPattern
                StitchFeedback.REJECTED, StitchFeedback.WRONG_COLOR -> rejectionPattern
            }.effect(amplitudeControl)
        }
    }

    @Suppress("DEPRECATION")
    override fun play(cue: StitchFeedback) {
        if (vibrator?.hasVibrator() != true) return
        if (Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) return
        val effect = effects.getValue(cue)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        } else {
            vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build())
        }
    }

    private companion object {
        val legPattern = HapticPattern(longArrayOf(12), intArrayOf(90))
        val crossPattern = HapticPattern(longArrayOf(22), intArrayOf(140))
        val rowPattern = HapticPattern(longArrayOf(18, 30, 28), intArrayOf(120, 0, 160))
        val rejectionPattern = HapticPattern(longArrayOf(34), intArrayOf(110))
    }
}
