package `in`.acmpro.smsmaster.screens

import android.content.Intent
import android.net.Uri
import android.text.Spannable
import android.text.style.ClickableSpan
import android.text.style.URLSpan
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.core.LinkCheck
import `in`.acmpro.smsmaster.msg.Clip

/**
 * Stands between a tap on a link in a message and the browser. Risky-looking links show a warning
 * with the real website first; you choose to open anyway or not. Everything is checked on the phone.
 */
object LinkGuard {
    /** Swaps the web links Android found in [tv] for ones that are checked first. Phone numbers and emails stay as they are. */
    fun guard(a: MainActivity, tv: TextView, body: String, from: LinkCheck.From?) {
        val text = tv.text as? Spannable ?: return
        for (span in text.getSpans(0, text.length, URLSpan::class.java)) {
            val url = span.url ?: continue
            if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) continue
            val start = text.getSpanStart(span); val end = text.getSpanEnd(span); val flags = text.getSpanFlags(span)
            val shown = text.subSequence(start, end).toString()
            text.removeSpan(span)
            text.setSpan(object : ClickableSpan() {
                override fun onClick(widget: View) { open(a, shown, url, body, from) }
            }, start, end, flags)
        }
    }

    /** Opens [url] straight away when nothing looks wrong (and you haven't asked to confirm every link), or shows the warning first. */
    fun open(a: MainActivity, shown: String, url: String, body: String, from: LinkCheck.From?) {
        val r = LinkCheck.check(shown, body, from)
        if (r.level == LinkCheck.Level.OK && !a.prefs.confirmAllLinks) { launch(a, url); return }
        sheet(a, r, url)
    }

    /** The worst link in a message, when it looks risky. */
    fun risky(body: String, from: LinkCheck.From?): LinkCheck.Result? =
        LinkCheck.worst(body, from)?.takeIf { it.level != LinkCheck.Level.OK }

    /** A line under a message with a risky link, so you're warned before you tap it. Tapping it shows why. */
    fun strip(a: MainActivity, r: LinkCheck.Result): View {
        val ui = a.ui; val p = ui.p
        val danger = r.level == LinkCheck.Level.DANGER
        val row = ui.row(8, 12, 8)
        row.background = ui.ripple(ui.rounded(if (danger) p.redSoft else p.amberSoft, 12), 12)
        row.addView(ui.icon(R.drawable.ic_shield, if (danger) p.red else p.amberText, 18))
        row.addView(ui.text(if (danger) "Suspicious link. Don't open it unless you expected this message." else "Check this link before you open it.",
            12, 700, if (danger) p.red else p.amberText, 2), ui.lp(0, ui.wrap(), 1f))
        row.isClickable = true; row.isFocusable = true
        row.contentDescription = (if (danger) "Suspicious link to " else "Check this link to ") + r.site + ". Tap to see why."
        row.setOnClickListener { sheet(a, r, if (r.link.contains("://")) r.link else "http://" + r.link) }
        return row
    }

    fun sheet(a: MainActivity, r: LinkCheck.Result, url: String) {
        val ui = a.ui; val p = ui.p
        val danger = r.level == LinkCheck.Level.DANGER
        val caution = r.level == LinkCheck.Level.CAUTION
        val box = ui.col(10, 22, 18)
        val top = ui.row(12)
        val tint = if (danger) p.red else if (caution) p.amberText else p.accent
        top.addView(ui.tile(R.drawable.ic_shield, tint, 40, 12))
        top.addView(ui.text(when {
            danger -> "This link looks like a scam"
            caution -> "Check this link before you open it"
            else -> "Open this link?"
        }, 18, 800, p.text, 3), ui.lp(0, ui.wrap(), 1f))
        box.addView(top)

        box.addView(ui.text("IT GOES TO", 11, 800, p.muted).apply { letterSpacing = 0.06f; setPadding(0, ui.dp(6), 0, 0) })
        box.addView(ui.text(r.site, 20, 800, tint, 2))
        if (r.host != r.site) box.addView(ui.text(r.host, 13, 600, p.muted, 2))
        box.addView(ui.text(r.link, 12, 400, p.muted, 3).apply { typeface = android.graphics.Typeface.MONOSPACE })
        r.trustedName?.let { box.addView(ui.text("This is $it's own website.", 13, 700, p.greenText)) }

        if (r.reasons.isNotEmpty()) {
            box.addView(ui.text("WHY", 11, 800, p.muted).apply { letterSpacing = 0.06f; setPadding(0, ui.dp(6), 0, 0) })
            for (why in r.reasons) {
                val l = ui.row(8, 0, 0, false)
                l.addView(ui.text("\u2022", 14, 800, tint))
                l.addView(ui.text(why, 14, 500, p.text), ui.lp(0, ui.wrap(), 1f))
                box.addView(l)
            }
        }
        if (danger || caution) box.addView(ui.text("Banks, UPI apps and government offices never ask for your PIN, OTP, card details or KYC through an SMS link. If you're not sure, open the bank's own app or type its website yourself.",
            13, 500, p.text).apply { setPadding(0, ui.dp(4), 0, 0) })
        box.addView(ui.text(if (r.level == LinkCheck.Level.OK) "No warning signs found. SMS Master checks links on this phone without going online, so it can't prove a link is safe."
            else "SMS Master checks links on this phone without going online. It can't catch every scam, and a link with no warning isn't proven safe.",
            12, 500, p.muted).apply { setPadding(0, ui.dp(2), 0, ui.dp(4)) })

        val dlg = a.dialog().setView(ScrollView(a).apply { addView(box) }).create()
        if (r.level == LinkCheck.Level.OK) {
            box.addView(ui.primaryButton("Open link") { dlg.dismiss(); launch(a, url) })
            box.addView(ui.outlineButton("Cancel") { dlg.dismiss() })
        } else {
            box.addView(ui.primaryButton("Don't open") { dlg.dismiss() })
            val row = ui.row(10)
            row.addView(ui.outlineButton("Copy link", 48) { Clip.copyPlain(a, r.link); a.toast("Link copied"); dlg.dismiss() }, ui.lp(0, ui.wrap(), 1f))
            row.addView(ui.outlineButton("Open anyway", 48, if (danger) p.red else p.text, if (danger) p.red else p.line) { dlg.dismiss(); launch(a, url) }, ui.lp(0, ui.wrap(), 1f))
            box.addView(row)
        }
        dlg.show()
    }

    private fun launch(a: MainActivity, url: String) {
        try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)) }
        catch (_: Exception) { a.toast("No app on this phone can open this link") }
    }
}
