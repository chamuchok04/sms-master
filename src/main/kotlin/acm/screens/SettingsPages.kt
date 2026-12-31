package `in`.acmpro.smsmaster.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.Screen
import `in`.acmpro.smsmaster.core.Tag
import `in`.acmpro.smsmaster.core.Topic
import `in`.acmpro.smsmaster.msg.Clip
import `in`.acmpro.smsmaster.ui.Theme

/** Settings > Appearance: theme, accent, message density and text size (spec 3 and 8). */
class AppearanceScreen(a: MainActivity) : Screen(a) {
    private lateinit var body: LinearLayout
    override fun build(): View { val (root, b) = a.page(a.header("Appearance", true)); body = b; return root }
    override fun onShow() { render() }

    private fun change(f: () -> Unit) { f(); a.applyLookChange("appearance") }

    private fun render() {
        body.removeAllViews()
        val pr = a.prefs
        body.addView(ui.sectionTitle("Theme"))
        body.addView(ui.segmented(listOf("system" to "System", "light" to "Light", "dark" to "Dark", "amoled" to "AMOLED"), pr.theme) { k -> change { pr.theme = k } })
        body.addView(ui.text("AMOLED uses true black, which saves power on OLED screens.", 12, 500, p.muted).apply { setPadding(ui.dp(4), 0, ui.dp(4), 0) })

        body.addView(ui.sectionTitle("Accent"))
        if (pr.largeMode) body.addView(ui.text("Large and simple uses high contrast. Turn it off to pick an accent.", 12, 500, p.muted))
        else {
            val r = ui.row(0).apply { gravity = Gravity.CENTER_VERTICAL }
            for (t in Theme.ACCENTS) {
                val on = t.key == pr.colorTheme
                val c = (if (p.dark) t.accentD else t.accentL).toInt()
                val sw = ui.text(if (on) "\u2713" else "", 18, 700, p.onAccent).apply {
                    gravity = Gravity.CENTER
                    background = ui.ripple(ui.rounded(c, 24, if (on) p.text else 0, 2), 24)
                    isClickable = true; isFocusable = true
                    contentDescription = "Accent ${t.label}" + if (on) ", selected" else ""
                    setOnClickListener { change { pr.colorTheme = t.key } }
                }
                r.addView(sw, LinearLayout.LayoutParams(0, ui.dp(48), 1f).apply { leftMargin = ui.dp(4); rightMargin = ui.dp(4) })
            }
            body.addView(r)
            body.addView(ui.text(Theme.of(pr.colorTheme).label, 13, 600, p.muted).apply { setPadding(ui.dp(4), 0, 0, 0) })
        }

        body.addView(ui.sectionTitle("Message density"))
        body.addView(ui.segmented(listOf("compact" to "Compact", "comfortable" to "Comfortable", "spacious" to "Spacious"), pr.density) { k -> change { pr.density = k } })
        body.addView(ui.text("Compact fits more conversations on screen. Comfortable is the default. Spacious adds room and more preview lines.", 12, 500, p.muted).apply { setPadding(ui.dp(4), 0, ui.dp(4), 0) })

        body.addView(ui.sectionTitle("Message text size"))
        val sizeRow = ui.row(12)
        val value = ui.text("${pr.fontSize} sp", 14, 700)
        val seek = SeekBar(a).apply {
            max = 8; progress = pr.fontSize - 12
            contentDescription = "Message text size"
            progressTintList = android.content.res.ColorStateList.valueOf(p.accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(p.accent)
        }
        val sample = ui.card(18, 14)
        val sampleText = ui.text("Readable, calm and comfortable. Your accent applies throughout the app.", pr.fontSize, 400)
        sample.addView(ui.text("Sample conversation", 14, 700))
        sample.addView(sampleText.apply { setPadding(0, ui.dp(6), 0, ui.dp(8)) })
        sample.addView(ui.tagLine(Tag.DEBIT, 245000))
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, v: Int, fromUser: Boolean) {
                value.text = "${v + 12} sp"; sampleText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, (v + 12).toFloat() * p.scale)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) { val v = (s?.progress ?: 2) + 12; if (v != pr.fontSize) change { pr.fontSize = v } }
        })
        sizeRow.addView(seek, ui.lp(0, ui.dp(48), 1f))
        sizeRow.addView(value)
        body.addView(sizeRow)
        body.addView(sample)
        body.addView(ui.text("Your phone's own font size setting also applies.", 12, 500, p.muted).apply { setPadding(ui.dp(4), 0, ui.dp(4), 0) })

        body.addView(ui.sectionTitle("Accessibility"))
        body.addView(ui.card(20, 0).apply {
            addView(ui.listRow("Large and simple", "Bigger text and buttons, fewer items, high contrast", R.drawable.ic_eye, Look.color(Topic.Kind.BILL),
                ui.toggle(pr.largeMode, "Large and simple") { v -> change { pr.largeMode = v } }))
        })
        body.addView(ui.text("The SMS Master icon and the ACMPro Labs logo keep their official colours whatever accent you choose.", 12, 500, p.muted).apply { setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(16)) })
    }
}

