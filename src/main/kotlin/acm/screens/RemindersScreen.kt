package `in`.acmpro.smsmaster.screens

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.Screen
import `in`.acmpro.smsmaster.core.Dates
import `in`.acmpro.smsmaster.core.MoneyEvent
import `in`.acmpro.smsmaster.core.PlanEvent
import `in`.acmpro.smsmaster.core.Rupees
import `in`.acmpro.smsmaster.core.Tag
import `in`.acmpro.smsmaster.core.Topic
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.data.Db
import `in`.acmpro.smsmaster.data.Derive
import `in`.acmpro.smsmaster.data.MoneyView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Reminders (spec 7): bills and card dues, trips, bookings and deliveries read from messages.
 * Each links to its source message. Complete and Dismiss are local marks: completing a bill reminder
 * never means the bill is paid. Overdue, upcoming and completed are kept apart.
 */
class RemindersScreen(a: MainActivity) : Screen(a) {
    private lateinit var body: LinearLayout
    private var items: List<Rem> = emptyList()
    private var states: Map<String, String> = emptyMap()
    private var showDone = false

    data class Rem(val id: String, val title: String, val desc: String, val at: Long, val estimated: Boolean,
                   val icon: Int, val color: Int, val threadId: Long, val tag: Tag? = null, val smsId: Long = 0)

    override fun build(): View {
        val (root, b) = a.page(a.header("Reminders", false))
        body = b
        return root
    }

    override fun onShow() {
        Derive.ensure(a)
        Bg.run {
            val now = System.currentTimeMillis()
            val db = Db.get(a)
            val money = db.money(now - 120 * DAY)
            val plans = db.plans(now - 45 * DAY)
            val st = db.reminderStates()
            val out = ArrayList<Rem>()
            // Bills and EMIs: latest message per biller with a due date.
            val bills = LinkedHashMap<String, Db.MoneyRow>()
            for (r in money) if (r.kind == MoneyEvent.Kind.BILL_DUE && r.due != null) {
                val k = r.who + ":" + (r.account ?: ""); val h = bills[k]; if (h == null || r.date > h.date) bills[k] = r
            }
            for (r in bills.values) if (r.due!! >= now - 30 * DAY) out.add(Rem("bill:${r.who}:${r.account ?: ""}:${Dates.startOfDay(r.due)}",
                (r.account ?: "Bill") + " \u2022 " + `in`.acmpro.smsmaster.core.Sender.displayName(r.who),
                Rupees.show(r.amount) + " \u2022 Payment due", r.due, false, R.drawable.ic_bolt, Look.color(Topic.Kind.BILL), r.threadId, Tag.BILL, r.smsId))
            // Credit card statements
            for (c in MoneyView.cards(money)) {
                val due = c.due ?: continue
                if (due < now - 30 * DAY) continue
                val src = money.firstOrNull { it.kind == MoneyEvent.Kind.CARD_DUE && it.date == c.statementAt }
                val thread = src?.threadId ?: 0
                val left = if (c.settled) "Payment received" else Rupees.show(c.left) + " \u2022 Card payment due"
                out.add(Rem("card:${c.who}:${c.account ?: ""}:${Dates.startOfDay(due)}", "Credit card" + (c.account?.let { " XX$it" } ?: "") + " \u2022 " + `in`.acmpro.smsmaster.core.Sender.displayName(c.who),
                    left, due, false, R.drawable.ic_card, Look.color(Topic.Kind.CARD), thread, Tag.BILL, src?.smsId ?: 0))
            }
            // Trips, bookings and parcels with a date: one per reference, latest status wins.
            val groups = LinkedHashMap<String, Db.PlanRow>()
            for (r in plans) {
                val k = r.kind.key + ":" + (r.ref?.uppercase(Locale.ROOT) ?: (r.title + ":" + (r.at ?: r.date / DAY)))
                val h = groups[k]; if (h == null || r.date > h.date) groups[k] = if (h != null && r.at == null) r.copy(at = h.at) else r
            }
            for ((k, r) in groups) {
                if (r.status == "Cancelled") continue
                val parcel = r.kind == PlanEvent.Kind.PARCEL
                if (parcel && r.status == "Delivered") continue
                val at = r.at ?: if (parcel) r.date + DAY else continue
                val (icon, color, what) = when (r.kind) {
                    PlanEvent.Kind.TRAVEL -> Triple(R.drawable.ic_plane, Look.color(Topic.Kind.TRAVEL), "Travel")
                    PlanEvent.Kind.PARCEL -> Triple(R.drawable.ic_box, Look.color(Topic.Kind.PARCEL), "Delivery expected")
                    PlanEvent.Kind.BOOKING -> Triple(R.drawable.ic_check, Look.color(Topic.Kind.PHONE), "Booking")
                }
                out.add(Rem("plan:$k", r.title, what + (r.ref?.let { " \u2022 $it" } ?: "") + if (r.status.isNotBlank()) " \u2022 ${r.status}" else "",
                    at, r.at == null, icon, color, r.threadId))
            }
            Bg.ui { items = out; states = st; render() }
        }
    }

