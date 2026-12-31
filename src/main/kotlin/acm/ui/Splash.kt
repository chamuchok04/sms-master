package `in`.acmpro.smsmaster.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.BounceInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * Opening screen shown on a cold start while the inbox loads in the background.
 * A message bubble drops in and bounces, the app name rises in under it, and the
 * three dots in the bubble pulse until the inbox is ready. Then it fades away.
 *
 * It never holds the app back for long: it leaves as soon as the inbox is ready, but not
 * before the bounce has played ([MIN_MS]), and never later than [MAX_MS].
 * If the phone's animations are turned off, nothing moves and it leaves as soon as the inbox is ready.
 */
class Splash(private val ctx: Context, private val ui: Ui) {
    companion object {
        const val MIN_MS = 900L
        const val MAX_MS = 2500L
        const val EXIT_MS = 220L
    }

    private val p = ui.p
    private val shownAt = SystemClock.uptimeMillis()
    private val motion = ValueAnimator.areAnimatorsEnabled()
    private val bubble = Bubble(ctx)
    private var dots: ValueAnimator? = null
    private var blob: ValueAnimator? = null
    private var leaving = false
    private var host: ViewGroup? = null

    private val blobs = Blobs(ctx)

    val view: FrameLayout = FrameLayout(ctx).apply {
        background = p.background()
        isClickable = true           // swallow taps while it's up
        contentDescription = "SMS Master"
        addView(blobs, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // The column spans the screen width, so the name is never squeezed to the bubble's width.
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        col.addView(bubble, LinearLayout.LayoutParams(ui.dp(96), ui.dp(84)))
        col.addView(ui.text("SMS Master", 30, 800, p.text).apply {
            gravity = Gravity.CENTER; tag = "name"
            maxLines = 1
            setPadding(ui.dp(24), ui.dp(18), ui.dp(24), 0)
            // One line always: shrinks on a narrow screen or with very large text settings.
            setAutoSizeTextTypeUniformWithConfiguration(16, 30, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(18 + 48)))
        addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
    }
    private val name: View = view.findViewWithTag("name")

    /** Puts the splash on top of [parent] and starts the animation. */
    fun show(parent: ViewGroup) {
        host = parent
        parent.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (p.flat) blobs.visibility = View.GONE   // High contrast and Large and simple stay plain
        if (!motion) { blobs.phase = 0.5f; blobs.fade = 1f; return }
        if (!p.flat) blob = ValueAnimator.ofFloat(0f, 1f).apply {
            // Loops gently until the splash leaves; the blobs fade in over the first 0.3 s.
            duration = 1800; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                blobs.phase = it.animatedValue as Float
                blobs.fade = Math.min(1f, (SystemClock.uptimeMillis() - shownAt) / 300f)
                blobs.invalidate()
            }
            start()
        }
        bubble.alpha = 0f
        bubble.translationY = -ui.dpf(140)
        ObjectAnimator.ofFloat(bubble, View.TRANSLATION_Y, -ui.dpf(140), 0f).apply { startDelay = 120; duration = 600; interpolator = BounceInterpolator(); start() }
        ObjectAnimator.ofFloat(bubble, View.ALPHA, 0f, 1f).apply { startDelay = 120; duration = 150; start() }
        name.alpha = 0f
        name.translationY = ui.dpf(14)
        ObjectAnimator.ofFloat(name, View.ALPHA, 0f, 1f).apply { startDelay = 320; duration = 300; start() }
        ObjectAnimator.ofFloat(name, View.TRANSLATION_Y, ui.dpf(14), 0f).apply { startDelay = 320; duration = 300; interpolator = DecelerateInterpolator(); start() }
        dots = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator(); startDelay = 570
            addUpdateListener { bubble.phase = it.animatedValue as Float; bubble.invalidate() }
            start()
        }
        // Safety net: never stay up longer than MAX_MS, even if the inbox never reports back.
        view.postDelayed({ dismiss() }, MAX_MS)
    }

    /** Call when the inbox has its first rows. The splash leaves now, or once the bounce has played. */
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
        view.animate().alpha(0f).scaleX(1.04f).scaleY(1.04f).setDuration(EXIT_MS)
            .setListener(object : AnimatorListenerAdapter() { override fun onAnimationEnd(animation: Animator) { remove() } }).start()
    }

    private fun remove() {
        dots?.cancel(); dots = null
        blob?.cancel(); blob = null
        (view.parent as? ViewGroup)?.removeView(view)
        host = null
    }

    /**
     * Soft colour blobs across the whole screen, in the theme's two accents, that fade in
     * and drift a little while the splash is up.
     */
    private inner class Blobs(c: Context) : View(c) {
        var phase = 0f
        var fade = 0f
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val strength = if (p.dark) 0x70 else 0x55

        private fun blob(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
            val a = (strength * fade).toInt().coerceIn(0, 255)
            val inner = (color and 0x00FFFFFF) or (a shl 24)
            paint.shader = android.graphics.RadialGradient(cx, cy, r, intArrayOf(inner, inner and 0x00FFFFFF), null, android.graphics.Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, r, paint)
        }

        override fun onDraw(canvas: Canvas) {
            if (fade <= 0f) return
            val w = width.toFloat(); val h = height.toFloat()
            val t = phase * Math.PI
            val big = Math.max(w, h)
            blob(canvas, w * (0.15f + 0.06f * Math.sin(t).toFloat()), h * (0.22f + 0.03f * Math.cos(t).toFloat()), big * 0.55f, p.accent)
            blob(canvas, w * (0.88f - 0.05f * Math.sin(t).toFloat()), h * (0.78f + 0.04f * Math.sin(t).toFloat()), big * 0.55f, p.accent2)
            blob(canvas, w * (0.80f + 0.04f * Math.cos(t).toFloat()), h * (0.30f - 0.03f * Math.sin(t).toFloat()), big * 0.32f, Palette.mix(p.accent, p.accent2, 0.5f))
            blob(canvas, w * (0.22f - 0.03f * Math.cos(t).toFloat()), h * (0.70f), big * 0.28f, Palette.mix(p.accent2, p.accent, 0.3f))
        }
    }

    /** A flat message bubble with a tail and three dots that pulse one after another. */
    private inner class Bubble(c: Context) : View(c) {
        var phase = -1f
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.accent; style = Paint.Style.FILL }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.onAccent; style = Paint.Style.FILL }
        private val path = Path()
        private val r = RectF()

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val tail = h * 0.2f
            r.set(0f, 0f, w, h - tail)
            path.reset()
            path.addRoundRect(r, h * 0.26f, h * 0.26f, Path.Direction.CW)
            // tail at the bottom left
            path.moveTo(w * 0.18f, h - tail - 1f)
            path.lineTo(w * 0.14f, h)
            path.lineTo(w * 0.40f, h - tail - 1f)
            path.close()
            canvas.drawPath(path, fill)
            val cy = (h - tail) / 2f
            val gap = w * 0.2f
            val base = w * 0.065f
            for (i in 0..2) {
                val cx = w / 2f + (i - 1) * gap
                // each dot swells in turn while the dots are running; still dots otherwise
                var s = 1f
                var a = 255
                if (phase >= 0f) {
                    val t = ((phase - i * 0.18f) + 1f) % 1f
                    val bump = if (t < 0.4f) Math.sin(t / 0.4 * Math.PI).toFloat() else 0f
                    s = 1f + 0.45f * bump
                    a = (150 + 105 * bump).toInt()
                }
                dot.alpha = a
                canvas.drawCircle(cx, cy, base * s, dot)
            }
        }
    }
}
