package `in`.acmpro.smsmaster.screens

import android.app.KeyguardManager
import android.content.Intent
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.Screen
import `in`.acmpro.smsmaster.core.Topic
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.data.Changes
import `in`.acmpro.smsmaster.data.Db
import `in`.acmpro.smsmaster.data.Indexer
import `in`.acmpro.smsmaster.data.SmsStore
import `in`.acmpro.smsmaster.work.ImportResult
import `in`.acmpro.smsmaster.work.Importer
import `in`.acmpro.smsmaster.work.NeedPassphrase
import `in`.acmpro.smsmaster.work.UnknownFormat
import `in`.acmpro.smsmaster.work.WrongPassphrase
import `in`.acmpro.smsmaster.ui.Palette
import `in`.acmpro.smsmaster.ui.Theme

class SettingsScreen(a: MainActivity) : Screen(a) {
    private lateinit var body: LinearLayout

    override fun build(): View {
        val (root, b) = a.page(a.header("Settings", true))
        body = b
        return root
    }

    override fun onShow() { render() }

    private fun render() {
        body.removeAllViews()
        val pr = a.prefs

        // OTP alerts
        body.addView(ui.sectionTitle("OTP alerts"))
        val codeCard = ui.card(20, 16)
        val help = ui.text("", 13, 500, p.muted).apply { setPadding(ui.dp(2), ui.dp(10), ui.dp(2), 0) }
        fun helpText(k: String) = when (k) {
            "off" -> "OTPs arrive as normal messages."
            "popup" -> "A slim banner at the top of the screen. The OTP stays hidden until you tap it."
            else -> "A notification with a Copy OTP button. The OTP shows in large type once the phone is unlocked."
        }
        help.text = helpText(pr.codeAlert)
        codeCard.addView(ui.segmented(listOf("off" to "Off", "notif" to "Notification", "popup" to "Pop-up"), pr.codeAlert) { k ->
            pr.codeAlert = k; help.text = helpText(k)
            if (k == "popup" && !Settings.canDrawOverlays(a)) askOverlay()
            render()
        })
        codeCard.addView(help)
        body.addView(codeCard)

        val alerts = ui.card(20, 0)
        if (pr.codeAlert == "popup") {
            val ok = Settings.canDrawOverlays(a)
            alerts.addView(ui.listRow("Display over other apps", if (ok) "Allowed" else "Not allowed yet. The notification is used instead.",
                R.drawable.ic_eye, if (ok) p.green else p.amber, ui.softButton(if (ok) "Preview" else "Allow") { if (ok) CodesScreen.preview(a) else askOverlay() }))
            alerts.addView(ui.divider())
            val secs = pr.otpBannerSecs
            alerts.addView(ui.listRow("Banner hides after", "$secs seconds", R.drawable.ic_clock, Look.color(Topic.Kind.TRAVEL), chevron = true) {
                val opts = listOf(5, 6, 7, 8, 10, 15)
                a.choose("Banner hides after", opts.map { "$it seconds" }) { pr.otpBannerSecs = opts[it]; render() }
            })
            alerts.addView(ui.divider())
        }
        alerts.addView(ui.listRow("Keep OTP private", "Off the lock screen and out of notification previews. Unlock to see it.", R.drawable.ic_shield, Look.color(Topic.Kind.BANK),
            ui.toggle(pr.otpPrivate, "Keep OTP private") { pr.otpPrivate = it }))
        alerts.addView(ui.divider())
        alerts.addView(ui.listRow("Copy OTP automatically", "Copied as sensitive, so it stays hidden in the clipboard preview", R.drawable.ic_copy, Palette2.violet,
            ui.toggle(pr.autoCopy, "Copy OTP automatically") { pr.autoCopy = it }))
        alerts.addView(ui.divider())
        val d = pr.autoClearDays
        alerts.addView(ui.listRow("Clear old OTPs", if (d == 0) "Never" else "After $d ${if (d == 1) "day" else "days"}", R.drawable.ic_clock, Look.color(Topic.Kind.BILL), chevron = true) {
            val opts = listOf(0, 1, 3, 7)
            a.choose("Clear old OTPs", opts.map { if (it == 0) "Never" else "After $it ${if (it == 1) "day" else "days"}" }) { pr.autoClearDays = opts[it]; render() }
        })
        alerts.addView(ui.divider())
        alerts.addView(ui.listRow("Hide message text in notifications", "Shows \"New message\" instead of the text", R.drawable.ic_bell, Look.color(Topic.Kind.CARD),
            ui.toggle(pr.hidePreviews, "Hide message text in notifications") { pr.hidePreviews = it }))
        alerts.addView(ui.divider())
        alerts.addView(ui.listRow("Notification sounds", "Choose per group: People, Updates, Deals, OTP, Reminders", R.drawable.ic_bell, Look.color(Topic.Kind.CHAT), chevron = true) {
            a.launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.packageName)) { _, _ -> }
        })
        body.addView(alerts)

        // Money
        body.addView(ui.sectionTitle("Money"))
        val money = ui.card(20, 0)
        val rd = pr.reminderDays
        money.addView(ui.listRow("Due date reminders", if (rd == 0) "Off" else "A quiet notification $rd ${if (rd == 1) "day" else "days"} before a card or bill is due",
            R.drawable.ic_bell, Look.color(Topic.Kind.CARD), chevron = true) {
            val opts = listOf(0, 1, 2, 3)
            a.choose("Due date reminders", opts.map { if (it == 0) "Off" else "$it ${if (it == 1) "day" else "days"} before" }) { pr.reminderDays = opts[it]; render() }
        })
        body.addView(money)

        // 0.8: Money tab parts worked out from messages. Each can be hidden if it isn't useful or reads wrong.
        body.addView(ui.sectionTitle("On the Money tab"))
        val shows = ui.card(20, 0)
        class Part(val title: String, val sub: String, val get: () -> Boolean, val put: (Boolean) -> Unit)
        val parts = listOf(
            Part("Spending by category", "The donut chart of a month's spends", { pr.moneyShowSpending }, { pr.moneyShowSpending = it }),
            Part("Top payees", "Your five biggest payees, against the month before", { pr.moneyShowPayees }, { pr.moneyShowPayees = it }),
            Part("Bank balances", "Latest balance per account from bank messages", { pr.moneyShowBalances }, { pr.moneyShowBalances = it }),
            Part("Credit cards", "Card statements, amounts due and payments", { pr.moneyShowCards }, { pr.moneyShowCards = it }),
            Part("Upcoming bills", "Bills and EMIs with a due date", { pr.moneyShowBills }, { pr.moneyShowBills = it }),
            Part("By month", "Spent and received per month", { pr.moneyShowMonths }, { pr.moneyShowMonths = it }))
        for ((i, part) in parts.withIndex()) {
            if (i > 0) shows.addView(ui.divider())
            shows.addView(ui.listRow(part.title, part.sub, 0, 0, ui.toggle(part.get(), "Show ${part.title}") { v -> part.put(v) }))
        }
        shows.addView(ui.divider())
        shows.addView(ui.text("These are read from your messages and can be wrong. Hiding one keeps its data, so turning it back on shows it again.", 12, 500, p.muted).apply {
            setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(12))
        })
        body.addView(shows)

        // Links
        body.addView(ui.sectionTitle("Links"))
        val links = ui.card(20, 0)
        links.addView(ui.listRow("Ask before opening any link", "Links that look risky always show a warning first. Turn this on to see where every link goes before it opens.",
            R.drawable.ic_shield, Look.color(Topic.Kind.BANK), ui.toggle(pr.confirmAllLinks, "Ask before opening any link") { pr.confirmAllLinks = it }))
        body.addView(links)

        // Data
        body.addView(ui.sectionTitle("Your data"))
        val data = ui.card(20, 0)
        data.addView(ui.listRow("Backup and restore", pr.lastBackupAt.let { if (it > 0) "Last backup ${Fmt.ago(it)}" else "No backup yet" }, R.drawable.ic_backup, Look.color(Topic.Kind.BANK), chevron = true) { a.push(BackupScreen(a)) })
        data.addView(ui.divider())
        data.addView(ui.listRow("Import messages", "From an SMS Backup & Restore or SMS Import / Export file", R.drawable.ic_import, Look.color(Topic.Kind.CARD), chevron = true) { Imports.pickAndImport(a) { render() } })
        data.addView(ui.divider())
        data.addView(ui.listRow("Sort this phone's messages again", "Reads all messages on the phone. Your Move to choices are kept.", R.drawable.ic_move, Look.color(Topic.Kind.TRAVEL), chevron = true) { reindex() })
        data.addView(ui.divider())
        data.addView(ui.listRow("Spam", "Flagged senders, blocked senders and words", R.drawable.ic_block, Look.color(Topic.Kind.DEAL), chevron = true) { a.push(QuietScreen(a)) })
        body.addView(data)

        // Look
        body.addView(ui.sectionTitle("Look"))
        val look = ui.card(20, 0)
        val themeBox = ui.col(10, 16, 14)
        themeBox.addView(ui.row(12).apply {
            addView(ui.tile(R.drawable.ic_tag, p.accent, 36, 11, p.onAccent))
            addView(ui.text("Colour theme", 14, 700))
        })
        if (pr.largeMode) themeBox.addView(ui.text("Large and simple uses High contrast. Turn it off to pick another theme.", 12, 500, p.muted))
        else {
            val names = Theme.values().toList()
            for (rowStart in names.indices step 3) {
                val r = ui.row(8)
                for (t in names.subList(rowStart, minOf(rowStart + 3, names.size))) r.addView(swatch(t, t.key == pr.colorTheme), ui.lp(0, ui.wrap(), 1f))
                themeBox.addView(r)
            }
        }
        look.addView(themeBox)
        look.addView(ui.divider())
        val mode = ui.col(10, 16, 14)
        mode.addView(ui.row(12).apply {
            addView(ui.tile(R.drawable.ic_moon, Look.color(Topic.Kind.PHONE), 36, 11))
            addView(ui.text("Light or dark", 14, 700))
        })
        mode.addView(ui.segmented(listOf("system" to "Phone", "light" to "Light", "dark" to "Dark"), pr.theme) { k -> pr.theme = k; a.applyLookChange() })
        look.addView(mode)
        if (!pr.largeMode) {
            look.addView(ui.divider())
            val dens = ui.col(10, 16, 14)
            dens.addView(ui.row(12).apply {
                addView(ui.tile(R.drawable.ic_nav_inbox, Look.color(Topic.Kind.CARD), 36, 11))
                addView(ui.text("Message list", 14, 700))
            })
            dens.addView(ui.segmented(listOf("compact" to "Compact", "comfortable" to "Comfortable"), pr.density) { k -> pr.density = k; a.applyLookChange() })
            look.addView(dens)
        }
        look.addView(ui.divider())
        look.addView(ui.listRow("Large and simple", "Bigger text and buttons, fewer items, no hidden gestures, high contrast", R.drawable.ic_eye, Look.color(Topic.Kind.BILL),
            ui.toggle(pr.largeMode, "Large and simple") { pr.largeMode = it; a.applyLookChange() }))
        look.addView(ui.divider())
        look.addView(ui.listRow("App lock", "Ask for your fingerprint, face or screen lock", R.drawable.ic_shield, Look.color(Topic.Kind.BANK),
            ui.toggle(pr.appLock, "App lock") { on ->
                if (on && a.getSystemService(KeyguardManager::class.java)?.isDeviceSecure != true) {
                    a.info("Set a screen lock first", "App lock uses your phone's screen lock. Add a PIN, pattern or password in your phone's settings, then turn this on.")
                    render()
                } else { pr.appLock = on; a.applyLookChange() }
            }))
        body.addView(look)

        // SMS app
        body.addView(ui.sectionTitle("SMS app"))
        val sms = ui.card(20, 0)
        val def = a.isDefaultSms()
        sms.addView(ui.listRow("Default SMS app", if (def) "SMS Master receives and sends your messages" else "Another app is the SMS app right now",
            R.drawable.ic_chat, if (def) p.green else p.amber, if (def) null else ui.softButton("Switch") { a.requestDefault { render() } }))
        body.addView(sms)

        // About
        body.addView(ui.sectionTitle("About"))
        val about = ui.card(20, 18)
        about.addView(ui.row(12).apply {
            addView(ui.tile(R.drawable.ic_chat, p.accent, 44, 14, p.onAccent))
            addView(ui.col(2).apply {
                addView(ui.text("SMS Master", 17, 800))
                addView(ui.text("Version ${version()}", 13, 600, p.muted))
            })
        })
        about.addView(ui.text("An ACMPro product", 14, 700).apply { setPadding(0, ui.dp(14), 0, 0) })
        about.addView(ui.text("Developed by Arvindh Chandramohan, ACMPro.in", 13, 500, p.muted).apply { setPadding(0, ui.dp(4), 0, 0) })
        about.addView(ui.text("All your messages and data stay on this phone. SMS Master has no internet access.", 13, 500, p.muted).apply { setPadding(0, ui.dp(10), 0, 0) })
        body.addView(about)
        // Feedback goes through the phone's own mail app, so SMS Master still needs no internet access.
        val fb = ui.card(20, 0)
        fb.addView(ui.listRow("Send feedback", "Ideas, feature requests or problems: email $FEEDBACK_EMAIL", R.drawable.ic_send, p.accent, chevron = true) { sendFeedback() })
        body.addView(fb)
        body.addView(ui.space(24))
    }

    private fun sendFeedback() {
        val info = "\n\n---\nSMS Master ${version()}\nAndroid ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})\nPhone: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"
        val i = Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:"))
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(FEEDBACK_EMAIL))
            .putExtra(Intent.EXTRA_SUBJECT, "SMS Master feedback (${version()})")
            .putExtra(Intent.EXTRA_TEXT, info)
        try { a.startActivity(i) }
        catch (_: Exception) {
            `in`.acmpro.smsmaster.msg.Clip.copyPlain(a, FEEDBACK_EMAIL)
            a.info("No mail app found", "Email your feedback to $FEEDBACK_EMAIL. The address is copied.")
        }
    }

    companion object { const val FEEDBACK_EMAIL = "support@acmpro.in" }

    private fun version(): String = try { a.packageManager.getPackageInfo(a.packageName, 0).versionName ?: "" } catch (_: Exception) { "" }

    private fun swatch(t: Theme, on: Boolean): View {
        val tp = Palette(p.dark, t)
        val box = ui.col(6, 6, 10).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            background = ui.ripple(ui.rounded(if (on) p.accentSoft else p.surface2, 14, if (on) p.accent else 0, 2), 14)
            isClickable = true; isFocusable = true
            contentDescription = t.label + if (on) ", selected" else ""
            setOnClickListener { a.prefs.colorTheme = t.key; a.applyLookChange() }
        }
        val dots = ui.row(0).apply { gravity = Gravity.CENTER }
        val d1 = View(a).apply { background = ui.rounded(tp.accent, 12) }
        val d2 = View(a).apply { background = ui.rounded(tp.accent2, 12, if (t == Theme.CONTRAST) p.line else 0, 1) }
        dots.addView(d1, LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)))
        dots.addView(d2, LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)).apply { leftMargin = -ui.dp(6) })
        box.addView(dots)
        box.addView(ui.text(t.label, 12, 700, p.text, 1).apply { gravity = Gravity.CENTER })
        return box
    }

    private fun askOverlay() {
        a.confirm("Allow the OTP banner", "Android asks you to allow \"Display over other apps\" for SMS Master. Until then, OTPs show as a notification.", "Open settings") {
            a.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + a.packageName))) { _, _ -> render() }
        }
    }

    private fun reindex() {
        val dlg = a.dialog().setTitle("Sorting messages").setMessage("Reading messages on this phone…").setCancelable(false).show()
        Bg.run {
            Indexer(a).run { pr -> Bg.ui { dlg.setMessage(if (pr.done) "Reading money and plans…" else "Read ${pr.read} of ${pr.total}") } }
            Db.get(a).clearDerived(); `in`.acmpro.smsmaster.data.Derive.all(a)
            Bg.ui { dlg.dismiss(); a.toast("Messages sorted") }
        }
    }
}

