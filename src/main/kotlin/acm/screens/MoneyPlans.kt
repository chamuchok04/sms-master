package `in`.acmpro.smsmaster.screens

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.Screen
import `in`.acmpro.smsmaster.core.Dates
import `in`.acmpro.smsmaster.core.MoneyEvent
import `in`.acmpro.smsmaster.core.Spend
import `in`.acmpro.smsmaster.core.SpendView
import `in`.acmpro.smsmaster.core.PlanEvent
import `in`.acmpro.smsmaster.core.Rupees
import `in`.acmpro.smsmaster.core.Topic
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.data.Db
import `in`.acmpro.smsmaster.data.Derive
import `in`.acmpro.smsmaster.data.MoneyView
import `in`.acmpro.smsmaster.data.Reminders
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val DAY = 24L * 3600 * 1000
/** Tag colours for banks: plain, distinct and readable with white text. Not the banks' own brand colours. */
private val BANK_COLORS = intArrayOf(0xFF1F6FD1.toInt(), 0xFF0E8C6B.toInt(), 0xFF8B5CF6.toInt(), 0xFFD2601A.toInt(), 0xFFC23B6E.toInt(),
    0xFF4F5B70.toInt(), 0xFF0F8FA8.toInt(), 0xFF7A5A12.toInt(), 0xFF5B3FC4.toInt(), 0xFFB83A3A.toInt())
private fun dayText(t: Long): String = SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date(t))

/** Days from today to [t]: 0 today, 1 tomorrow, negative if past. */
private fun daysTo(t: Long): Int = ((Dates.startOfDay(t) - Dates.startOfDay(System.currentTimeMillis())) / DAY).toInt()

private fun whenText(due: Long): String {
    val d = daysTo(due)
    return when {
        d < -1 -> "${-d} days ago"
        d == -1 -> "Yesterday"
        d == 0 -> "Today"
        d == 1 -> "Tomorrow"
        else -> "In $d days"
    }
}

/** Money: bank balances, credit cards, upcoming bills and month totals, all read from messages on this phone. */
class MoneyScreen(a: MainActivity) : Screen(a) {
    private lateinit var body: LinearLayout
    private var rows: List<Db.MoneyRow> = emptyList()
    private var bals: List<Db.BalanceRow> = emptyList()
    /** 0.8: the user's own category per payee. */
    private var tags: Map<String, String> = emptyMap()
    /** 0.8: which month the Spending chart shows: 0 this month, 1 last month, up to 5. */
    private var spendMonth = 0
    private var loaded = false
    /** The bank tag picked at the top, or null for all banks. */
    private var bank: String? = null
    private val eye = EyeToggle(a, "amounts") { if (loaded) render() }

    override fun build(): View {
        val (root, b) = a.page(a.header("Finance", false, eye.button))
        body = b
        return root
    }

    // Amounts are hidden again whenever you leave the tab or the app.
    override fun onHide() { eye.set(false) }
    override fun onBackground() { eye.set(false) }

    private fun amt(v: Long): String = if (eye.shown) Rupees.show(v) else Rupees.MASKED

    override fun onShow() {
        Derive.ensure(a)
        Bg.run {
            val r = Db.get(a).money(System.currentTimeMillis() - 200 * DAY)
            val b = Db.get(a).balances(System.currentTimeMillis() - 400 * DAY)
            val t = Db.get(a).payeeTags()
            Reminders.check(a)
            Bg.ui { rows = r; bals = b; tags = t; loaded = true; render() }
        }
    }

