package `in`.acmpro.smsmaster.screens

import android.annotation.SuppressLint
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.Screen
import `in`.acmpro.smsmaster.core.Bucket
import `in`.acmpro.smsmaster.core.CodeDetector
import `in`.acmpro.smsmaster.core.Money
import `in`.acmpro.smsmaster.core.MoneyEvent
import `in`.acmpro.smsmaster.core.Sender
import `in`.acmpro.smsmaster.core.Sorter
import `in`.acmpro.smsmaster.core.SpamCheck
import `in`.acmpro.smsmaster.core.Topic
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.data.Changes
import `in`.acmpro.smsmaster.data.Contacts
import `in`.acmpro.smsmaster.data.Conv
import `in`.acmpro.smsmaster.data.Db
import `in`.acmpro.smsmaster.data.Indexer
import `in`.acmpro.smsmaster.data.SmsStore
import `in`.acmpro.smsmaster.msg.Clip
import `in`.acmpro.smsmaster.msg.Notifier

/** One conversation (or, when grouped, one sender) as the inbox shows it. */
class ConvRow(
    val conv: Conv, val name: String, val bucket: Bucket, val pinned: Boolean, val unread: Int,
    val person: Boolean, val tag: String?, val kind: Topic.Kind,
    val spam: Boolean = false, val spamHint: String? = null,
    val otp: Boolean = false, val money: Set<MoneyEvent.Kind> = emptySet(),
    val threads: List<ConvRow> = emptyList(), val count: Int = conv.count
) {
    val key: String get() = conv.senderKey
    val isBank: Boolean get() = bucket != Bucket.DEALS && (kind == Topic.Kind.BANK || kind == Topic.Kind.CARD ||
        money.contains(MoneyEvent.Kind.DEBIT) || money.contains(MoneyEvent.Kind.CREDIT) ||
        money.contains(MoneyEvent.Kind.CARD_DUE) || money.contains(MoneyEvent.Kind.CARD_PAID))
    val isBill: Boolean get() = kind == Topic.Kind.BILL || money.contains(MoneyEvent.Kind.BILL_DUE)
    val isOtp: Boolean get() = otp || kind == Topic.Kind.CODE
}

object Inbox {
    fun load(a: MainActivity): List<ConvRow> {
        val store = SmsStore(a)
        val db = Db.get(a)
        val senders = db.allSenders()
        val unread = store.unreadCounts()
        val otpKeys = db.otpSenderKeys()
        val moneyKinds = db.moneySenderKinds()
        val out = ArrayList<ConvRow>()
        for (c in store.conversations()) {
            val key = c.senderKey
            val s = senders[key]
            val names = c.addresses.map { Contacts.nameFor(a, it) }
            val isContact = !c.isGroup && names.firstOrNull() != null
            val bucket = s?.bucket ?: when {
                c.isGroup || isContact -> Bucket.PEOPLE
                else -> Sorter.classify(c.address, c.snippet, isContact)
            }
            val name = if (c.isGroup) c.addresses.mapIndexed { i, ad -> names[i]?.substringBefore(' ') ?: Sender.displayName(ad) }.joinToString(", ")
                       else names.firstOrNull() ?: Sender.displayName(c.address)
            val person = c.isGroup || isContact || (!Sender.isBusiness(c.address) && bucket == Bucket.PEOPLE)
            val tag = if (bucket == Bucket.UPDATES) Money.tag(c.snippet) else null
            val kind = Topic.of(c.snippet, bucket)
            val mk: Set<MoneyEvent.Kind> = moneyKinds[key] ?: emptySet()
            val otp = otpKeys.contains(key)
            val bankish = kind == Topic.Kind.BANK || kind == Topic.Kind.CARD || kind == Topic.Kind.BILL || mk.isNotEmpty()
            val hint = if (c.isGroup || s?.spam == true || s?.spamOk == true || s?.pinned == true) null
                       else SpamCheck.reason(c.address, c.snippet, isContact, bankish, otp)
            out.add(ConvRow(c, name, bucket, s?.pinned == true, unread[c.threadId] ?: 0, person, tag, kind,
                s?.spam == true, hint, otp, mk))
        }
        return out
    }

