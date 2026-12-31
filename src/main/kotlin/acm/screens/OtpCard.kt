package `in`.acmpro.smsmaster.screens

import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.core.CodeDetector
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.data.Db
import `in`.acmpro.smsmaster.msg.Clip
import `in`.acmpro.smsmaster.msg.Notifier

/**
 * The active OTP card pinned at the top of the inbox (spec 4). In-app only: no overlay.
 *
 * - The countdown runs from when the SMS arrived, from the deadline saved then, so closing and
 *   reopening the app never extends it. Copying doesn't restart it either.
 * - Masked by default (a setting). The eye shows it; it masks itself again after the chosen seconds,
 *   and whenever the app goes to the background if that setting is on.
 * - Several live codes: newest first, switch with "1 / 2 ›". A newer code from the same sender
 *   replaces the older one.
 * - Dismiss hides the card only; the message stays in its conversation.
 */
class OtpCard(private val a: MainActivity) {
    private val ui = a.ui
    private val p = ui.p
    private var codes: List<Db.CodeRow> = emptyList()
    private var index = 0
    private var visible = !a.prefs.otpMask
    private var revealUntil = 0L
    private var copiedId = -1L
    private var shownId = -1L
    private val tick = Runnable { paint() }
    private var running = false
    private var builtKey = ""
    private var expiryText: android.widget.TextView? = null
    private var bar: View? = null
    private var track: View? = null

    val view: LinearLayout = ui.col(6, 14, 12).apply { visibility = View.GONE }

    /** Re-reads live codes from the database. Call when the inbox shows or messages change. */
    fun refresh() {
        Bg.run {
            val now = System.currentTimeMillis()
            val gone = a.prefs.dismissedOtps
            val live = Db.get(a).codes(20).filter { it.validUntil > now && it.smsId.toString() !in gone }
            // Same sender: only the newest code stays.
            val seen = HashSet<String>()
            val list = live.sortedWith(Comparator { x, y -> java.lang.Long.compare(y.date, x.date) }).filter { seen.add(`in`.acmpro.smsmaster.core.Sender.key(it.address)) }
            Bg.ui { codes = list; start() }
        }
    }

    fun start() { running = true; paint() }
    fun stop() { running = false; Bg.cancel(tick) }

    /** The app left the screen: mask the code if that setting is on. */
    fun onBackground() { if (a.prefs.otpMaskOnLeave) { visible = false; revealUntil = 0 } }

    private fun live(): List<Db.CodeRow> { val now = System.currentTimeMillis(); return codes.filter { it.validUntil > now } }