    private fun render() {
        body.removeAllViews()
        if (!a.prefs.extractedV2 || !a.prefs.extractedV3 || !a.prefs.extractedV4) body.addView(note("Reading your bank and bill messages. This takes a moment the first time."))
        val large = p.large
        val allBalances = MoneyView.balances(bals)

        // Bank tags: one chip per bank found in balances and bank messages. Picking one shows just that bank.
        val bankTags = LinkedHashMap<String, String>()
        for (b in allBalances) bankTags[b.bankKey] = b.bankShort
        for (r in rows) MoneyView.bankOf(r)?.let { if (it.key !in bankTags) bankTags[it.key] = it.short }
        if (bank != null && bank !in bankTags) bank = null
        if (bankTags.size >= 2) {
            val chips = ui.row(8)
            chips.addView(ui.chip("All banks", bank == null) { bank = null; render() })
            for ((k, label) in bankTags) chips.addView(bankChip(k, label, bank == k) { bank = if (bank == k) null else k; render() })
            body.addView(android.widget.HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        }
        fun mine(who: String): Boolean = bank == null || `in`.acmpro.smsmaster.core.Banks.of(who)?.key == bank
        val shownRows = if (bank == null) rows else rows.filter { MoneyView.bankOf(it)?.key == bank }
        val balances = allBalances.filter { bank == null || it.bankKey == bank }
        val cards = MoneyView.cards(rows).filter { (it.due ?: it.statementAt) >= System.currentTimeMillis() - 45 * DAY && mine(it.who) }
        val bills = MoneyView.bills(rows).filter { mine(it.who) }

        val pr = a.prefs
        if (!pr.moneyShowBalances && !pr.moneyShowSpending && !pr.moneyShowPayees && !pr.moneyShowCards && !pr.moneyShowBills && !pr.moneyShowMonths) {
            body.addView(empty("Everything on Money is hidden. You can turn parts back on in Settings, under On the Money tab."))
        }

        if (pr.moneyShowBalances) {
            body.addView(ui.sectionTitle("Bank balances"))
            if (balances.isEmpty()) body.addView(empty("No balances yet. When a bank message tells you your available balance, the account shows here with the date it was updated."))
            else body.addView(balanceCard(balances, shownRows))
        }

        if (pr.moneyShowSpending || pr.moneyShowPayees) spending(shownRows, pr.moneyShowSpending, pr.moneyShowPayees)

        if (pr.moneyShowCards) {
        body.addView(ui.sectionTitle("Credit cards"))
        if (cards.isEmpty() && bank != null) body.addView(empty("No card statements from this bank."))
        else if (cards.isEmpty()) body.addView(empty("No card statements yet. When your bank texts a statement or a due date, the card shows here."))
        for (c in if (large) cards.take(3) else cards) body.addView(cardDue(c))
        }

        if (pr.moneyShowBills) {
        body.addView(ui.sectionTitle("Upcoming bills"))
        if (bills.isEmpty() && bank != null) body.addView(empty("No bills or EMIs due from this bank."))
        else if (bills.isEmpty()) body.addView(empty("No bills with a due date yet. Electricity, broadband, EMIs and premiums show here when a message gives a due date."))
        else {
            val box = ui.card(20, 0)
            for ((i, b) in (if (large) bills.take(4) else bills).withIndex()) {
                if (i > 0) box.addView(ui.divider())
                val r = ui.row(12, 16, 12)
                r.addView(ui.tile(R.drawable.ic_bolt, Look.color(Topic.Kind.BILL), 36, 11))
                val col = ui.col(2)
                col.addView(ui.text(b.name, 14, 700, p.text, 1))
                col.addView(ui.text("${b.who} · due ${dayText(b.due)}", 12, 500, p.muted, 1))
                r.addView(col, ui.lp(0, ui.wrap(), 1f))
                val right = ui.col(2).apply { gravity = Gravity.END }
                right.addView(ui.text(amt(b.amount), 14, 800).apply { gravity = Gravity.END })
                val d = daysTo(b.due)
                right.addView(ui.text(whenText(b.due), 12, 700, if (d < 0) p.red else if (d <= 2) p.amberText else p.muted).apply { gravity = Gravity.END })
                r.addView(right)
                box.addView(r)
            }
            body.addView(box)
        }
        }

        if (pr.moneyShowMonths) {
        val months = MoneyView.months(shownRows, if (large) 3 else 6)
        body.addView(ui.sectionTitle("By month" + (bank?.let { k -> " · " + (bankTags[k] ?: "") } ?: "")))
        if (months.all { it.count == 0 }) body.addView(empty("No debits or credits found yet in your bank messages."))
        else {
            val box = ui.card(20, 0)
            val top = months.maxOf { maxOf(it.spent, it.received) }.coerceAtLeast(1)
            for ((i, m) in months.withIndex()) {
                if (i > 0) box.addView(ui.divider())
                val c = ui.col(6, 16, 12)
                c.addView(ui.text(MoneyView.monthName(m.start), 14, 700))
                c.addView(bar("Spent", m.spent, top, p.accent))
                c.addView(bar("Received", m.received, top, p.green))
                box.addView(c)
            }
            body.addView(box)
        }
        }
        body.addView(ui.text("Read from bank, card and bill messages on this phone. Nothing leaves the phone. Totals and categories are a guide: check your statement before you pay. You can hide any part in Settings.", 12, 500, p.muted).apply {
            setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(24)); gravity = Gravity.CENTER
        })
    }