/** Settings > OTP privacy (spec 4 and 8). */
class OtpPrivacyScreen(a: MainActivity) : Screen(a) {
    private lateinit var body: LinearLayout
    override fun build(): View { val (root, b) = a.page(a.header("OTP privacy", true)); body = b; return root }
    override fun onShow() { render() }

    private fun render() {
        body.removeAllViews()
        val pr = a.prefs
        body.addView(ui.sectionTitle("Active OTP card"))
        val c = ui.card(20, 0)
        fun add(v: View) { if (c.childCount > 0) c.addView(ui.divider()); c.addView(v) }
        add(ui.listRow("Mask OTP by default", "The card shows dots until you tap the eye", 0, 0, ui.toggle(pr.otpMask, "Mask OTP by default") { pr.otpMask = it }))
        add(ui.listRow("Copy without revealing", "Copy works while the code is still hidden", 0, 0, ui.toggle(pr.otpCopyMasked, "Copy without revealing") { pr.otpCopyMasked = it }))
        add(ui.listRow("Mask on leaving the app", "Hides the code again when you switch apps or lock the phone", 0, 0, ui.toggle(pr.otpMaskOnLeave, "Mask on leaving the app") { pr.otpMaskOnLeave = it }))
        add(ui.listRow("Mask again after", if (pr.otpRemaskSecs == 0) "Never" else "${pr.otpRemaskSecs} seconds", 0, 0, chevron = true) {
            val opts = listOf(5, 10, 30, 0)
            a.choose("Mask again after", opts.map { if (it == 0) "Never" else "$it seconds" }) { pr.otpRemaskSecs = opts[it]; render() }
        })
        add(ui.listRow("If the SMS doesn't say how long", "Treat the code as valid for ${pr.otpFallbackMins} min (shown as estimated)", 0, 0, chevron = true) {
            val opts = listOf(1, 3, 5, 10)
            a.choose("Estimated validity", opts.map { "$it min" + if (it == 5) " (recommended)" else "" }) { pr.otpFallbackMins = opts[it]; render() }
        })
        body.addView(c)
        body.addView(ui.text("The timer starts when the SMS arrives, not when you copy. The sender's real expiry may differ. Dismissing the card keeps the message.", 12, 500, p.muted).apply { setPadding(ui.dp(4), 0, ui.dp(4), 0) })

        body.addView(ui.sectionTitle("Notifications and screen"))
        val n = ui.card(20, 0)
        fun addN(v: View) { if (n.childCount > 0) n.addView(ui.divider()); n.addView(v) }
        addN(ui.listRow("OTP notification", if (pr.codeAlert == "off") "Off: OTPs notify like any other message" else "A separate OTP notification with a Copy button", R.drawable.ic_bell, Look.color(Topic.Kind.CHAT),
            ui.toggle(pr.codeAlert != "off", "OTP notification") { pr.codeAlert = if (it) "notif" else "off"; render() }))
        addN(ui.listRow("Hide OTP on the lock screen", "The lock screen shows \"OTP received\" only", R.drawable.ic_lock, Look.color(Topic.Kind.BANK),
            ui.toggle(pr.otpPrivate, "Hide OTP on the lock screen") { pr.otpPrivate = it }))
        addN(ui.listRow("Copy OTP automatically", "Copied as sensitive, so the clipboard preview hides it", R.drawable.ic_copy, Palette2.violet,
            ui.toggle(pr.autoCopy, "Copy OTP automatically") { pr.autoCopy = it }))
        addN(ui.listRow("Prevent screenshots", "Blocks screenshots and screen recording of SMS Master", R.drawable.ic_shield, Look.color(Topic.Kind.CARD),
            ui.toggle(pr.screenProtect, "Prevent screenshots") { pr.screenProtect = it; a.applyLookChange() }))
        val d = pr.autoClearDays
        addN(ui.listRow("Delete expired OTP messages", if (d == 0) "Off: OTP messages are kept" else "Deletes OTP messages after $d ${if (d == 1) "day" else "days"}", R.drawable.ic_trash, Look.color(Topic.Kind.DEAL), chevron = true) {
            val opts = listOf(0, 1, 3, 7)
            a.choose("Delete expired OTP messages", opts.map { if (it == 0) "Off (keep them)" else "After $it ${if (it == 1) "day" else "days"}" }) { i ->
                if (opts[i] == 0) { pr.autoClearDays = 0; render() }
                else a.confirm("Delete OTP messages automatically?", "OTP messages older than ${opts[i]} ${if (opts[i] == 1) "day" else "days"} will be deleted from this phone. Other messages are not touched.", "Turn on") {
                    pr.autoClearDays = opts[i]; render()
                }
            }
        })
        body.addView(n)
        body.addView(ui.space(16))
    }
}

