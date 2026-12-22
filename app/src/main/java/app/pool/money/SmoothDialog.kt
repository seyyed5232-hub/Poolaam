package app.pool.money

import android.app.Dialog
import android.animation.ValueAnimator
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.LinearLayout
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


/** Smoothly dismiss a shared dialog before continuing its action. */
internal fun Dialog.dismissSmoothSheet(onDismiss: (() -> Unit)? = null) {
    val dialogWindow = window
    val content = dialogWindow?.decorView
    if (dialogWindow == null || content == null || !isShowing) {
        dismiss()
        onDismiss?.invoke()
        return
    }
    val density = context.resources.displayMetrics.density
    val startDim = dialogWindow.attributes.dimAmount
    val exitCurve = PathInterpolator(0.4f, 0f, 1f, 1f)
    content.animate().cancel()
    content.animate()
        .alpha(0f)
        .translationY(18f * density)
        .setDuration(240L)
        .setInterpolator(exitCurve)
        .withEndAction {
            if (isShowing) dismiss()
            onDismiss?.invoke()
        }
        .start()
    ValueAnimator.ofFloat(startDim, 0f).apply {
        duration = 240L
        setInterpolator(exitCurve)
        addUpdateListener { animator ->
            if (isShowing) {
                dialogWindow.attributes = dialogWindow.attributes.apply {
                    dimAmount = animator.animatedValue as Float
                }
            }
        }
        start()
    }
}


/**
 * Downward swipe-to-dismiss for compact sheets without vertical scrolling.
 * Uses the same dispatchTouchEvent strategy already proven by TxDetailsSheet.
 * A child with a dedicated drag gesture can be excluded for the full gesture.
 */
internal class SwipeDismissSheetLayout(context: android.content.Context) : LinearLayout(context) {
    var onDismissRequest: (() -> Unit)? = null
    var gestureExclusionView: android.view.View? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var dragDy = 0f
    private var dragging = false
    private var gestureExcluded = false

    init {
        isClickable = true
    }

    private fun isInsideExcludedView(rawX: Float, rawY: Float): Boolean {
        val excluded = gestureExclusionView ?: return false
        if (excluded.visibility != android.view.View.VISIBLE || excluded.width <= 0 || excluded.height <= 0) return false
        val location = IntArray(2)
        excluded.getLocationOnScreen(location)
        return rawX >= location[0] && rawX < location[0] + excluded.width &&
            rawY >= location[1] && rawY < location[1] + excluded.height
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = event.rawY
                downX = event.rawX
                dragDy = 0f
                dragging = false
                gestureExcluded = isInsideExcludedView(event.rawX, event.rawY)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!gestureExcluded) {
                    val dy = event.rawY - downY
                    val dx = event.rawX - downX
                    if (!dragging && dy > touchSlop && dy > kotlin.math.abs(dx)) {
                        dragging = true
                    }
                    if (dragging) {
                        dragDy = dy.coerceAtLeast(0f)
                        val h = height.coerceAtLeast(1).toFloat()
                        translationY = dragDy
                        alpha = (1f - dragDy / (h * 0.5f)).coerceIn(0.2f, 1f)
                        return true
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    val shouldDismiss = event.actionMasked == MotionEvent.ACTION_UP &&
                        dragDy > 80f * resources.displayMetrics.density
                    dragging = false
                    gestureExcluded = false
                    if (shouldDismiss) {
                        val h = height.coerceAtLeast(1).toFloat()
                        animate().translationY(h).alpha(0f)
                            .setDuration(300L)
                            .setInterpolator(PathInterpolator(0.18f, 0.88f, 0.24f, 1f))
                            .withEndAction { onDismissRequest?.invoke() }
                            .start()
                    } else {
                        animate().translationY(0f).alpha(1f)
                            .setDuration(260L)
                            .setInterpolator(PathInterpolator(0.18f, 0.88f, 0.24f, 1f))
                            .start()
                    }
                    return true
                }
                gestureExcluded = false
            }
        }
        return super.dispatchTouchEvent(event)
    }
}