    // ---- 0.8: Spending by category and Top payees ----

    private fun monthStart(back: Int): Long {
        val c = java.util.Calendar.getInstance()
        c.set(java.util.Calendar.DAY_OF_MONTH, 1); c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0)
        c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0)
        c.add(java.util.Calendar.MONTH, -back)
        return c.timeInMillis
    }

    private fun spendItems(list: List<Db.MoneyRow>, t: Map<String, String>): List<SpendView.Item> = list.filter { it.kind == MoneyEvent.Kind.DEBIT }.map { r ->
        SpendView.Item(r.smsId, r.payee, SpendView.category(r.payee, r.category, t), Spend.Skip.of(r.skip), r.amount, r.date, MoneyView.bankOf(r)?.key)
    }

    private fun shortMonth(start: Long): String = SimpleDateFormat("MMM", Locale.getDefault()).format(Date(start))

    private fun spending(list: List<Db.MoneyRow>, chart: Boolean, payees: Boolean) {
        val items = spendItems(list, tags)
        spendMonth = spendMonth.coerceIn(0, 5)
        val start = monthStart(spendMonth); val end = monthStart(spendMonth - 1); val prev = monthStart(spendMonth + 1)
        val month = SpendView.month(items, start, end)
        val label = MoneyView.monthName(start)

        if (chart) {
            body.addView(ui.sectionTitle("Spending by category"))
            val card = ui.card(20, 16)
            // Month switcher: this month and the five before it.
            val head = ui.row(8)
            val older = ui.iconButton(R.drawable.ic_back, "Earlier month", if (spendMonth < 5) p.text else p.line) { if (spendMonth < 5) { spendMonth++; render() } }
            val newer = ui.iconButton(R.drawable.ic_chevron, "Later month", if (spendMonth > 0) p.text else p.line) { if (spendMonth > 0) { spendMonth--; render() } }
            head.addView(older)
            head.addView(ui.text(label, 15, 800).apply { gravity = Gravity.CENTER }, ui.lp(0, ui.wrap(), 1f))
            head.addView(newer)
            card.addView(head)
            if (month.slices.isEmpty()) {
                card.addView(ui.text("No spends found in bank or card messages for $label.", 13, 500, p.muted).apply { setPadding(0, ui.dp(8), 0, ui.dp(4)); gravity = Gravity.CENTER })
            } else {
                val donut = DonutView(a, if (p.large) 220 else 196)
                donut.set(month.slices.map { SpendLook.color(it.category) to it.share(month.total).toFloat() },
                    amt(month.total), "spent", p.text, p.muted, ui.font(800))
                donut.onSlice = { i -> month.slices.getOrNull(i)?.let { openSlice(it.category, start, end, label) } }
                val pc = SpendView.percents(month.slices)
                donut.contentDescription = "Spending in $label: " + month.slices.withIndex().joinToString(", ") { (i, sl) -> "${sl.category.label} ${pc[i]} percent" } + ". Tap a category below to see its spends."
                card.addView(android.widget.FrameLayout(a).apply {
                    setPadding(0, ui.dp(10), 0, ui.dp(6))
                    addView(donut, android.widget.FrameLayout.LayoutParams(ui.wrap(), ui.wrap(), Gravity.CENTER_HORIZONTAL))
                })
                for ((i, sl) in month.slices.withIndex()) {
                    if (i > 0) card.addView(ui.divider(0))
                    val r = ui.row(12, 0, 10)
                    r.addView(View(a).apply { background = ui.rounded(SpendLook.color(sl.category), 4) }, LinearLayout.LayoutParams(ui.dp(12), ui.dp(12)))
                    val col = ui.col(1)
                    col.addView(ui.text(sl.category.label, 14, 700, p.text, 2))
                    col.addView(ui.text("${sl.items.size} ${if (sl.items.size == 1) "spend" else "spends"}", 12, 500, p.muted, 1))
                    r.addView(col, ui.lp(0, ui.wrap(), 1f))
                    r.addView(ui.text("${pc[i]}%", 13, 700, p.muted).apply { minWidth = ui.dp(40); gravity = Gravity.END })
                    r.addView(ui.text(amt(sl.amount), 14, 800).apply { minWidth = ui.dp(84); gravity = Gravity.END })
                    r.addView(ui.icon(R.drawable.ic_chevron, p.muted, 16))
                    r.background = ui.ripple(null); r.isClickable = true; r.isFocusable = true
                    r.setOnClickListener { openSlice(sl.category, start, end, label) }
                    r.contentDescription = "${sl.category.label}, ${pc[i]} percent, " + (if (eye.shown) Rupees.show(sl.amount) else "amount hidden") + ". Opens its spends."
                    card.addView(r)
                }
            }
            if (month.leftOut.isNotEmpty()) {
                val cardBills = month.leftOut.count { it.skip == Spend.Skip.CARD_BILL }
                val self = month.leftOut.size - cardBills
                val what = listOfNotNull(
                    if (cardBills > 0) "$cardBills credit card bill ${if (cardBills == 1) "payment" else "payments"}" else null,
                    if (self > 0) "$self ${if (self == 1) "transfer" else "transfers"} to your own account or deposit" else null).joinToString(" and ")
                card.addView(ui.text("Left out: $what, ${amt(month.leftOut.sumOf { it.amount })}. The card spends themselves are counted, so this money isn't counted twice.", 12, 500, p.muted).apply {
                    setPadding(0, ui.dp(10), 0, 0)
                })
            }
            body.addView(card)
        }

        if (payees) {
            val top = SpendView.payees(items, prev, start, end, if (p.large) 3 else 5)
            body.addView(ui.sectionTitle("Top payees · ${shortMonth(start)} vs ${shortMonth(prev)}"))
            if (top.isEmpty()) body.addView(empty("No named payees in $label yet. Payees show here when bank or card messages say who was paid."))
            else {
                val box = ui.card(20, 0)
                val most = top.maxOf { maxOf(it.thisMonth, it.lastMonth) }.coerceAtLeast(1)
                for ((i, py) in top.withIndex()) {
                    if (i > 0) box.addView(ui.divider())
                    val c = ui.col(6, 16, 12)
                    val head = ui.row(8)
                    head.addView(ui.text(py.name, 14, 700, p.text, 1), ui.lp(0, ui.wrap(), 1f))
                    head.addView(ui.pill(py.category.label, p.surface2, SpendLook.color(py.category), 11, 700))
                    c.addView(head)
                    c.addView(bar(shortMonth(start), py.thisMonth, most, p.accent))
                    c.addView(bar(shortMonth(prev), py.lastMonth, most, p.muted))
                    c.background = ui.ripple(null); c.isClickable = true; c.isFocusable = true
                    c.setOnClickListener { SpendLook.retag(a, py.name, py.category, tags.containsKey(py.key)) { reloadTags() } }
                    c.contentDescription = "${py.name}, ${py.category.label}. " + (if (eye.shown) "${Rupees.show(py.thisMonth)} in $label, ${Rupees.show(py.lastMonth)} the month before" else "Amounts hidden") + ". Tap to change its category."
                    box.addView(c)
                }
                body.addView(box)
                body.addView(ui.text("Tap a payee to change its category. Card bill payments, transfers to your own account and ATM cash aren't listed.", 12, 500, p.muted).apply {
                    setPadding(ui.dp(8), 0, ui.dp(8), 0); gravity = Gravity.CENTER
                })
            }
        }
    }

    private fun reloadTags() { Bg.run { val t = Db.get(a).payeeTags(); Bg.ui { tags = t; render() } } }

    private fun openSlice(c: Spend.Category, start: Long, end: Long, label: String) {
        val source = if (bank == null) rows else rows.filter { MoneyView.bankOf(it)?.key == bank }
        a.push(SpendListScreen(a, c, label, eye.shown, { t ->
            spendItems(source, t).filter { it.skip == null && it.category == c && it.date in start until end }.sortedWith(Comparator { x, y -> java.lang.Long.compare(y.date, x.date) })
        }) { reloadTags() })
    }

    /** A bank's tag: its short name on a colour of its own, the same colour every time. */
    private fun bankTag(key: String, short: String, size: Int = 40): View {
        val label = when {
            short.length <= 6 -> short
            short.contains(' ') -> short.split(' ', '&').filter { it.isNotEmpty() }.joinToString("") { it.take(1) }.take(4)
            else -> short.take(3).uppercase(Locale.ROOT)
        }
        return ui.text(label, when { label.length <= 3 -> 13; label.length <= 4 -> 11; else -> 9 }, 800, android.graphics.Color.WHITE, 1).apply {
            gravity = Gravity.CENTER
            background = ui.rounded(bankColor(key), 12)
            layoutParams = LinearLayout.LayoutParams(ui.dp(size), ui.dp(size))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }

    private fun bankColor(key: String): Int = BANK_COLORS[(key.hashCode() and 0x7fffffff) % BANK_COLORS.size]

    private fun bankChip(key: String, label: String, on: Boolean, onClick: () -> Unit): View {
        val c = ui.chip(label, on, onClick)
        val dot = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(bankColor(key)); setSize(ui.dp(8), ui.dp(8)) }
        c.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null)
        c.compoundDrawablePadding = ui.dp(6)
        return c
    }

    private fun updatedText(t: Long): String {
        val d = daysTo(t)
        val clock = Fmt.clock(a, t)
        return when {
            d == 0 -> "Updated today, $clock"
            d == -1 -> "Updated yesterday, $clock"
            d >= -6 -> "Updated ${SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date(t))}, $clock"
            else -> "Updated ${SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(t))}"
        }
    }

    private fun balanceCard(list: List<MoneyView.BankBalance>, money: List<Db.MoneyRow>): View {
        val box = ui.card(20, 0)
        val now = System.currentTimeMillis()
        val monthStart = java.util.Calendar.getInstance().apply { set(java.util.Calendar.DAY_OF_MONTH, 1) }.let { Dates.startOfDay(it.timeInMillis) }
        for ((i, b) in (if (p.large) list.take(4) else list).withIndex()) {
            if (i > 0) box.addView(ui.divider())
            val r = ui.row(12, 16, 12)
            r.addView(bankTag(b.bankKey, b.bankShort))
            val col = ui.col(2)
            col.addView(ui.text(b.bankName, 14, 700, p.text, 2))
            b.account?.let { col.addView(ui.text("a/c ending $it", 12, 600, p.muted, 1)) }
            val old = now - b.at > 14 * DAY
            col.addView(ui.text(updatedText(b.at), 12, if (old) 700 else 500, if (old) p.amberText else p.muted, 2))
            // This month's spends and credits from the same bank (and account, when the message names it).
            val m = money.filter { it.date >= monthStart && MoneyView.bankOf(it)?.key == b.bankKey && (b.account == null || it.account == null || it.account == b.account) }
            val spent = m.filter { it.kind == `in`.acmpro.smsmaster.core.MoneyEvent.Kind.DEBIT }.sumOf { it.amount }
            val got = m.filter { it.kind == `in`.acmpro.smsmaster.core.MoneyEvent.Kind.CREDIT }.sumOf { it.amount }
            if (spent > 0 || got > 0) col.addView(ui.text("This month: spent ${amt(spent)}, received ${amt(got)}", 12, 500, p.muted, 2))
            r.addView(col, ui.lp(0, ui.wrap(), 1f))
            r.addView(ui.text(amt(b.amount), 15, 800, if (b.amount < 0 && eye.shown) p.red else p.text).apply { gravity = Gravity.END })
            if (b.threadId > 0) {
                r.background = ui.ripple(null); r.isClickable = true; r.isFocusable = true
                r.setOnClickListener { a.push(ThreadScreen(a, b.threadId)) }
            }
            r.contentDescription = b.bankName + (b.account?.let { ", account ending $it" } ?: "") + ". Balance " + (if (eye.shown) Rupees.show(b.amount) else "hidden") + ". " + updatedText(b.at) + "."
            box.addView(r)
        }
        if (list.size >= 2) {
            box.addView(ui.divider())
            val t = ui.row(12, 16, 12)
            val c = ui.col(2)
            c.addView(ui.text("Total of latest balances", 14, 700))
            c.addView(ui.text("Each balance as of its own update date", 12, 500, p.muted, 2))
            t.addView(c, ui.lp(0, ui.wrap(), 1f))
            t.addView(ui.text(amt(list.sumOf { it.amount }), 16, 800).apply { gravity = Gravity.END })
            box.addView(t)
        }
        return box
    }

    private fun cardDue(c: MoneyView.CardDue): View {
        val card = ui.card(22, 18)
        val top = ui.row(12)
        top.addView(ui.tile(R.drawable.ic_card, Look.color(Topic.Kind.CARD), 40, 12))
        val t = ui.col(2)
        val issuer = `in`.acmpro.smsmaster.core.Banks.of(c.who)?.name ?: c.who
        t.addView(ui.text(issuer + (c.account?.let { " card ending $it" } ?: " card"), 14, 700, p.text, 2))
        t.addView(ui.text("Statement ${dayText(c.statementAt)}", 12, 500, p.muted, 1))
        top.addView(t, ui.lp(0, ui.wrap(), 1f))
        val due = c.due
        val pill = when {
            c.settled -> ui.pill("PAID", p.greenSoft, p.greenText, 11, 800)
            due != null && daysTo(due) < 0 -> ui.pill("OVERDUE", p.redSoft, p.red, 11, 800)
            due != null && daysTo(due) <= 3 -> ui.pill(whenText(due).uppercase(), p.amberSoft, p.amberText, 11, 800)
            else -> null
        }
        if (pill != null) top.addView(pill)
        card.addView(top)
        card.addView(ui.text(amt(if (c.settled) c.total else c.left), 28, 800).apply { setPadding(0, ui.dp(12), 0, 0) })
        val lines = ArrayList<String>()
        lines.add(if (c.settled) "Statement amount" else if (c.paid > 0) "Left to pay of ${amt(c.total)}" else "Amount due")
        if (due != null) lines.add("Due ${dayText(due)}")
        card.addView(ui.text(lines.joinToString(" · "), 13, 600, p.muted))
        if (!c.settled && c.minDue != null) card.addView(ui.text("Minimum due ${amt(c.minDue)}", 13, 500, p.muted).apply { setPadding(0, ui.dp(2), 0, 0) })
        if (c.paid > 0) card.addView(ui.text("Payments made since the statement: ${amt(c.paid)}", 13, 600, p.greenText).apply { setPadding(0, ui.dp(6), 0, 0) })
        return card
    }

    private fun bar(label: String, v: Long, top: Long, color: Int): View {
        val r = ui.row(10)
        r.addView(ui.text(label, 12, 600, p.muted).apply { minWidth = ui.dp(64) })
        val track = android.widget.FrameLayout(a).apply { background = ui.rounded(p.surface2, 4) }
        val fill = View(a).apply { background = ui.rounded(color, 4) }
        val frac = (v.toDouble() / top).toFloat().coerceIn(0f, 1f)
        track.addView(fill, android.widget.FrameLayout.LayoutParams(0, ui.dp(8)))
        track.post { fill.layoutParams = android.widget.FrameLayout.LayoutParams((track.width * frac).toInt().coerceAtLeast(if (v > 0) ui.dp(3) else 0), ui.dp(8)) }
        r.addView(track, ui.lp(0, ui.dp(8), 1f))
        r.addView(ui.text(amt(v), 13, 700).apply { minWidth = ui.dp(86); gravity = Gravity.END })
        return r
    }

    private fun empty(s: String): View = ui.card(20, 16).apply { addView(ui.text(s, 13, 500, p.muted)) }
    private fun note(s: String): View = ui.card(20, 14, p.accentSoft).apply { addView(ui.text(s, 13, 600, p.text)) }
}

