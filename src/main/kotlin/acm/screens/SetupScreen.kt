package `in`.acmpro.smsmaster.screens

import android.Manifest
import android.os.Build
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.Screen
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.data.Changes
import `in`.acmpro.smsmaster.data.Contacts
import `in`.acmpro.smsmaster.data.Indexer

/**
 * First run. Messages that SMS Organizer (or any other SMS app) received already sit in the
 * phone's shared SMS store, so step 2 simply reads and sorts them. Step 3 adds an older backup file.
 */
class SetupScreen(a: MainActivity) : Screen(a) {
    private lateinit var body: LinearLayout
    private var reading = false
    private var progress: Indexer.Progress? = null
    private var importLine: String? = null

    override fun build(): View {
        val root = ui.col()
        val (scrollRoot, b) = a.page(ui.space(8))
        body = b
        root.addView(scrollRoot, ui.lp(ui.match(), 0, 1f))
        return root
    }

    override fun onShow() { render() }

    private fun render() {
        body.removeAllViews()
        body.addView(ui.tile(R.drawable.ic_chat, p.accent, 64, 20).apply { layoutParams = ui.lp(ui.dp(64), ui.dp(64)) })
        body.addView(ui.h1("Bring your messages home"))
        body.addView(ui.text("Three short steps. Everything stays on this phone: SMS Master has no internet access.", 15, 500, p.muted))

        val isDefault = a.isDefaultSms()
        body.addView(step(1, "Set as default SMS app",
            if (isDefault) "Done. SMS Master now receives and sends your texts." else "Android lets only the default SMS app receive texts, send them and keep your history tidy.",
            done = isDefault,
            action = if (isDefault) null else ("Make default" to { makeDefault() })))

        val pr = progress
        val readDone = pr?.done == true
        val readSub = when {
            pr == null && !isDefault -> "Available after step 1."
            pr == null -> "Reads the messages already on this phone, including those SMS Organizer received, and sorts them."
            pr.done -> "Read ${pr.read} messages: ${pr.people} from people, ${pr.updates} updates, ${pr.deals} deals, ${pr.codes} recent OTPs."
            else -> "Reading ${pr.read} of ${pr.total}…"
        }
        val s2 = step(2, "Read messages on this phone", readSub, done = readDone,
            action = if (isDefault && pr == null && !reading) ("Start" to { readPhone() }) else null)
        if (pr != null && !pr.done) {
            val bar = ui.progress() as ProgressBar
            bar.max = maxOf(1, pr.total); bar.progress = pr.read
            s2.addView(bar, ui.lp(ui.match(), ui.dp(6)).apply { topMargin = ui.dp(10) })
        }
        body.addView(s2)

        body.addView(step(3, "Add a backup file (optional)",
            importLine ?: "Have an export from another SMS app? SMS Master reads SMS Backup & Restore XML files, SMS Import / Export zip files and its own .smsm backups.",
            done = importLine != null,
            action = if (isDefault && readDone) ("Choose file" to { pickFile() }) else null))

        val warn = ui.card(18, 14, p.amberSoft)
        warn.addView(ui.text("Keep SMS Organizer installed until you have checked your messages here.", 14, 600, p.amberText))
        body.addView(warn)

        body.addView(ui.space(4))
        val canFinish = readDone || (!isDefault && progress == null)
        body.addView(ui.primaryButton(if (readDone) "Open my inbox" else "Skip for now") {
            if (reading) { a.toast("Still reading your messages"); return@primaryButton }
            if (!readDone) a.confirm("Skip setup?", "SMS Master can show your messages, but it can't receive or send texts until it's your default SMS app. You can switch later in Settings.", "Skip") { a.finishSetup() }
            else a.finishSetup()
        })
        if (!canFinish && !readDone) body.addView(ui.text("You can finish now and import a file later from Settings.", 12, 500, p.muted))
        body.addView(ui.space(24))
    }

    private fun step(n: Int, title: String, sub: String, done: Boolean, action: Pair<String, () -> Unit>?): LinearLayout {
        val card = ui.card(20, 16)
        val r = ui.row(12)
        val badge: View = if (done) ui.tile(R.drawable.ic_check, p.green, 32, 16)
        else ui.text(n.toString(), 15, 800, p.accent).apply {
            gravity = android.view.Gravity.CENTER
            background = ui.rounded(p.accentSoft, 16)
        }
        r.addView(badge, ui.lp(ui.dp(32), ui.dp(32)))
        val c = ui.col(3)
        c.addView(ui.text(title, 16, 700))
        c.addView(ui.text(sub, 13, 500, p.muted) as TextView)
        r.addView(c, ui.lp(0, ui.wrap(), 1f))
        card.addView(r)
        if (action != null) {
            val b = ui.softButton(action.first) { action.second() }
            card.addView(b, ui.lp(ui.wrap()).apply { topMargin = ui.dp(12); leftMargin = ui.dp(44) })
        }
        return card
    }

    private fun makeDefault() {
        a.requestDefault { ok ->
            if (!ok) { a.toast("SMS Master isn't the default SMS app yet"); render(); return@requestDefault }
            val perms = ArrayList<String>()
            perms.add(Manifest.permission.READ_CONTACTS)
            perms.add(Manifest.permission.READ_PHONE_STATE)
            if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
            a.askPermissions(perms) { _ -> Contacts.invalidate(); render(); readPhone() }
        }
    }

    private fun readPhone() {
        if (reading) return
        reading = true
        progress = Indexer.Progress(0, 0, 0, 0, 0, 0, false)
        render()
        Bg.run {
            try {
                Indexer(a).run { pr -> Bg.ui { progress = pr; if (pr.done) reading = false; render() } }
            } catch (e: Exception) {
                android.util.Log.e("SMSM", "setup index", e)
                Bg.ui { reading = false; progress = null; a.info("Couldn't read messages", e.message ?: "Something went wrong.") ; render() }
            }
            Changes.fire()
        }
    }

    private fun pickFile() {
        Imports.pickAndImport(a) { r -> if (r != null) { importLine = "Added ${r.added} messages from ${r.kind}."; render() } }
    }
}
