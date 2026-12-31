package `in`.acmpro.smsmaster.screens

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.Screen
import `in`.acmpro.smsmaster.core.Sender
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.data.Changes
import `in`.acmpro.smsmaster.data.Conv
import `in`.acmpro.smsmaster.data.Db
import `in`.acmpro.smsmaster.data.SmsStore
import `in`.acmpro.smsmaster.msg.Notifier

/**
 * The Spam folder: conversations flagged as spam (restorable with "Not spam"), messages held back
 * from blocked senders or words, and the block lists.
 */
class QuietScreen(a: MainActivity) : Screen(a) {
    private lateinit var body: LinearLayout
    private var flagged: List<Pair<String, Conv?>> = emptyList()
    private var held: List<Db.QuietRow> = emptyList()
    private var blocked: List<String> = emptyList()
    private var words: List<String> = emptyList()

    override fun build(): View {
        val (root, b) = a.page(a.header("Spam", true))
        body = b
        return root
    }

    override fun onShow() {
        Bg.run {
            val db = Db.get(a)
            val h = db.quiet(); val bl = db.blockedKeys(); val w = db.keywords()
            val keys = db.spamKeys()
            val convs = if (keys.isEmpty()) emptyList() else SmsStore(a).conversations()
            val f = keys.map { k -> k to convs.firstOrNull { it.senderKey == k } }
            Bg.ui { held = h; blocked = bl; words = w; flagged = f; render() }
        }
    }

    private fun render() {
        body.removeAllViews()
        body.addView(ui.text("Spam stays out of your inbox. Blocked senders get no notification; flagged ones get only a silent one. Tap Not spam to put a sender back.", 13, 500, p.muted).apply { setPadding(ui.dp(4), 0, ui.dp(4), 0) })

        body.addView(ui.sectionTitle("Flagged as spam"))
        if (flagged.isEmpty()) body.addView(ui.card(20, 16).apply { addView(ui.text("Nothing flagged. Swipe a message left in the inbox, or use Mark as spam in its menu.", 14, 500, p.muted)) })
        else {
            val card = ui.card(20, 0)
            for ((i, f) in flagged.withIndex()) {
                if (i > 0) card.addView(ui.divider())
                val (key, conv) = f
                val r = ui.row(12, 16, 12)
                val c = ui.col(3)
                val name = if (key.startsWith("group:")) "Group conversation" else Notifier.display(a, conv?.address ?: key)
                c.addView(ui.text(name, 14, 700, p.text, 1))
                c.addView(ui.text(conv?.snippet ?: "No messages on this phone right now", 13, 400, p.muted, 2))
                r.addView(c, ui.lp(0, ui.wrap(), 1f))
                r.addView(ui.softButton("Not spam") {
                    Bg.run { Db.get(a).setSpam(key, false); Changes.fire(); Bg.ui { a.toast("Moved back to the inbox"); onShow() } }
                })
                if (conv != null) { c.isClickable = true; c.setOnClickListener { a.push(ThreadScreen(a, conv.threadId)) } }
                card.addView(r)
            }
            body.addView(card)
        }

        body.addView(ui.sectionTitle("Held from blocked senders"))
        if (held.isEmpty()) body.addView(ui.card(20, 16).apply { addView(ui.text("Nothing held right now.", 14, 500, p.muted)) })
        else {
            val card = ui.card(20, 0)
            for ((i, q) in held.withIndex()) {
                if (i > 0) card.addView(ui.divider())
                val c = ui.col(3, 16, 12)
                val top = ui.row(8)
                top.addView(ui.text(Notifier.display(a, q.address), 14, 700, p.text, 1), ui.lp(0, ui.wrap(), 1f))
                top.addView(ui.text(Fmt.short(a, q.date), 12, 500, p.muted))
                c.addView(top)
                c.addView(ui.text(q.body, 13, 400, p.muted, 3))
                c.addView(ui.text(q.reason, 11, 700, p.muted))
                c.background = ui.ripple(null); c.isClickable = true
                c.setOnClickListener { heldMenu(q) }
                card.addView(c)
            }
            body.addView(card)
            body.addView(ui.text("Held messages older than 30 days are removed.", 12, 500, p.muted).apply { setPadding(ui.dp(4), 0, ui.dp(4), 0) })
            body.addView(ui.outlineButton("Delete held messages", 48, p.red) {
                a.confirm("Delete held messages?", "${held.size} held messages will be deleted.", "Delete") {
                    Bg.run { Db.get(a).emptyQuietOlderThan(Long.MAX_VALUE); Bg.ui { onShow() } }
                }
            })
        }

        body.addView(ui.sectionTitle("Blocked senders"))
        val bc = ui.card(20, 0)
        if (blocked.isEmpty()) bc.addView(ui.text("No blocked senders. When you mark a message as spam you can block its sender too.", 14, 500, p.muted).apply { setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16)) })
        for ((i, k) in blocked.withIndex()) {
            if (i > 0) bc.addView(ui.divider())
            val shown = if (k.startsWith("group:")) "Group conversation" else Notifier.display(a, k)
            bc.addView(ui.listRow(shown, null, R.drawable.ic_block, p.off, ui.softButton("Unblock") {
                Bg.run { Db.get(a).setBlocked(k, false); Changes.fire(); Bg.ui { onShow() } }
            }))
        }
        body.addView(bc)

        body.addView(ui.sectionTitle("Blocked words"))
        val wc = ui.card(20, 16)
        wc.addView(ui.text("Messages from numbers not in your contacts that contain one of these words are held here without a notification.", 13, 500, p.muted))
        val chips = ui.col(8).apply { setPadding(0, ui.dp(12), 0, ui.dp(12)) }
        for (w in words) {
            chips.addView(ui.row(8).apply {
                addView(ui.text(w, 14, 700), ui.lp(0, ui.wrap(), 1f))
                addView(ui.iconButton(R.drawable.ic_close, "Remove $w", p.muted) { Bg.run { Db.get(a).removeKeyword(w); Bg.ui { onShow() } } })
            })
        }
        wc.addView(chips)
        wc.addView(ui.softButton("Add a word") {
            a.ask("Block a word", "For example: lottery, loan approved", "Word or phrase") { s ->
                val t = s.trim()
                if (t.length >= 3) Bg.run { Db.get(a).addKeyword(t); Bg.ui { onShow() } } else if (t.isNotEmpty()) a.toast("Use at least 3 letters")
            }
        }.apply { layoutParams = ui.lp(ui.wrap()) })
        body.addView(wc)
        body.addView(ui.space(24))
    }

    private fun heldMenu(q: Db.QuietRow) {
        val key = Sender.key(q.address)
        val opts = ArrayList<Pair<String, () -> Unit>>()
        opts.add("Move to inbox" to {
            if (!a.isDefaultSms()) a.toast("Make SMS Master your SMS app first")
            else Bg.run { SmsStore(a).insertInbox(q.address, q.body, q.date, q.subId, read = true, date = q.date); Db.get(a).deleteQuiet(q.id); Changes.fire(); Bg.ui { onShow() } }
        })
        if (blocked.contains(key)) opts.add("Unblock sender" to { Bg.run { Db.get(a).setBlocked(key, false); Bg.ui { onShow() } } })
        opts.add("Delete" to { Bg.run { Db.get(a).deleteQuiet(q.id); Bg.ui { onShow() } } })
        a.choose(Notifier.display(a, q.address), opts.map { it.first }) { opts[it].second() }
    }

    @Suppress("unused") private val g = Gravity.CENTER
}