/** Plans: tickets, bookings and parcel updates as cards with dates. Always shown, even when empty. */
class PlansScreen(a: MainActivity) : Screen(a) {
    private lateinit var body: LinearLayout
    private lateinit var chips: LinearLayout
    private var rows: List<Db.PlanRow> = emptyList()
    private var filter = a.prefs.plansFilter.takeIf { it in FILTERS.map { f -> f.first } } ?: "all"

    override fun build(): View {
        val root = ui.col()
        root.addView(a.header("Plans", false))
        chips = ui.row(8, 16, 0)
        val hs = android.widget.HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; addView(chips) }
        root.addView(hs, ui.lp().apply { bottomMargin = ui.dp(2) })
        val b = ui.col(14, 16, 8)
        root.addView(android.widget.ScrollView(a).apply { isFillViewport = true; clipToPadding = false; addView(b) }, ui.lp(ui.match(), 0, 1f))
        body = b
        paintChips()
        return root
    }

    companion object {
        val FILTERS = listOf("all" to "All", "travel" to "Travel", "courier" to "Courier", "others" to "Others")
        fun group(kind: PlanEvent.Kind, title: String): String = `in`.acmpro.smsmaster.core.PlanFilter.of(kind, title)
    }

    private fun paintChips() {
        chips.removeAllViews()
        for ((k, label) in FILTERS) chips.addView(ui.chip(label, k == filter) {
            filter = k; a.prefs.plansFilter = k; paintChips(); render()
        })
    }

    override fun onShow() {
        Derive.ensure(a)
        Bg.run {
            val r = Db.get(a).plans(System.currentTimeMillis() - 60 * DAY)
            Bg.ui { rows = r; render() }
        }
    }

    /** One card per ticket, booking or parcel: messages with the same reference are merged, latest status wins. */
    data class Item(val latest: Db.PlanRow, val first: Long, val updates: Int) {
        val at: Long? get() = latest.at
    }

    private fun items(): List<Item> {
        val groups = LinkedHashMap<String, ArrayList<Db.PlanRow>>()
        for (r in rows) {
            val k = r.kind.key + ":" + (r.ref?.uppercase(Locale.ROOT) ?: (r.title + ":" + (r.at ?: r.date / DAY)))
            groups.getOrPut(k) { ArrayList() }.add(r)
        }
        return groups.values.map { g ->
            val latest = g.maxWithOrNull(Comparator { x, y -> java.lang.Long.compare(x.date, y.date) })!!
            val at = latest.at ?: g.mapNotNull { it.at }.maxOrNull()
            Item(if (at != latest.at) latest.copy(at = at) else latest, g.minOf { it.date }, g.size)
        }
    }

    private fun render() {
        body.removeAllViews()
        if (!a.prefs.extractedV2) body.addView(ui.card(20, 14, p.accentSoft).apply { addView(ui.text("Reading your messages for tickets, bookings and parcels. This takes a moment the first time.", 13, 600)) })
        val now = System.currentTimeMillis()
        val today = Dates.startOfDay(now)
        val all = items().filter { filter == "all" || group(it.latest.kind, it.latest.title) == filter }
        val what = when (filter) { "travel" -> "travel plans"; "courier" -> "parcels"; "others" -> "other bookings"; else -> "" }
        fun upcoming(i: Item): Boolean = when (i.latest.kind) {
            PlanEvent.Kind.PARCEL -> i.latest.status !in setOf("Delivered", "Cancelled") && i.latest.date >= now - 14 * DAY
            else -> (i.at ?: i.latest.date) >= today && i.latest.status != "Cancelled"
        }
        val up = all.filter { upcoming(it) }.sortedWith(Comparator { x, y -> java.lang.Long.compare(x.at ?: x.latest.date, y.at ?: y.latest.date) })
        val recent = all.filter { !upcoming(it) }.sortedWith(Comparator { x, y -> java.lang.Long.compare(y.latest.date, x.latest.date) })
        val limit = if (p.large) 4 else 30

        body.addView(ui.sectionTitle("Coming up"))
        if (up.isEmpty()) body.addView(ui.card(22, 20).apply {
            addView(ui.tile(R.drawable.ic_nav_plans, p.accent, 44, 14, p.onAccent))
            addView(ui.space(12))
            addView(ui.text(if (filter == "all") "Nothing coming up" else "No $what coming up", 18, 800))
            addView(ui.text(when (filter) {
                "travel" -> "Train, flight and bus tickets, hotel stays and rides from your messages show here."
                "courier" -> "Parcel and delivery updates from your messages show here, with the expected date."
                "others" -> "Show tickets, table bookings, appointments and other bookings show here."
                else -> "Tickets, bookings and parcel updates from your messages show here as cards with dates."
            }, 13, 500, p.muted).apply { setPadding(0, ui.dp(4), 0, 0) })
        })
        for (i in up.take(limit)) body.addView(planCard(i))
        if (recent.isNotEmpty()) {
            body.addView(ui.sectionTitle("Recent"))
            for (i in recent.take(if (p.large) 3 else 20)) body.addView(planCard(i))
        }
        body.addView(ui.text("Read from messages on this phone. Nothing leaves the phone.", 12, 500, p.muted).apply {
            setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(24)); gravity = Gravity.CENTER
        })
    }

    private fun planCard(i: Item): View {
        val r = i.latest
        val card = ui.card(20, 16)
        val top = ui.row(12)
        val (icon, color) = when (r.kind) {
            PlanEvent.Kind.TRAVEL -> R.drawable.ic_plane to Look.color(Topic.Kind.TRAVEL)
            PlanEvent.Kind.PARCEL -> R.drawable.ic_box to Look.color(Topic.Kind.PARCEL)
            PlanEvent.Kind.BOOKING -> R.drawable.ic_check to Look.color(Topic.Kind.PHONE)
        }
        top.addView(ui.tile(icon, color, 40, 12))
        val t = ui.col(2)
        t.addView(ui.text(r.title, 14, 700, p.text, 2))
        t.addView(ui.text(r.kind.label + (r.ref?.let { " · " + (if (r.kind == PlanEvent.Kind.TRAVEL && it.all { c -> c.isDigit() } && it.length == 10) "PNR $it" else it) } ?: ""), 12, 500, p.muted, 1))
        top.addView(t, ui.lp(0, ui.wrap(), 1f))
        val good = r.status in setOf("Delivered", "Confirmed", "Booked")
        val bad = r.status in setOf("Cancelled", "Waitlisted", "Return", "Changed")
        top.addView(ui.pill(r.status.uppercase(), if (bad) p.amberSoft else if (good) p.greenSoft else p.accentSoft, if (bad) p.amberText else if (good) p.greenText else p.accent, 10, 800))
        card.addView(top)
        val at = i.at
        val dateLine = when {
            at != null && r.kind == PlanEvent.Kind.PARCEL -> (if (r.status == "Delivered") "Delivered " + dayText(r.date) else "Expected ${dayText(at)}")
            at != null -> dayText(at) + " · " + whenText(at)
            r.kind == PlanEvent.Kind.PARCEL && r.status == "Delivered" -> "Delivered ${dayText(r.date)}"
            else -> "Last update ${dayText(r.date)}"
        }
        card.addView(ui.text(dateLine, 15, 800).apply { setPadding(0, ui.dp(10), 0, 0) })
        if (i.updates > 1) card.addView(ui.text("${i.updates} updates · latest ${Fmt.short(a, r.date)}", 12, 500, p.muted).apply { setPadding(0, ui.dp(2), 0, 0) })
        if (r.threadId > 0) {
            card.background = ui.ripple(ui.rounded(p.surface, 20), 20)
            card.isClickable = true; card.isFocusable = true
            card.setOnClickListener { a.push(ThreadScreen(a, r.threadId)) }
        }
        return card
    }
}
