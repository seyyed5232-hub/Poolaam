package app.pool.money

import android.app.Dialog
import android.view.animation.PathInterpolator

/**
 * Shared, restrained entrance motion for app-owned dialogs and bottom sheets.
 * Keep the movement subtle and use one curve/duration so new dialogs inherit
 * the same motion instead of introducing abrupt, unrelated transitions.
 */
internal fun Dialog.showSmoothSheet() {
    setOnShowListener {
        val content = window?.decorView ?: return@setOnShowListener
        val density = context.resources.displayMetrics.density
        content.alpha = 0f
        content.translationY = 22f * density
        content.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(360L)
            .setInterpolator(PathInterpolator(0.18f, 0.88f, 0.24f, 1f))
            .start()
    }
    show()
}
