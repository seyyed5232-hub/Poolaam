package app.pool.money

import android.app.Dialog
import android.animation.ValueAnimator
import android.view.animation.PathInterpolator

/**
 * Shared, restrained entrance motion for app-owned dialogs and bottom sheets.
 * Keep the movement subtle and use one curve/duration so new dialogs inherit
 * the same motion instead of introducing abrupt, unrelated transitions.
 */
internal fun Dialog.showSmoothSheet() {
    setOnShowListener {
        val dialogWindow = window ?: return@setOnShowListener
        val content = dialogWindow.decorView
        val density = context.resources.displayMetrics.density
        val targetDim = dialogWindow.attributes.dimAmount
        content.alpha = 0f
        content.translationY = 22f * density
        dialogWindow.attributes = dialogWindow.attributes.apply { dimAmount = 0f }
        content.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(360L)
            .setInterpolator(PathInterpolator(0.18f, 0.88f, 0.24f, 1f))
            .start()
        ValueAnimator.ofFloat(0f, targetDim).apply {
            duration = 360L
            setInterpolator(PathInterpolator(0.18f, 0.88f, 0.24f, 1f))
            addUpdateListener { animator ->
                dialogWindow.attributes = dialogWindow.attributes.apply {
                    dimAmount = animator.animatedValue as Float
                }
            }
            start()
        }
    }
    show()
}