    private fun render() {
        body.removeAllViews()
        val today = Dates.startOfDay(System.currentTimeMillis())
        val open = items.filter { states[it.id] == null }
        val done = items.filter { states[it.id] == "done" }.sortedWith(Comparator { x, y -> java.lang.Long.compare(y.at, x.at) })
        val overdue = open.filter { it.at < today }.sortedWith(Comparator { x, y -> java.lang.Long.compare(x.at, y.at) })
        val upcoming = open.filter { it.at >= today }.sortedWith(Comparator { x, y -> java.lang.Long.compare(x.at, y.at) })

        val sum = ui.row(10)
        fun box(label: String, n: Int, color: Int) = ui.card(18, 14).apply {
            addView(ui.text(label, 12, 600, p.muted)); addView(ui.text(n.toString(), 24, 700, color))
        }
        sum.addView(box("Upcoming", upcoming.size, p.text), ui.lp(0, ui.wrap(), 1f))
        sum.addView(box("Overdue", overdue.size, if (overdue.isEmpty()) p.text else p.red), ui.lp(0, ui.wrap(), 1f))
        sum.addView(box("Completed", done.size, p.text), ui.lp(0, ui.wrap(), 1f))
        body.addView(sum)

        if (!a.prefs.extractedV4) body.addView(ui.card(20, 14, p.accentSoft).apply { addView(ui.text("Reading your messages for bills, trips and deliveries. This takes a moment the first time.", 13, 600)) })

        if (overdue.isNotEmpty()) { body.addView(ui.sectionTitle("Overdue")); for (r in overdue) body.addView(card(r, false)) }
        body.addView(ui.sectionTitle("Upcoming"))
        if (upcoming.isEmpty()) body.addView(ui.card(20, 18).apply {
            addView(ui.text("Nothing coming up", 16, 700))
            addView(ui.text("Bills, card dues, trips, bookings and deliveries found in your messages show here with their dates.", 13, 500, p.muted).apply { setPadding(0, ui.dp(4), 0, 0) })
        })
        for (r in upcoming.take(if (p.large) 5 else 40)) body.addView(card(r, false))

        if (done.isNotEmpty()) {
            body.addView(ui.text((if (showDone) "Hide completed" else "Show completed (${done.size})"), 14, 700, p.accent).apply {
                setPadding(ui.dp(4), ui.dp(12), ui.dp(4), ui.dp(12)); background = ui.ripple(null, 12); isClickable = true
                setOnClickListener { showDone = !showDone; render() }
            })
            if (showDone) for (r in done.take(30)) body.addView(card(r, true))
        }
        body.addView(ui.text("Completing a reminder only marks it done here. It doesn't pay or settle a bill.", 12, 500, p.muted).apply {
            setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(24)); gravity = Gravity.CENTER
        })
    }

    private fun card(r: Rem, isDone: Boolean): View {
        val c = ui.card(20, 16)
        val top = ui.row(12)
        top.addView(ui.tile(r.icon, r.color, 40, 12))
        val t = ui.col(2)
        t.addView(ui.text((if (r.estimated) "About " else "") + FMT.format(Date(r.at)) + " \u2022 " + rel(r.at), 12, 600, if (!isDone && r.at < Dates.startOfDay(System.currentTimeMillis())) p.red else p.muted))
        t.addView(ui.text(r.title, 15, 700, p.text, 2).apply { if (isDone) paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG })
        t.addView(ui.text(r.desc, 13, 500, p.muted, 2))
        top.addView(t, ui.lp(0, ui.wrap(), 1f))
        c.addView(top)
        val acts = ui.row(8).apply { setPadding(0, ui.dp(10), 0, 0) }
        acts.addView(ui.softButton(if (isDone) "Undo" else "Complete") { setState(r, if (isDone) null else "done") })
        if (!isDone) acts.addView(ui.softButton("Dismiss") { setState(r, "dismissed"); a.toast("Reminder dismissed") })
        if (r.threadId > 0 || r.smsId > 0) acts.addView(ui.text("View source", 13, 700, p.accent).apply {
            setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10)); background = ui.ripple(null, 12); isClickable = true
            setOnClickListener {
                if (r.threadId > 0) a.push(ThreadScreen(a, r.threadId))
                else Bg.run { val t = `in`.acmpro.smsmaster.data.SmsStore(a).smsById(r.smsId)?.threadId ?: 0; Bg.ui { if (t > 0) a.push(ThreadScreen(a, t)) else a.toast("The source message is no longer on this phone") } }
            }
        })
        c.addView(acts)
        return c
    }

    private fun setState(r: Rem, s: String?) {
        Bg.run { Db.get(a).setReminderState(r.id, s); val st = Db.get(a).reminderStates(); Bg.ui { states = st; render() } }
    }

    private fun rel(t: Long): String {
        val d = ((Dates.startOfDay(t) - Dates.startOfDay(System.currentTimeMillis())) / DAY).toInt()
        return when { d < -1 -> "${-d} days ago"; d == -1 -> "Yesterday"; d == 0 -> "Today"; d == 1 -> "Tomorrow"; else -> "In $d days" }
    }

    companion object {
        private const val DAY = 24L * 3600 * 1000
        private val FMT = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
    }
}