/** Settings > About (spec 9). */
class AboutScreen(a: MainActivity) : Screen(a) {
    private lateinit var body: LinearLayout
    override fun build(): View { val (root, b) = a.page(a.header("About", true)); body = b; return root }

    override fun onShow() {
        body.removeAllViews()
        val top = ui.col(6, 16, 18).apply { gravity = Gravity.CENTER_HORIZONTAL }
        top.addView(ImageView(a).apply { setImageResource(R.drawable.brand_icon); contentDescription = "SMS Master icon" }, LinearLayout.LayoutParams(ui.dp(96), ui.dp(96)))
        top.addView(ui.text("SMS Master", 24, 700).apply { gravity = Gravity.CENTER; setPadding(0, ui.dp(8), 0, 0) })
        top.addView(ui.text("Version ${SettingsScreen.version(a)}", 13, 500, p.muted).apply { gravity = Gravity.CENTER })
        top.addView(ui.text("An ACMPro Product", 15, 600).apply { gravity = Gravity.CENTER; setPadding(0, ui.dp(8), 0, 0) })
        top.addView(ImageView(a).apply {
            setImageResource(if (p.dark) R.drawable.labs_logo_dark else R.drawable.labs_logo_light)
            adjustViewBounds = true; contentDescription = "ACMPro Labs"
        }, LinearLayout.LayoutParams(ui.dp(200), LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = ui.dp(8) })
        top.addView(ui.text("Designed and developed by ACMPro Labs, India", 13, 500, p.muted).apply { gravity = Gravity.CENTER; setPadding(0, ui.dp(6), 0, 0) })
        body.addView(top)

        val promise = ui.card(20, 16).apply { gravity = Gravity.CENTER_HORIZONTAL }
        promise.addView(ui.text("Free. Offline. Private.", 15, 700, p.tag(Tag.CREDIT)).apply { gravity = Gravity.CENTER })
        promise.addView(ui.text("No ads, no tracking, no accounts. Messages are sorted on this phone and never uploaded. SMS Master has no internet permission.", 13, 500, p.muted).apply { gravity = Gravity.CENTER; setPadding(0, ui.dp(6), 0, 0) })
        body.addView(promise)

        val rows = ui.card(20, 0)
        fun add(v: View) { if (rows.childCount > 0) rows.addView(ui.divider()); rows.addView(v) }
        add(ui.listRow("Rate the app", "Opens Google Play", R.drawable.ic_tag, p.accent, chevron = true) {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${a.packageName}"))
            try { a.startActivity(i) } catch (_: Exception) { a.info("Google Play isn't available", "You can rate SMS Master on Google Play once it's listed.") }
        })
        add(ui.listRow("Contact us", SettingsScreen.FEEDBACK_EMAIL, R.drawable.ic_send, Look.color(Topic.Kind.CHAT), chevron = true) { ReportIssueScreen.mail(a, "SMS Master feedback (${SettingsScreen.version(a)})", "") })
        add(ui.listRow("Report an issue", "Best-effort support", R.drawable.ic_shield, Look.color(Topic.Kind.BILL), chevron = true) { a.push(ReportIssueScreen(a)) })
        add(ui.listRow("Privacy policy", "What stays on your phone", R.drawable.ic_lock, Look.color(Topic.Kind.BANK), chevron = true) { a.push(TextPageScreen(a, "Privacy policy", PRIVACY)) })
        add(ui.listRow("Open-source licences", "Third-party notices", R.drawable.ic_folder, Look.color(Topic.Kind.CARD), chevron = true) { a.push(TextPageScreen(a, "Open-source licences", LICENCES)) })
        add(ui.listRow("What's new", "Release notes", R.drawable.ic_bolt, Look.color(Topic.Kind.TRAVEL), chevron = true) { a.push(TextPageScreen(a, "What's new", WHATS_NEW)) })
        body.addView(rows)
        body.addView(ui.text("\u00A9 2026 ACMPro", 12, 500, p.muted).apply { gravity = Gravity.CENTER; setPadding(0, ui.dp(8), 0, ui.dp(20)) })
    }