    private fun paint() {
        Bg.cancel(tick)
        val list = live()
        if (list.isEmpty()) { view.visibility = View.GONE; view.removeAllViews(); builtKey = ""; return }
        index = index.coerceIn(0, list.size - 1)
        val c = list[index]
        val now = System.currentTimeMillis()
        if (c.smsId != shownId) { shownId = c.smsId; visible = !a.prefs.otpMask; revealUntil = 0 }
        if (visible && revealUntil in 1..now) { visible = false; revealUntil = 0 }

        view.visibility = View.VISIBLE
        val key = "${c.smsId}|$visible|${copiedId == c.smsId}|${list.size}|$index"
        if (key == builtKey) { dynamic(c, now); return }
        builtKey = key
        view.removeAllViews()
        view.background = ui.rounded(p.live, 18)
        view.contentDescription = null

        // Row 1: label, switcher, dismiss
        val top = ui.row(6)
        top.addView(ui.icon(R.drawable.ic_shield, p.accent, 15))
        top.addView(ui.text("Active OTP", 12, 700, p.accent), ui.lp(0, ui.wrap(), 1f))
        if (list.size > 1) top.addView(ui.text("${index + 1} / ${list.size}  \u203A", 12, 700, p.accent).apply {
            setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8))
            background = ui.ripple(null, 12); isClickable = true
            contentDescription = "Next code, ${index + 1} of ${list.size}"
            setOnClickListener { index = (index + 1) % list.size; visible = !a.prefs.otpMask; revealUntil = 0; paint() }
        })
        top.addView(ui.iconButton(R.drawable.ic_close, "Dismiss OTP card", p.muted) { dismiss(c) }.apply { layoutParams = LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)) })
        view.addView(top)

        val from = Notifier.display(a, c.address)
        val what = if (c.label.isBlank() || c.label.equals("OTP", true)) "Verification code" else c.label
        view.addView(ui.text("$from \u2022 $what", 12, 500, p.muted, 1))

        // Row 2: code, eye, copy
        val mid = ui.row(8)
        val codeText = ui.text(if (visible) CodeDetector.pretty(c.code) else CodeDetector.masked(c.code), 26, 700, p.text, 1).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.06f
            contentDescription = if (visible) "Code " + c.code.toCharArray().joinToString(" ") else "Code hidden"
        }
        mid.addView(codeText, ui.lp(0, ui.wrap(), 1f))
        val eye = ui.iconButton(if (visible) R.drawable.ic_eye_off else R.drawable.ic_eye, if (visible) "Hide OTP" else "Show OTP", p.text) {
            visible = !visible
            val secs = a.prefs.otpRemaskSecs
            revealUntil = if (visible && secs > 0) System.currentTimeMillis() + secs * 1000L else 0
            paint()
        }
        mid.addView(eye)
        mid.addView(ui.softButton(if (copiedId == c.smsId) "Copied" else "Copy") { copy(c) }.apply {
            contentDescription = if (copiedId == c.smsId) "Code copied" else "Copy code"
        })
        view.addView(mid)

        // Row 3: expiry text and progress
        val bottom = ui.row(8)
        val et = ui.text("", 12, 600, p.muted)
        bottom.addView(et, ui.lp(0, ui.wrap(), 1f))
        bottom.addView(ui.text(if (c.estimated) "Estimated validity" else "SMS-stated validity", 12, 500, p.muted))
        view.addView(bottom)
        val tr = FrameLayout(a).apply { background = ui.rounded(p.line, 2) }
        val b = View(a).apply { background = ui.rounded(p.accent, 2) }
        tr.addView(b, FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT))
        view.addView(tr, ui.lp(ui.match(), ui.dp(4)))
        tr.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        expiryText = et; bar = b; track = tr
        tr.post { dynamic(c, System.currentTimeMillis()) }
        dynamic(c, now)
    }

    /** Updates only the countdown and the bar, once a second. */
    private fun dynamic(c: Db.CodeRow, now: Long) {
        val rem = ((c.validUntil - now + 999) / 1000).coerceAtLeast(0)
        expiryText?.text = (if (c.estimated) "Estimated expiry in " else "Expires in ") + "${rem / 60}:${(rem % 60).toString().padStart(2, '0')}"
        val total = (c.validUntil - c.date).coerceAtLeast(1)
        val frac = ((c.validUntil - now).toFloat() / total).coerceIn(0f, 1f)
        val tr = track; val b = bar
        if (tr != null && b != null && tr.width > 0) { b.layoutParams = (b.layoutParams as FrameLayout.LayoutParams).apply { width = (tr.width * frac).toInt() }; b.requestLayout() }
        Bg.cancel(tick)
        if (running) Bg.uiDelayed(if (visible && revealUntil > 0) 250 else 1000, tick)
    }

    private fun copy(c: Db.CodeRow) {
        if (!visible && !a.prefs.otpCopyMasked) { a.toast("Show the OTP first, or allow copying while hidden in Settings > OTP privacy"); return }
        Clip.copy(a, c.code)
        copiedId = c.smsId
        if (android.os.Build.VERSION.SDK_INT < 33) a.toast("Code copied")
        paint()
    }

    private fun dismiss(c: Db.CodeRow) {
        // Keep the dismissed list short: only codes that could still be live matter.
        val keep = codes.map { it.smsId.toString() }.toSet()
        a.prefs.dismissedOtps = (a.prefs.dismissedOtps.filter { it in keep } + c.smsId.toString()).toSet()
        codes = codes.filter { it.smsId != c.smsId }
        paint()
        a.toast("OTP card dismissed. The message is still in its conversation.")
    }

    @Suppress("unused") private fun keep(i: ImageView?, g: Int = Gravity.CENTER) = Unit
}
