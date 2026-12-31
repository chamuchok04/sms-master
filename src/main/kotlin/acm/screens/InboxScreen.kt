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
import `in`.acmpro.smsmaster.core.Semantic
import `in`.acmpro.smsmaster.core.Tag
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
    val threads: List<ConvRow> = emptyList(), val count: Int = conv.count,
    val archived: Boolean = false, val plans: Set<String> = emptySet(), val sem: Semantic.Result? = null
) {
    val key: String get() = conv.senderKey
    val isBank: Boolean get() = bucket != Bucket.DEALS && (kind == Topic.Kind.BANK || kind == Topic.Kind.CARD ||
        money.contains(MoneyEvent.Kind.DEBIT) || money.contains(MoneyEvent.Kind.CREDIT) ||
        money.contains(MoneyEvent.Kind.CARD_DUE) || money.contains(MoneyEvent.Kind.CARD_PAID))
    val isBill: Boolean get() = kind == Topic.Kind.BILL || money.contains(MoneyEvent.Kind.BILL_DUE)
    val isOtp: Boolean get() = otp || kind == Topic.Kind.CODE
    val isTravel: Boolean get() = kind == Topic.Kind.TRAVEL || plans.contains("travel") || plans.contains("booking")
    val isDelivery: Boolean get() = kind == Topic.Kind.PARCEL || plans.contains("parcel")
}