    companion object {
        val PRIVACY = """
SMS Master processes your messages on this phone only.

What it reads: your SMS and MMS, because it is your default SMS app, and your contacts' names, if you allow it, to show who a message is from.

What it works out: categories, tags, OTPs, amounts, bills and reminders are worked out on the phone with fixed rules. No AI service and no cloud is used.

What leaves the phone: nothing, unless you choose to. SMS Master has no internet permission and no advertising, analytics or tracking code. Messages you send go through your mobile carrier as normal SMS. A backup or CSV export goes only to the place you pick. Feedback opens your own mail app with a draft you can edit; it never includes your messages, OTPs, account details or contacts.

Your controls: Settings > Data lets you back up, restore, rebuild the index or delete the data worked out from your messages. Uninstalling the app removes everything it stored. Your messages themselves stay in the phone's SMS store.

Contact: ${SettingsScreen.FEEDBACK_EMAIL}
""".trim()

        val LICENCES = """
SMS Master is built with the Android platform and the Kotlin standard library.

Kotlin standard library, Copyright JetBrains s.r.o. and Kotlin Programming Language contributors. Licensed under the Apache License, Version 2.0. You may obtain a copy of the licence at apache.org/licenses/LICENSE-2.0.

The SMS Master icon, the ACMPro and ACMPro Labs names and logos are the property of ACMPro and are not covered by any open-source licence.
""".trim()

        val WHATS_NEW = """
Version 1.0.0

A fresh SMS Master, built from the new design.

• Four tabs: Inbox, Finance, Reminders and Settings.
• The active OTP is pinned at the top of the inbox: masked by default, with an eye to reveal, Copy, a countdown from when it arrived, and Dismiss.
• Categories: Personal, Transactions, Bills, Travel, Deliveries, OTP, Offers, Spam, Starred and Archived.
• Filters by keyword, sender, date, message type, amount, SIM and status. Save any filter as a Smart Folder.
• Every bank message shows a tag: Credit, Debit, Refund, Bill due, Failed or Reversal, with its signed amount.
• Reminders for bills, card dues, trips and deliveries, with Complete and Dismiss.
• Appearance: System, Light, Dark or AMOLED; six accents; Compact, Comfortable or Spacious messages; text size 12 to 20 sp.
• No overlay permission and no internet permission.
""".trim()
    }
}

