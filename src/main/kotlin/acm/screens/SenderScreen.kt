package `in`.acmpro.smsmaster.screens

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.ListView
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.Screen
import `in`.acmpro.smsmaster.core.CodeDetector
import `in`.acmpro.smsmaster.core.Topic
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.data.Changes
import `in`.acmpro.smsmaster.data.Msg
import `in`.acmpro.smsmaster.data.SmsStore
import `in`.acmpro.smsmaster.msg.Clip
import `in`.acmpro.smsmaster.msg.Notifier

/**
 * Every message from one sender, across all of its conversations, on one page in the main window.
 * Used when a sender has more than one conversation (a bank texting from several IDs, for example),
 * in place of the old pick-a-conversation pop-up. Newest first, grouped by day, with faded lines
 * between messages and the key parts of each message picked out. Tap a message to open its conversation.
 */
class SenderScreen(
    a: MainActivity, private val name: String, private val threadIds: List<Long>,
    private val person: Boolean, private val kind: Topic.Kind, private val colorKey: String
) : Screen(a) {
    private val items = ArrayList<Any>()
    private val adapter = Adapter()
    private lateinit var sub: android.widget.TextView
    private lateinit var list: ListView

    override fun build(): View {
        val root = ui.col()
        val head = ui.row(10, 4, 6)
        head.minimumHeight = ui.dp(64)
        head.addView(ui.iconButton(R.drawable.ic_back, "Back to inbox") { a.pop() })
        head.addView(if (person) ui.avatar(ui.initials(name), ui.colorFor(colorKey), 38) else ui.tile(Look.icon(kind), Look.color(kind), 38, 12))
        val titles = ui.col(1)
        titles.addView(ui.text(name, 17, 800, p.text, 1))
        sub = ui.text("${threadIds.size} conversations", 12, 500, p.muted, 1)
        titles.addView(sub)
        head.addView(titles, ui.lp(0, ui.wrap(), 1f))
        root.addView(head)
        root.addView(ui.fadeLine(0))
        list = ListView(a).apply {
            divider = null; dividerHeight = 0
            selector = android.graphics.drawable.ColorDrawable(0)
            clipToPadding = false
            setPadding(0, ui.dp(4), 0, ui.dp(24))
            adapter = this@SenderScreen.adapter
        }
        root.addView(list, ui.lp(ui.match(), 0, 1f))
        return root
    }

    override fun onShow() {
        Bg.run {
            val store = SmsStore(a)
            val all = ArrayList<Msg>()
            for (t in threadIds) all.addAll(store.messages(t, 400))
            val sorted = all.sortedWith(Comparator { x, y -> java.lang.Long.compare(y.date, x.date) }).take(600)
            var marked = false
            for (t in threadIds) if (all.any { it.threadId == t && it.incoming && !it.read }) { store.markThreadRead(t); Notifier.clearThread(a, t); marked = true }
            if (marked) Changes.fire()
            Bg.ui { render(sorted) }
        }
    }

    private fun render(msgs: List<Msg>) {
        sub.text = "${msgs.size} ${if (msgs.size == 1) "message" else "messages"} · ${threadIds.size} conversations"
        items.clear()
        var last = 0L
        for (m in msgs) {
            if (last == 0L || !Fmt.sameDay(last, m.date)) items.add(Fmt.day(m.date))
            items.add(m); last = m.date
        }
        adapter.notifyDataSetChanged()
    }

    private fun menu(m: Msg) {
        val opts = ArrayList<Pair<String, () -> Unit>>()
        opts.add("Open conversation" to { a.push(ThreadScreen(a, m.threadId)) })
        CodeDetector.detect(m.body)?.let { c -> opts.add("Copy OTP" to { Clip.copy(a, c.code); if (android.os.Build.VERSION.SDK_INT < 33) a.toast("OTP copied") }) }
        if (m.body.isNotBlank()) opts.add("Copy text" to { Clip.copyPlain(a, m.body); a.toast("Copied") })
        opts.add("Delete message" to { Bg.run { SmsStore(a).deleteMessage(m); Changes.fire(); Bg.ui { onShow() } } })
        a.choose(null, opts.map { it.first }) { opts[it].second() }
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (items[position] is String) 0 else 1
        override fun isEnabled(position: Int) = false

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val it = items[position]
            if (it is String) return ui.dayLabel(it).apply {
                layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            val m = it as Msg
            val nextIsMsg = items.getOrNull(position + 1) is Msg
            val box = ui.col(0)
            box.layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            val c = ui.col(6, 20, 12)
            c.background = ui.ripple(null); c.isClickable = true; c.isFocusable = true
            val top = ui.row(6)
            top.addView(ui.text(if (m.incoming) "Received" else "You sent", 11, 800, p.muted).apply { letterSpacing = 0.04f }, ui.lp(0, ui.wrap(), 1f))
            top.addView(ui.text(Fmt.clock(a, m.date), 12, 600, p.muted))
            c.addView(top)
            val body = ui.text(if (m.body.isBlank()) "Picture message" else ui.highlight(m.body, m.date), 15, 400, p.text)
            body.setPadding(0, 0, 0, ui.dp(2))
            c.addView(body)
            // A risky link gets a warning line here too, before you open the conversation.
            if (m.incoming) LinkGuard.risky(m.body, `in`.acmpro.smsmaster.core.LinkCheck.From(m.address, person))?.let { r -> c.addView(LinkGuard.strip(a, r)) }
            if (m.incoming) CodeDetector.detect(m.body)?.let { code ->
                c.addView(ui.softButton("Copy OTP") { Clip.copy(a, code.code); if (android.os.Build.VERSION.SDK_INT < 33) a.toast("OTP copied") }
                    .apply { minHeight = ui.dp(34) }, ui.lp(ui.wrap()))
            }
            c.contentDescription = "${Fmt.clock(a, m.date)}. ${m.body}. Tap to open the conversation."
            c.setOnClickListener { a.push(ThreadScreen(a, m.threadId)) }
            c.setOnLongClickListener { menu(m); true }
            box.addView(c)
            if (nextIsMsg) box.addView(ui.fadeLine(20))
            box.gravity = Gravity.START
            return box
        }
    }

}
