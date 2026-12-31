package `in`.acmpro.smsmaster.screens

import android.app.KeyguardManager
import android.content.Intent
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.ImageView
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
        val (root, b) = a.page(a.header("Settings", false))
        body = b
        return root
    }

    override fun onShow() { render() }

    private fun card(vararg rows: View): LinearLayout {
        val c = ui.card(20, 0)
        for ((i, r) in rows.withIndex()) { if (i > 0) c.addView(ui.divider()); c.addView(r) }
        return c
    }

    private fun render() {
        body.removeAllViews()
        val pr = a.prefs

        // Product card
        val prod = ui.row(14, 16, 14).apply { background = ui.rounded(p.surface, 20) }
        prod.addView(ImageView(a).apply { setImageResource(R.drawable.brand_icon); contentDescription = "SMS Master icon" }, LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)))
        prod.addView(ui.col(2).apply {
            addView(ui.text("SMS Master", 17, 700))
            addView(ui.text("An ACMPro Product", 13, 500, p.muted))
        }, ui.lp(0, ui.wrap(), 1f))
        body.addView(prod)

        body.addView(ui.sectionTitle("Personalise"))
        val mode = when (pr.theme) { "light" -> "Light"; "dark" -> "Dark"; "amoled" -> "AMOLED"; else -> "System" }
        body.addView(card(
            ui.listRow("Appearance", "$mode \u2022 ${Theme.of(pr.colorTheme).label} \u2022 ${pr.density.replaceFirstChar { it.uppercase() }} \u2022 ${pr.fontSize} sp", R.drawable.ic_tag, p.accent, chevron = true) { a.push(AppearanceScreen(a)) },
            ui.listRow("OTP privacy", (if (pr.otpMask) "Masked" else "Shown") + " \u2022 re-mask " + (if (pr.otpRemaskSecs == 0) "never" else "after ${pr.otpRemaskSecs} s") + " \u2022 fallback ${pr.otpFallbackMins} min", R.drawable.ic_shield, Look.color(Topic.Kind.BANK), chevron = true) { a.push(OtpPrivacyScreen(a)) }
        ))

        body.addView(ui.sectionTitle("Messages"))
        val def = a.isDefaultSms()
        body.addView(card(
            ui.listRow("Default SMS app", if (def) "SMS Master receives and sends your messages" else "Another app is the SMS app right now",
                R.drawable.ic_chat, if (def) p.green else p.amber, if (def) null else ui.softButton("Switch") { a.requestDefault { render() } }),
            ui.listRow("Hide message text in notifications", "Shows \"New message\" instead of the text", R.drawable.ic_bell, Look.color(Topic.Kind.CARD),
                ui.toggle(pr.hidePreviews, "Hide message text in notifications") { pr.hidePreviews = it }),
            ui.listRow("Notification sounds", "Per group: People, Updates, Deals, OTP, Reminders", R.drawable.ic_bell, Look.color(Topic.Kind.CHAT), chevron = true) {
                a.launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.packageName)) { _, _ -> }
            },
            ui.listRow("Smart Folders", "${SmartFolders.all(a).size} saved searches", R.drawable.ic_folder, Look.color(Topic.Kind.TRAVEL), chevron = true) { a.push(SmartFoldersScreen(a)) },
            ui.listRow("Spam and blocking", "Flagged senders, blocked senders and words", R.drawable.ic_block, Look.color(Topic.Kind.DEAL), chevron = true) { a.push(QuietScreen(a)) },
            ui.listRow("Ask before opening any link", "Risky links always warn first. Turn this on to check every link.", R.drawable.ic_shield, Look.color(Topic.Kind.BANK),
                ui.toggle(pr.confirmAllLinks, "Ask before opening any link") { pr.confirmAllLinks = it })
        ))

        body.addView(ui.sectionTitle("Finance and reminders"))
        val rd = pr.reminderDays
        val shows = ui.card(20, 0)
        shows.addView(ui.listRow("Due date reminders", if (rd == 0) "Off" else "A quiet notification $rd ${if (rd == 1) "day" else "days"} before a card or bill is due",
            R.drawable.ic_bell, Look.color(Topic.Kind.CARD), chevron = true) {
            val opts = listOf(0, 1, 2, 3)
            a.choose("Due date reminders", opts.map { if (it == 0) "Off" else "$it ${if (it == 1) "day" else "days"} before" }) { pr.reminderDays = opts[it]; render() }
        })
        class Part(val title: String, val sub: String, val get: () -> Boolean, val put: (Boolean) -> Unit)
        val parts = listOf(
            Part("Spending by category", "The donut chart of a month's spends", { pr.moneyShowSpending }, { pr.moneyShowSpending = it }),
            Part("Top payees", "Your biggest payees, against the month before", { pr.moneyShowPayees }, { pr.moneyShowPayees = it }),
            Part("Bank balances", "Latest balance per account from bank messages", { pr.moneyShowBalances }, { pr.moneyShowBalances = it }),
            Part("Credit cards", "Card statements, amounts due and payments", { pr.moneyShowCards }, { pr.moneyShowCards = it }),
            Part("Upcoming bills", "Bills and EMIs with a due date", { pr.moneyShowBills }, { pr.moneyShowBills = it }),
            Part("By month", "Detected credits and debits per month", { pr.moneyShowMonths }, { pr.moneyShowMonths = it }))
        for (part in parts) {
            shows.addView(ui.divider())
            shows.addView(ui.listRow(part.title, part.sub, 0, 0, ui.toggle(part.get(), "Show ${part.title}") { v -> part.put(v) }))
        }
        shows.addView(ui.divider())
        shows.addView(ui.text("Finance figures are read from your messages. They are signals, not bank records, and can be wrong. Hiding a part keeps its data.", 12, 500, p.muted).apply {
            setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(12))
        })
        body.addView(shows)

        body.addView(ui.sectionTitle("Data"))
        body.addView(card(
            ui.listRow("Local backup and restore", pr.lastBackupAt.let { if (it > 0) "Last backup ${Fmt.ago(it)}" else "No backup yet" }, R.drawable.ic_backup, Look.color(Topic.Kind.BANK), chevron = true) { a.push(BackupScreen(a)) },
            ui.listRow("Import messages", "From an SMS Backup & Restore or SMS Import / Export file", R.drawable.ic_import, Look.color(Topic.Kind.CARD), chevron = true) { Imports.pickAndImport(a) { render() } },
            ui.listRow("Rebuild the index", "Reads all messages on the phone again. Your own corrections are kept.", R.drawable.ic_move, Look.color(Topic.Kind.TRAVEL), chevron = true) { reindex() },
            ui.listRow("Delete worked-out data", "Clears Finance and Reminders data read from messages. Your SMS stay.", R.drawable.ic_trash, Look.color(Topic.Kind.DEAL), chevron = true) { clearDerived() }
        ))

        body.addView(ui.sectionTitle("Security"))
        body.addView(card(
            ui.listRow("App lock", "Ask for your fingerprint, face or screen lock", R.drawable.ic_lock, Look.color(Topic.Kind.BANK),
                ui.toggle(pr.appLock, "App lock") { on ->
                    if (on && a.getSystemService(KeyguardManager::class.java)?.isDeviceSecure != true) {
                        a.info("Set a screen lock first", "App lock uses your phone's screen lock. Add a PIN, pattern or password in your phone's settings, then turn this on.")
                        render()
                    } else { pr.appLock = on; a.applyLookChange() }
                })
        ))

        body.addView(ui.sectionTitle("App"))
        body.addView(card(
            ui.listRow("About", "Version ${version(a)}", R.drawable.ic_chat, p.accent, chevron = true) { a.push(AboutScreen(a)) },
            ui.listRow("Report an issue", "Opens a draft in your mail app. Nothing is sent without you.", R.drawable.ic_send, Look.color(Topic.Kind.CHAT), chevron = true) { a.push(ReportIssueScreen(a)) },
            ui.listRow("Replay splash", "Preview the opening animation", R.drawable.ic_bolt, Look.color(Topic.Kind.BILL), chevron = true) { a.replaySplash() },
            ui.listRow("Setup and permissions", "Default SMS app, contacts and notifications", R.drawable.ic_settings, Look.color(Topic.Kind.PHONE), chevron = true) { a.push(SetupScreen(a)) }
        ))
        body.addView(ui.space(24))
    }

    private fun reindex() {
        val dlg = a.dialog().setTitle("Rebuilding the index").setMessage("Reading messages on this phone…").setCancelable(false).show()
        Bg.run {
            Indexer(a).run { pr -> Bg.ui { dlg.setMessage(if (pr.done) "Reading finance and reminders…" else "Read ${pr.read} of ${pr.total}") } }
            Db.get(a).clearDerived(); `in`.acmpro.smsmaster.data.Derive.all(a)
            Changes.fire()
            Bg.ui { dlg.dismiss(); a.toast("Index rebuilt") }
        }
    }

    private fun clearDerived() {
        a.confirm("Delete worked-out data?", "Finance figures, bills and reminders read from your messages are cleared. Your messages are not touched. You can rebuild them any time with Rebuild the index.", "Delete") {
            Bg.run { Db.get(a).clearDerived(); a.prefs.extractedV4 = true; Changes.fire(); Bg.ui { a.toast("Worked-out data deleted"); render() } }
        }
    }

    companion object {
        const val FEEDBACK_EMAIL = "support@acmpro.in"
        fun version(a: MainActivity): String = try { a.packageManager.getPackageInfo(a.packageName, 0).versionName ?: "" } catch (_: Exception) { "" }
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
