package `in`.acmpro.smsmaster.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.Screen
import `in`.acmpro.smsmaster.core.Topic
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.data.Changes
import `in`.acmpro.smsmaster.data.Db
import `in`.acmpro.smsmaster.data.SmsStore
import `in`.acmpro.smsmaster.work.Backup
import `in`.acmpro.smsmaster.work.Crypto
import `in`.acmpro.smsmaster.work.Jobs
import `in`.acmpro.smsmaster.work.NeedPassphrase

class BackupScreen(a: MainActivity) : Screen(a) {
    private lateinit var body: LinearLayout
    private var busy = false

    override fun build(): View {
        val (root, b) = a.page(a.header("Backup and restore", true))
        body = b
        return root
    }

    override fun onShow() { render() }

    private fun render() {
        body.removeAllViews()
        val pr = a.prefs

        val last = ui.card(22, 18)
        last.addView(ui.row(12).apply {
            addView(ui.tile(R.drawable.ic_backup, if (pr.lastBackupAt > 0) p.green else p.off, 44, 14))
            addView(ui.col(2).apply {
                addView(ui.text(if (pr.lastBackupAt > 0) "Last backup ${Fmt.ago(pr.lastBackupAt)}" else "No backup yet", 16, 800))
                addView(ui.text(if (pr.lastBackupAt > 0) pr.lastBackupInfo else "Your messages live only on this phone. A backup file keeps a copy you control.", 12, 500, p.muted, 3))
            }, ui.lp(0, ui.wrap(), 1f))
        })
        if (pr.lastBackupError.isNotEmpty()) last.addView(ui.text(pr.lastBackupError, 12, 600, p.red).apply { setPadding(0, ui.dp(10), 0, 0) })
        body.addView(last)

        val where = ui.card(20, 0)
        where.addView(ui.listRow("Save to", pr.backupFolderLabel ?: "Not chosen. Pick a folder on this phone or a memory card.", R.drawable.ic_folder, Look.color(Topic.Kind.BILL),
            ui.softButton(if (pr.backupFolder == null) "Choose" else "Change") { chooseFolder {} }))
        where.addView(ui.divider())
        val auto = ui.col(10, 16, 14)
        auto.addView(ui.row(12).apply {
            addView(ui.tile(R.drawable.ic_clock, Look.color(Topic.Kind.CARD), 36, 11))
            addView(ui.col(2).apply {
                addView(ui.text("Automatic backup", 14, 700))
                addView(ui.text("Runs while charging. Keeps the last ${pr.backupKeep} files.", 12, 500, p.muted))
            }, ui.lp(0, ui.wrap(), 1f))
        })
        auto.addView(ui.segmented(listOf("off" to "Off", "daily" to "Daily", "weekly" to "Weekly"), pr.backupSchedule) { k ->
            if (k != "off" && pr.backupFolder == null) {
                chooseFolder { ok -> if (ok) { pr.backupSchedule = k; Jobs.scheduleBackup(a) }; render() }
            } else { pr.backupSchedule = k; Jobs.scheduleBackup(a); render() }
        })
        where.addView(auto)
        where.addView(ui.divider())
        where.addView(ui.listRow("Lock file with a passphrase", "Needed to restore. We can't recover it.", R.drawable.ic_lock, p.accent,
            ui.toggle(pr.backupEncrypt, "Lock file with a passphrase") { on -> if (on) setPassphrase() else { pr.backupEncrypt = false; pr.wrappedPassphrase = null; render() } }))
        body.addView(where)

        body.addView(ui.primaryButton(if (busy) "Backing up…" else "Back up now") { if (!busy) backupNow() })
        body.addView(ui.outlineButton("Restore from a file") { Imports.pickAndImport(a) { render() } })

        body.addView(ui.card(20, 0).apply {
            addView(ui.listRow("Google Drive sync", "Planned for a later version", R.drawable.ic_backup, p.off, ui.pill("LATER", p.surface2, p.muted, 11, 800)))
        })
        body.addView(ui.text("Backup files hold your text messages, your sorting choices, blocked senders and settings. Picture messages aren't included in 0.1.", 12, 500, p.muted).apply {
            setPadding(ui.dp(8), 0, ui.dp(8), ui.dp(24)); gravity = Gravity.CENTER
        })
    }