/** A plain page of text: privacy policy, licences, release notes. */
class TextPageScreen(a: MainActivity, private val title: String, private val text: String) : Screen(a) {
    override fun build(): View {
        val (root, b) = a.page(a.header(title, true))
        b.addView(ui.card(20, 18).apply { addView(ui.text(text, 14, 400).apply { setTextIsSelectable(true) }) })
        b.addView(ui.space(20))
        return root
    }
}

/** Report an issue: an editable draft in the user's own mail app. Never includes SMS, OTPs, accounts or contacts. */
class ReportIssueScreen(a: MainActivity) : Screen(a) {
    override val usesKeyboard = true
    private var kind = "Incorrect classification"

    override fun build(): View {
        val (root, b) = a.page(a.header("Report an issue", true))
        b.addView(ui.text("Feedback is welcome. Support is best-effort, and a reply isn't always possible. Please don't include real OTPs, account numbers or message text.", 13, 500, p.muted).apply { setPadding(ui.dp(4), 0, ui.dp(4), ui.dp(4)) })
        b.addView(ui.sectionTitle("What went wrong"))
        val kinds = listOf("Incorrect classification", "OTP detection", "Sending or receiving", "Crash", "Performance", "Other")
        val kindRow = ui.listRow(kind, "Tap to change", 0, 0, chevron = true)
        kindRow.setOnClickListener {
            a.choose("What went wrong", kinds) { i -> kind = kinds[i]; ((kindRow.getChildAt(0) as LinearLayout).getChildAt(0) as android.widget.TextView).text = kind }
        }
        kindRow.background = ui.ripple(ui.rounded(p.surface, 16), 16); kindRow.isClickable = true
        b.addView(kindRow)
        b.addView(ui.sectionTitle("Describe it"))
        val desc = EditText(a).apply {
            hint = "What happened, and what you expected"
            setTextColor(p.text); setHintTextColor(p.muted); textSize = 15f
            background = ui.rounded(p.surface, 16, p.line, 1); setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12))
            minLines = 4; gravity = Gravity.TOP
        }
        b.addView(desc)
        val diag = CheckBox(a).apply {
            text = "Include app version, phone model and Android version"; isChecked = true
            setTextColor(p.text); buttonTintList = android.content.res.ColorStateList.valueOf(p.accent)
        }
        b.addView(diag)
        b.addView(ui.primaryButton("Prepare email") {
            val text = desc.text.toString().trim()
            if (text.isEmpty()) { a.toast("Add a short description first"); return@primaryButton }
            val info = if (diag.isChecked) "\n\n---\nSMS Master ${SettingsScreen.version(a)}\nAndroid ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\nPhone: ${Build.MANUFACTURER} ${Build.MODEL}" else ""
            mail(a, "SMS Master issue: $kind", "Category: $kind\n\n$text$info")
        })
        b.addView(ui.text("Your mail app opens with the draft. You can edit it, and nothing is sent until you send it.", 12, 500, p.muted).apply { setPadding(ui.dp(4), 0, ui.dp(4), ui.dp(20)) })
        return root
    }

    companion object {
        fun mail(a: MainActivity, subject: String, body: String) {
            val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
                .putExtra(Intent.EXTRA_EMAIL, arrayOf(SettingsScreen.FEEDBACK_EMAIL))
                .putExtra(Intent.EXTRA_SUBJECT, subject)
                .putExtra(Intent.EXTRA_TEXT, body)
            try { a.startActivity(i) }
            catch (_: Exception) {
                Clip.copyPlain(a, SettingsScreen.FEEDBACK_EMAIL)
                a.info("No mail app found", "Email ${SettingsScreen.FEEDBACK_EMAIL}. The address is copied.")
            }
        }
    }
}
