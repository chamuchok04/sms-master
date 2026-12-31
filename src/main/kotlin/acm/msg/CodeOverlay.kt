package `in`.acmpro.smsmaster.msg

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.core.CodeDetector
import `in`.acmpro.smsmaster.core.FoundCode
import `in`.acmpro.smsmaster.data.Prefs
import `in`.acmpro.smsmaster.ui.Palette
import `in`.acmpro.smsmaster.ui.Ui

/**
 * The OTP banner (Pop-up mode): a slim strip at the top of the screen. Needs "Display over other apps".
 * The OTP is masked until tapped, Copy OTP copies it without showing it, and the banner hides itself
 * after the number of seconds set in Settings. It holds no focus, so it never blocks typing underneath.
 */
object CodeOverlay {
    private var current: View? = null
    private val handler = Handler(Looper.getMainLooper())
    private val hide = Runnable { dismiss() }

    fun show(context: Context, from: String, code: FoundCode, preview: Boolean = false): Boolean {
        val ctx = context.applicationContext
        if (!Settings.canDrawOverlays(ctx)) return false
        dismiss()
        val wm = ctx.getSystemService(WindowManager::class.java) ?: return false
        val ui = Ui(ctx, Palette.of(ctx))
        val p = ui.p
        val secs = Prefs(ctx).otpBannerSecs.coerceIn(3, 30)

        val bar = ui.row(10, 12, 8).apply {
            background = ui.rounded(p.surface, 16, if (p.flat) p.line else 0, 1)
            elevation = ui.dpf(10)
        }
        bar.addView(ui.tile(R.drawable.ic_lock, p.accent, 30, 9, p.onAccent))
        val mid = ui.col(1)
        mid.addView(ui.text(if (preview) "Preview · OTP from $from" else "OTP from $from", 12, 600, p.muted, 1))
        var revealed = false
        val codeView = ui.text(CodeDetector.masked(code.code), 17, 700, p.text, 1).apply {
            typeface = Typeface.MONOSPACE
            letterSpacing = 0.06f
            contentDescription = "OTP hidden. Double tap to show it."
            isClickable = true; isFocusable = true
            setOnClickListener {
                revealed = !revealed
                text = if (revealed) CodeDetector.pretty(code.code) else CodeDetector.masked(code.code)
                contentDescription = if (revealed) "OTP " + code.code.toCharArray().joinToString(" ") else "OTP hidden. Double tap to show it."
                handler.removeCallbacks(hide); handler.postDelayed(hide, secs * 1000L)
            }
        }
        mid.addView(codeView)
        bar.addView(mid, ui.lp(0, ui.wrap(), 1f))
        bar.addView(ui.softButton("Copy OTP") {
            Clip.copy(ctx, code.code)
            if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(ctx, "OTP copied", android.widget.Toast.LENGTH_SHORT).show()
            dismiss()
        })
        bar.addView(ui.iconButton(R.drawable.ic_close, "Close", p.muted) { dismiss() }.apply { layoutParams = android.widget.LinearLayout.LayoutParams(ui.dp(36), ui.dp(36)) })

        val root = FrameLayout(ctx).apply {
            setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6))
            addView(bar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
            setBackgroundColor(Color.TRANSPARENT)
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP
            y = ui.dp(30)
            title = "OTP banner"
        }
        return try {
            wm.addView(root, lp)
            current = root
            handler.postDelayed(hide, secs * 1000L)
            true
        } catch (e: Exception) {
            android.util.Log.e("SMSM", "overlay", e); false
        }
    }

    fun dismiss() {
        handler.removeCallbacks(hide)
        val v = current ?: return
        current = null
        try { v.context.getSystemService(WindowManager::class.java)?.removeViewImmediate(v) } catch (_: Exception) {}
    }
}