object Palette2 { const val violet = 0xFF8B5CF6.toInt() }

/** File import flow shared by Setup and Settings. */
object Imports {
    fun pickAndImport(a: MainActivity, done: (ImportResult?) -> Unit) {
        if (!a.isDefaultSms()) {
            a.info("Make SMS Master your SMS app first", "Android only lets the default SMS app add messages. Switch in Settings > SMS app, then import.")
            done(null); return
        }
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/octet-stream", "application/zip", "text/xml", "application/xml", "*/*"))
        a.launch(i) { res, data ->
            val uri = data?.data
            if (res != android.app.Activity.RESULT_OK || uri == null) { done(null); return@launch }
            run(a, uri, null, done)
        }
    }

    fun run(a: MainActivity, uri: android.net.Uri, pass: CharArray?, done: (ImportResult?) -> Unit) {
        val dlg = a.dialog().setTitle("Importing").setMessage("Reading the file…").setCancelable(false).show()
        Bg.run {
            try {
                val r = Importer.run(a, uri, pass) { n -> Bg.ui { dlg.setMessage("Added $n messages…") } }
                Indexer(a).run { }
                Changes.fire()
                Bg.ui {
                    dlg.dismiss()
                    val extra = if (r.mmsSkipped > 0) "\n\n${r.mmsSkipped} picture messages in the file were left out. Picture messages come in a later version." else ""
                    a.info("Import finished", "${r.kind}: added ${r.added} messages. ${r.skipped} were already on this phone.$extra")
                    done(r)
                }
            } catch (e: Exception) {
                Bg.ui {
                    dlg.dismiss()
                    when (e) {
                        is NeedPassphrase, is WrongPassphrase -> a.ask(if (e is WrongPassphrase) "Wrong passphrase. Try again" else "This file is locked", "Enter the passphrase used when the backup was made.", "Passphrase", secret = true) { s ->
                            if (s.isNotEmpty()) run(a, uri, s.toCharArray(), done) else done(null)
                        }
                        is UnknownFormat -> { a.info("Can't read this file", "SMS Master reads its own .smsm backups, SMS Backup & Restore XML files and SMS Import / Export zip files."); done(null) }
                        else -> { android.util.Log.e("SMSM", "import", e); a.info("Import stopped", e.message ?: "Something went wrong while reading the file."); done(null) }
                    }
                }
            }
        }
    }

    @Suppress("unused") private fun keep(d: Db?, s: SmsStore?, t: TextView?) = Unit
}