    /** One row per sender: latest message, total count and unread. Group chats stay as they are. */
    fun group(rows: List<ConvRow>): List<ConvRow> {
        val byKey = LinkedHashMap<String, ArrayList<ConvRow>>()
        for (r in rows) byKey.getOrPut(r.key) { ArrayList() }.add(r)
        val out = ArrayList<ConvRow>()
        for ((_, list) in byKey) {
            if (list.size == 1) { out.add(list[0]); continue }
            val sorted = list.sortedWith(Comparator { x, y -> y.conv.date.compareTo(x.conv.date) })
            val top = sorted[0]
            var unread = 0; var count = 0
            for (r in sorted) { unread += r.unread; count += r.conv.count }
            val money = HashSet<MoneyEvent.Kind>(); for (r in sorted) money.addAll(r.money)
            out.add(ConvRow(top.conv, top.name, top.bucket, top.pinned, unread, top.person, top.tag, top.kind,
                top.spam, top.spamHint, sorted.any { it.otp }, money, sorted, count))
        }
        return out
    }

    /** Shared long-press actions for a conversation or sender. */
    fun actions(a: MainActivity, r: ConvRow, after: () -> Unit) {
        val key = r.key
        val items = ArrayList<Pair<String, () -> Unit>>()
        items.add((if (r.pinned) "Unpin sender" else "Pin sender to top") to { Bg.run { Db.get(a).setPinned(key, !r.pinned); Changes.fire() } })
        items.add("Move to…" to { moveTo(a, key, r.name) })
        val ids = if (r.threads.isEmpty()) listOf(r.conv.threadId) else r.threads.map { it.conv.threadId }
        items.add((if (r.unread > 0) "Mark as read" else "Mark as unread") to {
            Bg.run {
                val s = SmsStore(a)
                for (t in ids) if (r.unread > 0) { s.markThreadRead(t); Notifier.clearThread(a, t) } else s.markThreadUnread(t)
                Changes.fire()
            }
        })
        if (!r.conv.isGroup) {
            if (r.spam) items.add("Not spam" to { Bg.run { Db.get(a).setSpam(key, false); Changes.fire() }; a.toast("${r.name} is back in your inbox") })
            else items.add("Mark as spam" to { flagSpam(a, key, r.name) })
            items.add("Block sender" to { block(a, key, r.name) })
        }
        items.add((if (ids.size > 1) "Delete all ${ids.size} conversations" else "Delete conversation") to {
            a.confirm("Delete messages from ${r.name}?", "All messages with ${r.name} will be removed from this phone.", "Delete") {
                Bg.run { val s = SmsStore(a); for (t in ids) s.deleteThread(t); Changes.fire() }
            }
        })
        a.choose(r.name, items.map { it.first }) { items[it].second(); after() }
    }

    /** Flags a sender as spam, then offers to block them too. */
    fun flagSpam(a: MainActivity, key: String, name: String) {
        Bg.run { Db.get(a).setSpam(key, true); Changes.fire() }
        a.confirm("Moved $name to Spam", "Also block $name? Future messages will go straight to Spam with no notification. You can undo both in Settings > Spam.", "Block") {
            Bg.run { Db.get(a).setBlocked(key, true); Changes.fire() }
        }
    }

    fun moveTo(a: MainActivity, key: String, name: String) {
        val opts = listOf(Bucket.PEOPLE, Bucket.UPDATES, Bucket.DEALS)
        a.choose("Move $name to", opts.map { Look.bucketLabel(it) } + "Let SMS Master decide") { i ->
            Bg.run { Db.get(a).setUser(key, opts.getOrNull(i)); Changes.fire() }
            a.toast(if (i < opts.size) "Messages from $name now go to ${Look.bucketLabel(opts[i])}" else "Sorting for $name is automatic again")
        }
    }

    fun block(a: MainActivity, key: String, name: String) {
        a.confirm("Block $name?", "New messages from this sender go to Spam without a notification. You can unblock them in Settings > Spam.", "Block") {
            Bg.run { Db.get(a).setBlocked(key, true); Changes.fire() }
        }
    }
}

class InboxScreen(a: MainActivity) : Screen(a) {
    private sealed class Item {
        class Label(val text: String) : Item()
        class Row(val r: ConvRow) : Item()
        class Pin(val m: Db.PinnedMsg) : Item()
    }

    private var filter = a.prefs.inboxFilter
    private var rows: List<ConvRow> = emptyList()
    private var pinnedMsgs: List<Db.PinnedMsg> = emptyList()
    private var items: List<Item> = emptyList()
    private lateinit var list: ListView
    private lateinit var empty: TextView
    private lateinit var chips: LinearLayout
    private lateinit var banner: LinearLayout
    private lateinit var liveRow: LinearLayout
    private val adapter = Adapter()
    private var loading = false
    private var liveShown = false
    private val liveTask = Runnable { refreshLive() }
    private var codes: List<Db.CodeRow> = emptyList()