    private fun chooseFolder(done: (Boolean) -> Unit) {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        a.launch(i) { res, data ->
            val tree = data?.data
            if (res != Activity.RESULT_OK || tree == null) { done(false); return@launch }
            try {
                a.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            } catch (e: Exception) { a.toast("Couldn't keep access to that folder"); done(false); return@launch }
            a.prefs.backupFolder?.let { old -> if (old != tree.toString()) try { a.contentResolver.releasePersistableUriPermission(Uri.parse(old), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) {} }
            a.prefs.backupFolder = tree.toString()
            a.prefs.backupFolderLabel = folderName(tree)
            Jobs.scheduleBackup(a)
            render(); done(true)
        }
    }

    private fun folderName(tree: Uri): String = try {
        val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        a.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            ?: DocumentsContract.getTreeDocumentId(tree).substringAfter(':')
    } catch (_: Exception) { "Chosen folder" }

    private fun setPassphrase() {
        a.ask("Choose a passphrase", "At least 8 characters. You need it to restore. SMS Master can't recover it.", "Passphrase", secret = true) { first ->
            if (first.length < 8) { a.toast("Use at least 8 characters"); render(); return@ask }
            a.ask("Type it again", null, "Passphrase", secret = true) { second ->
                if (second != first) { a.toast("The two passphrases don't match"); render(); return@ask }
                Bg.run {
                    val w = try { Crypto.wrap(first) } catch (e: Exception) { null }
                    Bg.ui {
                        if (w == null) { a.toast("Couldn't store the passphrase on this phone"); render() }
                        else { a.prefs.wrappedPassphrase = w; a.prefs.backupEncrypt = true; render() }
                    }
                }
            }
        }
    }

    private fun backupNow() {
        val pr = a.prefs
        if (pr.backupFolder != null) {
            busy = true; render()
            Bg.run {
                val msg = try { val r = Backup.toFolder(a, auto = false); "Saved ${r.count} messages to ${r.name} (${Fmt.size(r.size)})" }
                catch (e: NeedPassphrase) { "Set the passphrase again, then back up." }
                catch (e: SecurityException) { pr.backupFolder = null; pr.backupFolderLabel = null; "SMS Master lost access to that folder. Choose it again." }
                catch (e: Exception) { pr.lastBackupError = e.message ?: "Backup failed"; "Backup failed: ${e.message}" }
                Bg.ui { busy = false; render(); a.info("Backup", msg) }
            }
            return
        }
        val name = Backup.fileName()
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(Backup.MIME).putExtra(Intent.EXTRA_TITLE, name)
        a.launch(i) { res, data ->
            val uri = data?.data ?: return@launch
            if (res != Activity.RESULT_OK) return@launch
            busy = true; render()
            Bg.run {
                val msg = try {
                    val pass = if (pr.backupEncrypt) (Crypto.unwrap(pr.wrappedPassphrase) ?: throw NeedPassphrase()) else null
                    val n = a.contentResolver.openOutputStream(uri, "w")!!.use { Backup.write(a, it, pass) }
                    val size = Backup.sizeOf(a, uri)
                    Db.get(a).logBackup(name, uri.toString(), size, n, pass != null, false)
                    Backup.record(a, name, n, pass != null)
                    "Saved $n messages (${Fmt.size(size)})."
                } catch (e: Exception) { "Backup failed: ${e.message}" }
                Bg.ui { busy = false; render(); a.info("Backup", msg) }
            }
        }
    }

    @Suppress("unused") private fun keep(s: SmsStore?) = Changes
}
