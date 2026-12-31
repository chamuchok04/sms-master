package `in`.acmpro.smsmaster.screens

import android.graphics.Paint
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.Screen
import `in`.acmpro.smsmaster.core.CodeDetector
import `in`.acmpro.smsmaster.core.FoundCode
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.data.Db
import `in`.acmpro.smsmaster.msg.Clip
import `in`.acmpro.smsmaster.msg.CodeOverlay
import `in`.acmpro.smsmaster.msg.Notifier

class CodesScreen(a: MainActivity) : Screen(a) {
    private lateinit var body: LinearLayout
    private var codes: List<Db.CodeRow> = emptyList()
    private val tick = Runnable { render(); schedule() }
    private var visible = false
    private val eye = EyeToggle(a, "OTPs") { render() }

    override fun build(): View {
        val (root, b) = a.page(a.header("OTP", false, eye.button))
        body = b
        return root
    }

    override fun onShow() {
        visible = true
        Bg.run { val c = Db.get(a).codes(40); Bg.ui { codes = c; render(); schedule() } }
    }

    // OTPs are hidden again whenever you leave the tab or the app.
    override fun onHide() { visible = false; Bg.cancel(tick); eye.set(false) }
    override fun onBackground() { eye.set(false) }

    private fun schedule() { Bg.cancel(tick); if (visible) Bg.uiDelayed(15_000, tick) }