    private val large get() = a.prefs.largeMode
    private val compact get() = !large && a.prefs.density == "compact"

    override fun build(): View {
        val root = FrameLayout(a)
        val col = ui.col()
        col.addView(a.header("Inbox", false,
            ui.iconButton(R.drawable.ic_move, "Sort and group") { sortMenu() },
            ui.iconButton(R.drawable.ic_settings, "Settings") { a.push(SettingsScreen(a)) }))

        list = ListView(a).apply {
            divider = null; dividerHeight = 0
            selector = android.graphics.drawable.ColorDrawable(0)
            clipToPadding = false
            setPadding(0, 0, 0, ui.dp(96))
            adapter = this@InboxScreen.adapter
        }
        list.addHeaderView(headerBlock(), null, false)
        col.addView(list, ui.lp(ui.match(), 0, 1f))
        root.addView(col)

        empty = ui.text("", 14, 500, p.muted).apply { gravity = Gravity.CENTER; setPadding(ui.dp(40), 0, ui.dp(40), 0) }
        root.addView(empty, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply { topMargin = ui.dp(140) })

        val fab = FrameLayout(a).apply {
            background = ui.ripple(ui.rounded(p.accent, 20), 20)
            elevation = ui.dpf(6)
            contentDescription = "New message"
            isClickable = true; isFocusable = true
            addView(ui.icon(R.drawable.ic_compose, p.onAccent, 24).apply { layoutParams = FrameLayout.LayoutParams(ui.dp(24), ui.dp(24), Gravity.CENTER) })
            setOnClickListener { a.push(ComposeScreen(a)) }
        }
        val fs = if (large) 72 else 60
        root.addView(fab, FrameLayout.LayoutParams(ui.dp(fs), ui.dp(fs), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, ui.dp(20), ui.dp(20)) })
        return root
    }

    private fun headerBlock(): View {
        val c = ui.col(10, 16, 4)
        // Search box (opens full search).
        val search = ui.row(10, 14, 0).apply {
            minimumHeight = ui.dp(if (large) 56 else 46)
            background = ui.ripple(ui.rounded(p.surface, 99, p.line, 1), 99)
            isClickable = true; contentDescription = "Search sender, amount or word"
            addView(ui.icon(R.drawable.ic_search, p.muted, 20))
            addView(ui.text("Search sender, amount or word", 14, 500, p.muted, 1))
            setOnClickListener { a.push(SearchScreen(a)) }
        }
        c.addView(search)

        banner = ui.card(18, 14, p.warnSoft).apply { visibility = View.GONE }
        c.addView(banner)

        liveRow = ui.row(10, 12, 8).apply { visibility = View.GONE }
        c.addView(liveRow)

        chips = ui.row(8, 0, 0)
        val hs = HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; addView(chips) }
        c.addView(hs)
        paintChips()
        return c
    }

    // OTP is left out: codes have their own tab. Personal, Bank and Promotions come first.
    private val allFilters = listOf("all" to "All", "personal" to "Personal", "bank" to "Bank",
        "promo" to "Promotions", "bills" to "Bills", "pinned" to "Pinned")
    private val filters get() = if (large) allFilters.filter { it.first in setOf("all", "personal", "bank", "promo", "pinned") } else allFilters

    private fun visible(): List<ConvRow> = rows.filter { !it.spam && it.bucket != Bucket.QUIET }

    private fun match(r: ConvRow, k: String): Boolean = when (k) {
        "otp" -> r.isOtp
        "bank" -> r.isBank
        "bills" -> r.isBill
        "promo" -> r.bucket == Bucket.DEALS
        "personal" -> r.bucket == Bucket.PEOPLE
        "pinned" -> r.pinned
        else -> true
    }

    private fun paintChips() {
        chips.removeAllViews()
        if (filters.none { it.first == filter }) filter = "all"
        val v = visible()
        for ((k, label) in filters) {
            val on = k == filter
            val count = if (k == "all" || k == "pinned") 0 else v.count { it.unread > 0 && match(it, k) }
            val t = ui.text(if (count > 0) "$label  $count" else label, 13, 700, if (on) p.onInkChip else p.text).apply {
                background = ui.ripple(ui.rounded(if (on) p.inkChip else p.surface, 99, if (on) 0 else p.line, if (on) 0 else 1), 99)
                setPadding(ui.dp(16), 0, ui.dp(16), 0)
                gravity = Gravity.CENTER; minHeight = ui.dp(if (large) 48 else 38)
                isClickable = true; isSelected = on
                setOnClickListener { filter = k; a.prefs.inboxFilter = k; paintChips(); apply() }
            }
            chips.addView(t)
        }
    }

    private fun sortMenu() {
        val sorts = listOf("newest" to "Newest first", "oldest" to "Oldest first", "sender" to "By sender name", "unread" to "Unread first")
        val cur = a.prefs.inboxSort
        val labels = sorts.map { (if (it.first == cur) "✓  " else "      ") + it.second } +
            ((if (a.prefs.groupBySender) "✓  " else "      ") + "One row per sender")
        a.choose("Sort and group", labels) { i ->
            if (i < sorts.size) a.prefs.inboxSort = sorts[i].first else a.prefs.groupBySender = !a.prefs.groupBySender
            apply()
        }
    }

    private fun apply() {
        val base = visible().filter { match(it, filter) }
        val grouped = if (a.prefs.groupBySender) Inbox.group(base) else base
        val sort = a.prefs.inboxSort
        val sorted = grouped.sortedWith(Comparator { x, y ->
            if (x.pinned != y.pinned) return@Comparator if (x.pinned) -1 else 1
            when (sort) {
                "oldest" -> x.conv.date.compareTo(y.conv.date)
                "sender" -> { val c = x.name.compareTo(y.name, true); if (c != 0) c else y.conv.date.compareTo(x.conv.date) }
                "unread" -> { val ux = x.unread > 0; val uy = y.unread > 0; if (ux != uy) (if (ux) -1 else 1) else y.conv.date.compareTo(x.conv.date) }
                else -> y.conv.date.compareTo(x.conv.date)
            }
        })
        val out = ArrayList<Item>()
        if (filter == "pinned" && pinnedMsgs.isNotEmpty()) {
            out.add(Item.Label("Pinned messages"))
            for (m in pinnedMsgs) out.add(Item.Pin(m))
            if (sorted.isNotEmpty()) out.add(Item.Label("Pinned senders"))
        }
        for (r in sorted) out.add(Item.Row(r))
        items = out
        adapter.notifyDataSetChanged()
        empty.text = when {
            loading && rows.isEmpty() -> "Loading your messages…"
            items.isNotEmpty() -> ""
            filter == "pinned" -> "Nothing pinned yet. Long-press a conversation or a message to pin it."
            filter == "all" -> "No messages yet."
            else -> "No ${filters.firstOrNull { it.first == filter }?.second ?: ""} messages yet."
        }
        empty.visibility = if (empty.text.isEmpty()) View.GONE else View.VISIBLE
    }

    override fun onShow() {
        if (!a.prefs.setupDone) return
        loading = true
        apply()
        Bg.run {
            val r = try { Inbox.load(a) } catch (e: Exception) { android.util.Log.e("SMSM", "inbox", e); emptyList() }
            val db = Db.get(a)
            val c = db.codes(3)
            val pm = db.pinnedMessages()
            val needIndex = !a.prefs.indexedOnce
            Bg.ui {
                rows = r; pinnedMsgs = pm; codes = c; loading = false
                paintChips(); apply(); paintBanner(); refreshLive()
                a.inboxReady()
            }
            if (needIndex) Indexer(a).run { }
        }
    }

    override fun onHide() { Bg.cancel(liveTask) }

    private fun paintBanner() {
        banner.removeAllViews()
        if (a.isDefaultSms()) { banner.visibility = View.GONE; return }
        banner.visibility = View.VISIBLE
        banner.addView(ui.text("SMS Master isn't your SMS app right now", 14, 800, p.warnText))
        banner.addView(ui.text("New messages go to another app until you switch back.", 13, 500, p.warnText).apply { setPadding(0, ui.dp(4), 0, ui.dp(10)) })
        banner.addView(ui.softButton("Make it my SMS app") { a.requestDefault { if (it) onShow() } }.apply { layoutParams = ui.lp(ui.wrap()) })
    }

    /** Slim live OTP row: only while an OTP is still valid; masked until tapped; gone when it expires. */
    private fun refreshLive() {
        Bg.cancel(liveTask)
        liveRow.removeAllViews()
        val now = System.currentTimeMillis()
        val live = codes.firstOrNull { it.validUntil > now }
        if (live == null) { liveRow.visibility = View.GONE; liveShown = false; return }
        liveRow.visibility = View.VISIBLE
        liveRow.background = ui.rounded(p.live, 14)
        liveRow.addView(ui.icon(R.drawable.ic_lock, p.accent, 18))
        val mins = ((live.validUntil - now) / 60_000).coerceAtLeast(1)
        val info = ui.col(1)
        info.addView(ui.text("OTP from ${Notifier.display(a, live.address)}", 12, 700, p.muted, 1))
        val code = ui.text(if (liveShown) CodeDetector.pretty(live.code) else CodeDetector.masked(live.code), 17, 800, p.text, 1).apply {
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            letterSpacing = 0.08f
        }
        info.addView(code)
        liveRow.addView(info, ui.lp(0, ui.wrap(), 1f))
        liveRow.addView(ui.text("$mins min", 12, 600, p.muted))
        liveRow.addView(ui.softButton("Copy OTP") {
            Clip.copy(a, live.code); if (android.os.Build.VERSION.SDK_INT < 33) a.toast("OTP copied")
        })
        liveRow.isClickable = true
        liveRow.contentDescription = if (liveShown) "OTP shown. Tap to hide." else "OTP hidden. Tap to show."
        liveRow.setOnClickListener { liveShown = !liveShown; refreshLive() }
        // Repaint when the minute ticks over or the OTP runs out.
        val next = minOf(live.validUntil - now, 30_000L).coerceAtLeast(1_000L)
        Bg.uiDelayed(next, liveTask)
    }

    private fun open(r: ConvRow) {
        // A sender with several conversations opens as one organised page in the app, not a pick-list pop-up.
        if (r.threads.size > 1) a.push(SenderScreen(a, r.name, r.threads.map { it.conv.threadId }, r.person, r.kind, r.key))
        else a.push(ThreadScreen(a, r.conv.threadId))
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun isEnabled(position: Int) = false

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View = when (val it = items[position]) {
            is Item.Label -> ui.text(it.text.uppercase(), 12, 800, p.muted).apply {
                setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(4))
                layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            is Item.Pin -> pinView(it.m)
            is Item.Row -> rowView(it.r)
        }
    }

    private fun pinView(m: Db.PinnedMsg): View {
        val c = ui.col(3, 20, 10)
        c.layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        c.background = ui.ripple(null); c.isClickable = true
        val top = ui.row(6)
        top.addView(ui.icon(R.drawable.ic_pin, p.accent, 14))
        top.addView(ui.text(Contacts.nameFor(a, m.address) ?: Sender.displayName(m.address), 14, 700, p.text, 1), ui.lp(0, ui.wrap(), 1f))
        top.addView(ui.text(Fmt.short(a, m.date), 12, 500, p.muted))
        c.addView(top)
        c.addView(ui.text(m.body, 13, 400, p.muted, 3))
        c.setOnClickListener { a.push(ThreadScreen(a, m.threadId)) }
        c.setOnLongClickListener {
            a.choose(null, listOf("Unpin message")) { Bg.run { Db.get(a).pinMessage(m, false); Changes.fire() } }; true
        }
        return c
    }

    private fun rowView(r: ConvRow): View {
        val cmp = compact
        val holder = FrameLayout(a)
        holder.layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        // Shown behind the row while swiping.
        val behind = ui.row(8, 20, 0).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setBackgroundColor(p.redSoft)
            addView(ui.text("Spam", 13, 800, p.red))
            addView(ui.icon(R.drawable.ic_block, p.red, 18))
            visibility = View.INVISIBLE
        }
        holder.addView(behind, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val row = ui.row(if (cmp) 10 else 12, 16, if (cmp) 7 else 12, false)
        row.background = ui.ripple(null)
        val size = if (large) 54 else if (cmp) 36 else 46
        val av: View = if (r.person) ui.avatar(ui.initials(r.name), ui.colorFor(r.key), size)
                       else ui.tile(Look.icon(r.kind), Look.color(r.kind), size, if (cmp) 11 else 14)
        row.addView(av)
        val c = ui.col(if (cmp) 1 else 3)
        val top = ui.row(6)
        val nameText = if (r.threads.size > 1 || (a.prefs.groupBySender && r.count > 1)) "${r.name}  · ${r.count}" else r.name
        top.addView(ui.text(nameText, if (cmp) 14 else 15, if (r.unread > 0) 800 else 700, p.text, 1), ui.lp(0, ui.wrap(), 1f))
        if (r.pinned) top.addView(ui.icon(R.drawable.ic_pin, p.muted, 14))
        top.addView(ui.text(Fmt.short(a, r.conv.date), 12, if (r.unread > 0) 700 else 500, if (r.unread > 0) p.accent else p.muted))
        c.addView(top)
        val bottom = ui.row(8, 0, 0, false)
        bottom.addView(ui.text(maskOtp(r.conv.snippet).ifBlank { "Picture message" }, if (cmp) 12 else 13, if (r.unread > 0) 600 else 400,
            if (r.unread > 0) p.text else p.muted, if (cmp || large) 1 else 2).apply {
                // Room for the last line's descenders (g, y, p), which were cut off at the bottom.
                includeFontPadding = true; setPadding(0, 0, 0, ui.dp(1))
            }, ui.lp(0, ui.wrap(), 1f))
        if (r.unread > 0) bottom.addView(ui.pill(r.unread.toString(), p.accent, p.onAccent, 11))
        c.addView(bottom)
        if (!large && !cmp) {
            if (r.spamHint != null) c.addView(ui.pill("Spam?  ${r.spamHint}", p.redSoft, p.red, 11).apply { layoutParams = ui.lp(ui.wrap()).apply { topMargin = ui.dp(3) } })
            else if (r.tag != null) c.addView(ui.pill(r.tag, p.greenSoft, p.greenText, 11).apply { layoutParams = ui.lp(ui.wrap()).apply { topMargin = ui.dp(3) } })
            else if (filter == "all" && r.bucket != Bucket.PEOPLE) c.addView(ui.text(Look.bucketLabel(r.bucket), 11, 700, p.muted).apply { setPadding(0, ui.dp(2), 0, 0) })
        } else if (!large && r.spamHint != null) {
            c.addView(ui.text("Spam?", 11, 800, p.red))
        }
        row.addView(c, ui.lp(0, ui.wrap(), 1f))
        if (large) row.addView(ui.iconButton(R.drawable.ic_more, "More for ${r.name}") { Inbox.actions(a, r) {} })
        row.contentDescription = "${r.name}, ${if (r.unread > 0) "${r.unread} unread, " else ""}${maskOtp(r.conv.snippet)}"
        row.isClickable = true
        row.setOnClickListener { open(r) }
        row.setOnLongClickListener { Inbox.actions(a, r) {}; true }
        if (!large && !r.conv.isGroup) swipe(row, behind) { Inbox.flagSpam(a, r.key, r.name) }
        holder.addView(row)
        return holder
    }

    /** OTPs stay hidden in the list too; they show in full inside the conversation. */
    private fun maskOtp(s: String): String {
        val c = CodeDetector.detect(s) ?: return s
        return s.replace(c.code, CodeDetector.masked(c.code)).replace(CodeDetector.pretty(c.code), CodeDetector.masked(c.code))
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun swipe(row: View, behind: View, onFlag: () -> Unit) {
        val slop = ViewConfiguration.get(a).scaledTouchSlop
        val limit = ui.dp(110)
        var x0 = 0f; var y0 = 0f; var swiping = false
        row.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x0 = ev.rawX; y0 = ev.rawY; swiping = false; false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - x0; val dy = ev.rawY - y0
                    if (!swiping && dx < -slop && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                        swiping = true
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                        v.cancelLongPress(); v.isPressed = false
                        behind.visibility = View.VISIBLE
                        v.background = android.graphics.drawable.ColorDrawable(p.bg)
                    }
                    if (swiping) { v.translationX = Math.min(0f, dx); true } else false
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (swiping) {
                        val flag = ev.actionMasked == MotionEvent.ACTION_UP && v.translationX < -limit
                        v.animate().translationX(0f).setDuration(160).withEndAction { behind.visibility = View.INVISIBLE; v.background = ui.ripple(null) }.start()
                        swiping = false
                        val cancel = MotionEvent.obtain(ev); cancel.action = MotionEvent.ACTION_CANCEL
                        v.onTouchEvent(cancel); cancel.recycle()
                        if (flag) onFlag()
                        true
                    } else false
                }
                else -> false
            }
        }
    }
}
