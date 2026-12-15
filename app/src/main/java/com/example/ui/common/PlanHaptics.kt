package com.example.ui.common

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

enum class PlanHaptic {
    TICK,
    SNAP,
    CONFIRM,
    WARNING,
    HEAVY
}

class PlanHaptics(
    private val view: View,
    private val enabledProvider: () -> Boolean
) {
    operator fun invoke(type: PlanHaptic) = perform(type)

    fun perform(type: PlanHaptic) {
        if (!enabledProvider()) return
        val constant = when (type) {
            PlanHaptic.TICK -> HapticFeedbackConstants.CLOCK_TICK
            PlanHaptic.SNAP -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    HapticFeedbackConstants.GESTURE_START
                } else {
                    HapticFeedbackConstants.CLOCK_TICK
                }
            }
            PlanHaptic.CONFIRM -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    HapticFeedbackConstants.CONFIRM
                } else {
                    HapticFeedbackConstants.CONTEXT_CLICK
                }
            }
            PlanHaptic.WARNING -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    HapticFeedbackConstants.REJECT
                } else {
                    HapticFeedbackConstants.LONG_PRESS
                }
            }
            PlanHaptic.HEAVY -> HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(constant)
    }
}

@Composable
fun rememberPlanHaptics(enabled: Boolean): PlanHaptics {
    val view = LocalView.current
    val enabledRef = remember { booleanArrayOf(enabled) }
    enabledRef[0] = enabled
    return remember(view) {
        PlanHaptics(view) { enabledRef[0] }
    }
}
