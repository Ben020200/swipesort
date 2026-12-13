package app.swipesort.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

object Haptics {
    fun threshold(view: View) {
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
            else HapticFeedbackConstants.CLOCK_TICK,
        )
    }

    fun thresholdReleased(view: View) {
        if (Build.VERSION.SDK_INT >= 34) view.performHapticFeedback(HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE)
    }

    fun confirm(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
    }
}
