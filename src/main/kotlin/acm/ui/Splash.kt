package `in`.acmpro.smsmaster.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import `in`.acmpro.smsmaster.R

/**
 * Brand transition (spec 8). The official envelope icon scales from about 65% past 100% to roughly 108%
 * with a gentle spring and settles at 100%; "SMS Master" fades in with a small upward move; the footer
 * shows "An ACMPro Product" and the ACMPro Labs lockup. No sound, no vibration.
 *
 * It never forces a wait: it leaves as soon as the inbox is ready once the icon has settled ([MIN_MS]),
 * and never later than [MAX_MS]. With the phone's animations off, nothing moves and it leaves at once.
 */
class Splash(private val ctx: Context, private val ui: Ui) {
    companion object {
        const val MIN_MS = 750L
        const val MAX_MS = 1800L
        const val EXIT_MS = 180L
    }

    private val p = ui.p
    private val shownAt = SystemClock.uptimeMillis()
    private val motion = ValueAnimator.areAnimatorsEnabled()
    private var leaving = false

    private val icon = ImageView(ctx).apply {
        setImageResource(R.drawable.brand_icon)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val name = ui.text("SMS Master", 30, 700, p.text).apply {
        gravity = Gravity.CENTER; maxLines = 1
        setPadding(ui.dp(24), ui.dp(20), ui.dp(24), 0)
        setAutoSizeTextTypeUniformWithConfiguration(16, 30, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
    }
    private val footer = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        addView(ui.text("An ACMPro Product", 13, 500, p.muted).apply { gravity = Gravity.CENTER })
        addView(ImageView(ctx).apply {
            setImageResource(if (p.dark) R.drawable.labs_logo_dark else R.drawable.labs_logo_light)
            adjustViewBounds = true
            contentDescription = "ACMPro Labs"
        }, LinearLayout.LayoutParams(ui.dp(170), ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ui.dp(10) })
    }

    val view: FrameLayout = FrameLayout(ctx).apply {
        background = p.background()
        isClickable = true           // swallow taps while it's up
        contentDescription = "SMS Master"
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        col.addView(icon, LinearLayout.LayoutParams(ui.dp(112), ui.dp(112)))
        col.addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(20 + 48)))
        addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        addView(footer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply { bottomMargin = ui.dp(48) })
    }

    /** Puts the splash on top of [parent] and starts the animation. */
    fun show(parent: ViewGroup) {
        parent.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (!motion) return
        // 65% -> ~108% -> 100%: an overshoot curve with a gentle tension.
        icon.scaleX = 0.65f; icon.scaleY = 0.65f; icon.alpha = 0f
        ObjectAnimator.ofPropertyValuesHolder(icon,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 0.65f, 1f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.65f, 1f)).apply {
            duration = 520; interpolator = OvershootInterpolator(2.2f); start()
        }
        ObjectAnimator.ofFloat(icon, View.ALPHA, 0f, 1f).apply { duration = 160; start() }
        name.alpha = 0f; name.translationY = ui.dpf(10)
        name.animate().alpha(1f).translationY(0f).setStartDelay(260).setDuration(280).setInterpolator(DecelerateInterpolator()).start()
        footer.alpha = 0f
        footer.animate().alpha(1f).setStartDelay(320).setDuration(280).start()
        // Safety net: never stay up longer than MAX_MS, even if the inbox never reports back.
        view.postDelayed({ dismiss() }, MAX_MS)
    }

    /** Call when the inbox has its first rows. The splash leaves now, or once the icon has settled. */
    fun ready() {
        if (!motion) { dismiss(); return }
        val wait = MIN_MS - (SystemClock.uptimeMillis() - shownAt)
        if (wait <= 0) dismiss() else view.postDelayed({ dismiss() }, wait)
    }

    val isShowing: Boolean get() = view.parent != null && !leaving

    fun dismiss() {
        if (leaving || view.parent == null) return
        leaving = true
        if (!motion) { remove(); return }
        view.animate().alpha(0f).setDuration(EXIT_MS)
            .setListener(object : AnimatorListenerAdapter() { override fun onAnimationEnd(animation: Animator) { remove() } }).start()
    }

    private fun remove() { (view.parent as? ViewGroup)?.removeView(view) }
}
