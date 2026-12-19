package com.lovelog.app.ui

import android.view.SoundEffectConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView

/** Lightweight haptic controller shared by the Miuix-style controls. */
@Stable
class LoveHaptics(private val feedback: HapticFeedback, private val view: View) {
    fun tick() {
        view.playSoundEffect(SoundEffectConstants.CLICK)
        feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun press() {
        view.playSoundEffect(SoundEffectConstants.CLICK)
        feedback.performHapticFeedback(HapticFeedbackType.LongPress)
    }
}

@Composable
fun rememberLoveHaptics(): LoveHaptics {
    val feedback = LocalHapticFeedback.current
    val view = LocalView.current
    return remember(feedback, view) { LoveHaptics(feedback, view) }
}