    private fun render() {
        if (!::body.isInitialized) return
        body.removeAllViews()
        val now = System.currentTimeMillis()
        val live = codes.firstOrNull { it.validUntil > now }
        if (live != null) body.addView(liveCard(live, now))
        else body.addView(ui.card(22, 20).apply {
            addView(ui.tile(R.drawable.ic_lock, p.accent, 44, 14))
            addView(ui.space(12))
            addView(ui.text("No live OTP", 18, 800))
            addView(ui.text("When an OTP arrives, it shows here for as long as it's valid. Tap it to see it.", 13, 500, p.muted).apply { setPadding(0, ui.dp(4), 0, 0) })
        })

        val earlier = codes.filter { it !== live }
        if (earlier.isNotEmpty()) {
            body.addView(ui.sectionTitle("Earlier"))
            val card = ui.card(20, 0)
            for ((i, c) in earlier.withIndex()) {
                if (i > 0) card.addView(ui.divider())
                val expired = c.validUntil <= now
                val r = ui.row(12, 16, 12)
                r.addView(ui.tile(R.drawable.ic_lock, if (expired) p.off else p.accent, 36, 11))
                val col = ui.col(2)
                col.addView(ui.text(Notifier.display(a, c.address), 14, 700, p.text, 1))
                col.addView(ui.text("${c.label} · ${Fmt.short(a, c.date)}${if (expired) " · Expired" else ""}", 12, 500, p.muted, 1))
                r.addView(col, ui.lp(0, ui.wrap(), 1f))
                // Hidden by default, expired ones too; the eye at the top shows them all.
                val code = ui.text(if (eye.shown) CodeDetector.pretty(c.code) else CodeDetector.masked(c.code), 16, 800, if (expired) p.muted else p.text).apply { letterSpacing = 0.05f }
                if (expired && eye.shown) code.paintFlags = code.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                r.addView(code)
                r.background = ui.ripple(null); r.isClickable = true
                r.contentDescription = "OTP from ${Notifier.display(a, c.address)}${if (expired) ", expired" else ""}. Tap to copy."
                r.setOnClickListener { Clip.copy(a, c.code); if (android.os.Build.VERSION.SDK_INT < 33) a.toast("OTP copied") }
                card.addView(r)
            }
            body.addView(card)
        }

        val days = a.prefs.autoClearDays
        body.addView(ui.card(20, 0).apply {
            addView(ui.listRow("Clear old OTPs", if (days == 0) "Off. OTP messages stay in your inbox." else "OTP messages are deleted after $days ${if (days == 1) "day" else "days"}",
                R.drawable.ic_clock, Look.color(`in`.acmpro.smsmaster.core.Topic.Kind.BILL), chevron = true) { pickClear() })
        })
        body.addView(ui.text("OTPs stay on this phone. SMS Master has no internet access, so nothing you receive can leave the phone through it.", 12, 500, p.muted).apply {
            setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(24)); gravity = Gravity.CENTER
        })
    }

    private fun pickClear() {
        val opts = listOf(0, 1, 3, 7)
        a.choose("Clear old OTPs", opts.map { if (it == 0) "Never" else "After $it ${if (it == 1) "day" else "days"}" }) {
            a.prefs.autoClearDays = opts[it]; render()
        }
    }

    private fun liveCard(c: Db.CodeRow, now: Long): View {
        val card = ui.card(24, 20)
        val top = ui.row(8)
        top.addView(ui.pill("LIVE", p.greenSoft, p.greenText, 11, 800))
        top.addView(ui.text("From ${Notifier.display(a, c.address)}", 13, 600, p.muted, 1), ui.lp(0, ui.wrap(), 1f))
        card.addView(top)
        var shown = eye.shown
        card.addView(ui.text(if (shown) CodeDetector.pretty(c.code) else CodeDetector.masked(c.code), 36, 800).apply {
            typeface = android.graphics.Typeface.MONOSPACE
            letterSpacing = 0.08f; setPadding(0, ui.dp(14), 0, ui.dp(2))
            contentDescription = if (shown) "OTP " + c.code.toCharArray().joinToString(" ") else "OTP hidden. Double tap to show it."
            isClickable = true; isFocusable = true
            setOnClickListener {
                shown = !shown
                text = if (shown) CodeDetector.pretty(c.code) else CodeDetector.masked(c.code)
                contentDescription = if (shown) "OTP " + c.code.toCharArray().joinToString(" ") else "OTP hidden. Double tap to show it."
            }
        })
        card.addView(ui.text(if (eye.shown) "Tap the OTP to hide it" else "Tap the OTP, or the eye at the top, to see it", 12, 500, p.muted))
        card.addView(ui.text(c.label, 13, 500, p.muted))
        val total = (c.validUntil - c.date).coerceAtLeast(60_000)
        val left = (c.validUntil - now).coerceAtLeast(0)
        val bar = ui.progress().apply { progress = ((left * 100) / total).toInt() }
        card.addView(bar, ui.lp(ui.match(), ui.dp(6)).apply { topMargin = ui.dp(14) })
        val mins = (left / 60_000).coerceAtLeast(1)
        card.addView(ui.text("$mins min left", 12, 700, p.greenText).apply { setPadding(0, ui.dp(6), 0, 0) })
        val btns = ui.row(10)
        btns.addView(ui.primaryButton("Copy OTP", 48) { Clip.copy(a, c.code); if (android.os.Build.VERSION.SDK_INT < 33) a.toast("OTP copied") }, ui.lp(0, ui.wrap(), 1f))
        btns.addView(ui.outlineButton("Preview banner", 48) { preview(a, c) }, ui.lp(0, ui.wrap(), 1f))
        card.addView(btns, ui.lp().apply { topMargin = ui.dp(16) })
        return card
    }

    companion object {
        fun preview(a: MainActivity, c: Db.CodeRow? = null) {
            if (!Settings.canDrawOverlays(a)) {
                a.confirm("Allow the OTP banner", "To show OTPs over other apps, Android needs you to allow \"Display over other apps\" for SMS Master.", "Open settings") {
                    a.launch(android.content.Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + a.packageName))) { _, _ -> }
                }
                return
            }
            val code = c?.let { FoundCode(it.code, it.label, ((it.validUntil - it.date) / 60_000).toInt().coerceAtLeast(1)) } ?: FoundCode("482913", "Sample OTP", 10)
            val from = c?.let { Notifier.display(a, it.address) } ?: "SMS Master"
            CodeOverlay.show(a, from, code, preview = true)
        }
    }
}