object Inbox {
    fun load(a: MainActivity): List<ConvRow> {
        val store = SmsStore(a)
        val db = Db.get(a)
        val senders = db.allSenders()
        val unread = store.unreadCounts()
        val otpKeys = db.otpSenderKeys()
        val moneyKinds = db.moneySenderKinds()
        val planKinds = db.planThreadKinds()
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
            val sem = if (bucket == Bucket.PEOPLE && person) null else (Semantic.of(c.address, c.snippet, c.date)
                ?: if (bucket == Bucket.DEALS) Semantic.Result(Tag.OFFER, null) else null)
            out.add(ConvRow(c, name, bucket, s?.pinned == true, unread[c.threadId] ?: 0, person, tag, kind,
                s?.spam == true, hint, otp, mk, archived = s?.archived == true, plans = planKinds[c.threadId] ?: emptySet(), sem = sem))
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
            val plans = HashSet<String>(); for (r in sorted) plans.addAll(r.plans)
            out.add(ConvRow(top.conv, top.name, top.bucket, top.pinned, unread, top.person, top.tag, top.kind,
                top.spam, top.spamHint, sorted.any { it.otp }, money, sorted, count, top.archived, plans, top.sem))
        }
        return out
    }

    /** Shared long-press actions for a conversation or sender. */
    fun actions(a: MainActivity, r: ConvRow, after: () -> Unit) {
        val key = r.key
        val items = ArrayList<Pair<String, () -> Unit>>()
        items.add((if (r.pinned) "Unstar" else "Star") to { Bg.run { Db.get(a).setPinned(key, !r.pinned); Changes.fire() } })
        items.add((if (r.archived) "Unarchive" else "Archive") to {
            Bg.run { Db.get(a).setArchived(key, !r.archived); Changes.fire() }
            a.toast(if (r.archived) "${r.name} is back in the inbox" else "${r.name} archived. Find it under Archived.")
        })
        items.add("Correct category…" to { moveTo(a, key, r.name) })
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
        a.choose("Category for $name", opts.map { Look.bucketLabel(it) } + "Let SMS Master decide") { i ->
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
        class Link(val text: String, val go: () -> Unit) : Item()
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
    private lateinit var chipScroll: HorizontalScrollView
    private lateinit var banner: LinearLayout
    private lateinit var listHead: TextView
    private val otp = OtpCard(a)
    private val adapter = Adapter()
    private var loading = false

    private val large get() = a.prefs.largeMode

    override fun build(): View {
        val root = FrameLayout(a)
        val col = ui.col()
        val dark = p.dark
        col.addView(a.header("Messages", false,
            ui.iconButton(R.drawable.ic_search, "Search messages") { a.push(SearchScreen(a)) },
            ui.iconButton(R.drawable.ic_tag, "Filter messages") { a.push(FilterScreen(a)) },
            ui.iconButton(if (dark) R.drawable.ic_bolt else R.drawable.ic_moon, if (dark) "Switch to light" else "Switch to dark") {
                a.prefs.theme = if (dark) "light" else "dark"; a.applyLookChange()
            }))

        // Fixed above the list: role banner, the active OTP, the category chips. The list owns scrolling.
        val top = ui.col(10, 16, 2)
        banner = ui.card(18, 14, p.warnSoft).apply { visibility = View.GONE }
        top.addView(banner)
        top.addView(otp.view)
        chips = ui.row(8, 0, 0)
        chipScroll = HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; addView(chips) }
        top.addView(chipScroll)
        listHead = ui.text("", 12, 600, p.muted).apply { setPadding(ui.dp(4), ui.dp(2), 0, ui.dp(2)) }
        top.addView(listHead)
        col.addView(top)

        list = ListView(a).apply {
            divider = null; dividerHeight = 0
            selector = android.graphics.drawable.ColorDrawable(0)
            clipToPadding = false
            setPadding(0, 0, 0, ui.dp(96))
            adapter = this@InboxScreen.adapter
        }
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
        paintChips()
        return root
    }

    private val allFilters = listOf("all" to "All", "personal" to "Personal", "transactions" to "Transactions", "bills" to "Bills",
        "travel" to "Travel", "deliveries" to "Deliveries", "otp" to "OTP", "offers" to "Offers", "spam" to "Spam",
        "starred" to "Starred", "archived" to "Archived")
    private val filters get() = if (large) allFilters.filter { it.first in setOf("all", "personal", "transactions", "otp", "starred") } else allFilters

    private fun match(r: ConvRow, k: String): Boolean {
        if (r.bucket == Bucket.QUIET) return false
        if (k == "spam") return r.spam
        if (k == "archived") return r.archived && !r.spam
        if (r.spam || r.archived) return false
        return when (k) {
            "personal" -> r.bucket == Bucket.PEOPLE
            "transactions" -> r.isBank
            "bills" -> r.isBill
            "travel" -> r.isTravel
            "deliveries" -> r.isDelivery
            "otp" -> r.isOtp
            "offers" -> r.bucket == Bucket.DEALS
            "starred" -> r.pinned
            else -> true
        }
    }

    private fun paintChips() {
        chips.removeAllViews()
        if (filters.none { it.first == filter }) filter = "all"
        for ((k, label) in filters) {
            val on = k == filter
            val count = if (k in setOf("all", "starred", "archived", "spam")) 0 else rows.count { it.unread > 0 && match(it, k) }
            chips.addView(ui.chip(if (count > 0) "$label  $count" else label, on) { filter = k; a.prefs.inboxFilter = k; paintChips(); apply() })
        }
        // Smart Folders follow the categories; each opens its saved search.
        for (f in SmartFolders.all(a)) chips.addView(ui.chip("\u25B8 ${f.name}", false) { a.push(ResultsScreen(a, f.filter.copy(), f.name)) })
    }

    private fun apply() {
        val base = rows.filter { match(it, filter) }
        val grouped = if (a.prefs.groupBySender) Inbox.group(base) else base
        val sort = a.prefs.inboxSort
        val sorted = grouped.sortedWith(Comparator { x, y ->
            if (x.pinned != y.pinned && filter != "starred") return@Comparator if (x.pinned) -1 else 1
            when (sort) {
                "oldest" -> x.conv.date.compareTo(y.conv.date)
                "sender" -> { val c = x.name.compareTo(y.name, true); if (c != 0) c else y.conv.date.compareTo(x.conv.date) }
                "unread" -> { val ux = x.unread > 0; val uy = y.unread > 0; if (ux != uy) (if (ux) -1 else 1) else y.conv.date.compareTo(x.conv.date) }
                else -> y.conv.date.compareTo(x.conv.date)
            }
        })
        val out = ArrayList<Item>()
        if (filter == "starred" && pinnedMsgs.isNotEmpty()) {
            out.add(Item.Label("Starred messages"))
            for (m in pinnedMsgs) out.add(Item.Pin(m))
            if (sorted.isNotEmpty()) out.add(Item.Label("Starred senders"))
        }
        if (filter == "spam") out.add(Item.Link("Blocked senders and words  \u203A") { a.push(QuietScreen(a)) })
        for (r in sorted) out.add(Item.Row(r))
        items = out
        adapter.notifyDataSetChanged()
        val n = sorted.size
        listHead.text = if (loading && rows.isEmpty()) "" else "$n ${if (n == 1) "conversation" else "conversations"}  \u00B7  Sort: ${sortLabel()}"
        listHead.isClickable = true
        listHead.setOnClickListener { sortMenu() }
        listHead.contentDescription = "$n conversations. Change sort and grouping."
        empty.text = when {
            loading && rows.isEmpty() -> "Loading your messages…"
            out.any { it is Item.Row || it is Item.Pin } -> ""
            filter == "starred" -> "Nothing starred yet. Long-press a conversation or a message to star it."
            filter == "archived" -> "Nothing archived. Long-press a conversation to archive it."
            filter == "all" -> "No messages yet."
            else -> "No ${filters.firstOrNull { it.first == filter }?.second ?: ""} messages."
        }
        empty.visibility = if (empty.text.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun sortLabel() = when (a.prefs.inboxSort) { "oldest" -> "oldest"; "sender" -> "sender"; "unread" -> "unread first"; else -> "newest" }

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

    override fun onShow() {
        if (!a.prefs.setupDone) return
        loading = true
        apply()
        otp.refresh()
        Bg.run {
            val r = try { Inbox.load(a) } catch (e: Exception) { android.util.Log.e("SMSM", "inbox", e); emptyList() }
            val pm = Db.get(a).pinnedMessages()
            val needIndex = !a.prefs.indexedOnce
            Bg.ui {
                rows = r; pinnedMsgs = pm; loading = false
                paintChips(); apply(); paintBanner()
                a.inboxReady()
            }
            if (needIndex) Indexer(a).run { }
        }
    }

    override fun onHide() { otp.stop() }
    override fun onBackground() { otp.onBackground() }

    private fun paintBanner() {
        banner.removeAllViews()
        if (a.isDefaultSms()) { banner.visibility = View.GONE; return }
        banner.visibility = View.VISIBLE
        banner.addView(ui.text("SMS Master isn't your default SMS app", 14, 700, p.warnText))
        banner.addView(ui.text("New messages go to another app, and SMS Master can't read or send until you switch back.", 13, 500, p.warnText).apply { setPadding(0, ui.dp(4), 0, ui.dp(10)) })
        banner.addView(ui.softButton("Make it my SMS app") { a.requestDefault { if (it) onShow() } }.apply { layoutParams = ui.lp(ui.wrap()) })
    }

    private fun open(r: ConvRow) {
        if (r.threads.size > 1) a.push(SenderScreen(a, r.name, r.threads.map { it.conv.threadId }, r.person, r.kind, r.key))
        else a.push(ThreadScreen(a, r.conv.threadId))
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun isEnabled(position: Int) = false

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View = when (val it = items[position]) {
            is Item.Label -> ui.text(it.text.uppercase(), 12, 700, p.muted).apply {
                setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(4))
                layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            is Item.Link -> ui.text(it.text, 13, 700, p.accent).apply {
                setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(12))
                layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                background = ui.ripple(null); isClickable = true
                val go = it.go; setOnClickListener { go() }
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
        top.addView(ui.text("\u2605", 14, 700, p.accent))
        top.addView(ui.text(Contacts.nameFor(a, m.address) ?: Sender.displayName(m.address), 14, 700, p.text, 1), ui.lp(0, ui.wrap(), 1f))
        top.addView(ui.text(Fmt.short(a, m.date), 12, 500, p.muted))
        c.addView(top)
        c.addView(ui.text(maskOtp(m.body), p.msgSize - 1, 400, p.muted, 3))
        c.setOnClickListener { a.push(ThreadScreen(a, m.threadId)) }
        c.setOnLongClickListener {
            a.choose(null, listOf("Unstar message")) { Bg.run { Db.get(a).pinMessage(m, false); Changes.fire() } }; true
        }
        return c
    }

    /** One conversation row. Compact, Comfortable and Spacious change the spacing, avatar and preview lines. */
    private fun rowView(r: ConvRow): View {
        val cmp = p.compact
        val spa = p.spacious
        val holder = FrameLayout(a)
        holder.layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        val behind = ui.row(8, 20, 0).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setBackgroundColor(p.redSoft)
            addView(ui.text("Spam", 13, 700, p.red))
            addView(ui.icon(R.drawable.ic_block, p.red, 18))
            visibility = View.INVISIBLE
        }
        holder.addView(behind, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val row = ui.row(if (cmp) 10 else 12, 16, p.rowPad, false)
        row.background = ui.ripple(null)
        val size = if (large) 54 else if (cmp) 34 else if (spa) 50 else 44
        val av: View = if (r.person) ui.avatar(ui.initials(r.name), ui.colorFor(r.key), size)
                       else ui.tile(Look.icon(r.kind), Look.color(r.kind), size, if (cmp) 10 else 14)
        row.addView(av)
        val c = ui.col(if (cmp) 2 else if (spa) 6 else 4)
        val top = ui.row(6)
        val nameText = if (r.threads.size > 1 || (a.prefs.groupBySender && r.count > 1)) "${r.name}  · ${r.count}" else r.name
        top.addView(ui.text(nameText, 15, if (r.unread > 0) 800 else 600, p.text, 1), ui.lp(0, ui.wrap(), 1f))
        if (r.pinned) top.addView(ui.text("\u2605", 13, 700, p.accent).apply { contentDescription = "Starred" })
        top.addView(ui.text(Fmt.short(a, r.conv.date), 12, if (r.unread > 0) 700 else 500, if (r.unread > 0) p.accent else p.muted))
        c.addView(top)
        // The latest message's tag and amount: inline on Compact, its own line otherwise.
        val sem = r.sem
        if (sem != null && !large) c.addView(ui.tagLine(sem.tag, sem.amount, if (cmp) 12 else 13))
        val bottom = ui.row(8, 0, 0, false)
        bottom.addView(ui.text(maskOtp(r.conv.snippet).ifBlank { "Picture message" }, p.msgSize - 1, if (r.unread > 0) 600 else 400,
            if (r.unread > 0) p.text else p.muted, if (cmp || large) 1 else if (spa) 3 else 2).apply {
                includeFontPadding = true; setPadding(0, 0, 0, ui.dp(1))
            }, ui.lp(0, ui.wrap(), 1f))
        if (r.unread > 0) bottom.addView(ui.pill(r.unread.toString(), p.accent, p.onAccent, 11))
        c.addView(bottom)
        if (!large && r.spamHint != null && !cmp) c.addView(ui.pill("Spam?  ${r.spamHint}", p.redSoft, p.red, 11).apply { layoutParams = ui.lp(ui.wrap()) })
        row.addView(c, ui.lp(0, ui.wrap(), 1f))
        if (large) row.addView(ui.iconButton(R.drawable.ic_more, "More for ${r.name}") { Inbox.actions(a, r) {} })
        row.contentDescription = "${r.name}, ${if (r.unread > 0) "${r.unread} unread, " else ""}${sem?.tag?.label?.plus(", ") ?: ""}${maskOtp(r.conv.snippet)}"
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
