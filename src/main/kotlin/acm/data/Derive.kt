package `in`.acmpro.smsmaster.data

import android.content.Context
import android.provider.Telephony
import `in`.acmpro.smsmaster.core.Banks
import `in`.acmpro.smsmaster.core.Dates
import `in`.acmpro.smsmaster.core.Extract
import `in`.acmpro.smsmaster.core.MoneyEvent
import `in`.acmpro.smsmaster.core.Rupees
import `in`.acmpro.smsmaster.core.Sender
import `in`.acmpro.smsmaster.core.Spend
import `in`.acmpro.smsmaster.msg.Notifier
import java.util.Calendar
import java.util.Locale

/**
 * Reads money and plan facts out of messages and keeps them in our own database for the Money
 * and Plans tabs. Everything stays on the phone. Safe to run again: rows are keyed by message id.
 */
object Derive {
    private const val DAY = 24L * 3600 * 1000

    /** One new message, as it arrives. */
    fun one(ctx: Context, smsId: Long, threadId: Long, address: String, body: String, date: Long) {
        if (smsId <= 0) return
        val db = Db.get(ctx)
        Extract.money(address, body, date)?.let { m -> db.putMoney(listOf(moneyRow(smsId, address, body, date, m))) }
        Extract.plan(address, body, date)?.let { pl ->
            db.putPlans(listOf(Db.PlanRow(smsId, pl.kind, pl.title, pl.ref, pl.status, pl.at, date, threadId)))
        }
        balanceRow(smsId, threadId, address, body, date)?.let { db.putBalances(listOf(it)) }
    }

    /** 0.8: a debit also gets its payee, built-in category and whether the chart leaves it out. */
    fun moneyRow(smsId: Long, address: String, body: String, date: Long, m: MoneyEvent): Db.MoneyRow {
        val base = Db.MoneyRow(smsId, m.kind, m.who, m.account, m.amount, m.due, m.minDue, date, Sender.key(address))
        if (m.kind != MoneyEvent.Kind.DEBIT) return base
        val t = body.lowercase(Locale.ROOT)
        val cardSpend = (t.contains("credit card") || t.contains("card ending") || t.contains(" card ")) && !t.contains("debit card") &&
            (t.contains("spent") || t.contains("used at") || t.contains("purchase") || t.contains("txn of") || t.contains("transaction of"))
        val s = Spend.read(body, cardSpend)
        return base.copy(payee = s.payee, category = s.category.key, skip = s.skip?.key)
    }

    private fun balanceRow(smsId: Long, threadId: Long, address: String, body: String, date: Long): Db.BalanceRow? =
        Banks.balance(address, body)?.let { b -> Db.BalanceRow(smsId, b.bank.key, b.bank.name, b.bank.short, b.account, b.amount, date, threadId, Sender.key(address)) }

    @Volatile private var running = false

    /** Reads the last 13 months of received messages. Used once after the upgrades to 0.2, 0.6 and 0.8, and by "Sort again". */
    fun all(ctx: Context) {
        if (running) return
        running = true
        try {
            val db = Db.get(ctx)
            val since = System.currentTimeMillis() - 400 * DAY
            val money = ArrayList<Db.MoneyRow>()
            val plans = ArrayList<Db.PlanRow>()
            val bals = ArrayList<Db.BalanceRow>()
            ctx.contentResolver.query(
                Telephony.Sms.CONTENT_URI, arrayOf("_id", "thread_id", "address", "body", "date"),
                "type=1 AND date>=?", arrayOf(since.toString()), "date DESC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0); val thread = c.getLong(1)
                    val address = c.getString(2) ?: continue
                    val body = c.getString(3) ?: continue
                    val date = c.getLong(4)
                    Extract.money(address, body, date)?.let { m -> money.add(moneyRow(id, address, body, date, m)) }
                    Extract.plan(address, body, date)?.let { pl -> plans.add(Db.PlanRow(id, pl.kind, pl.title, pl.ref, pl.status, pl.at, date, thread)) }
                    balanceRow(id, thread, address, body, date)?.let { bals.add(it) }
                    if (bals.size >= 300) { db.putBalances(bals); bals.clear() }
                    if (money.size >= 300) { db.putMoney(money); money.clear() }
                    if (plans.size >= 300) { db.putPlans(plans); plans.clear() }
                }
            }
            db.putMoney(money); db.putPlans(plans); db.putBalances(bals)
            Prefs(ctx).extractedV2 = true
            Prefs(ctx).extractedV3 = true
            Prefs(ctx).extractedV4 = true
            Changes.fire()
        } catch (e: Exception) {
            android.util.Log.e("SMSM", "derive", e)
        } finally { running = false }
    }

    /** Runs [all] in the background if it hasn't run since the upgrade. */
    fun ensure(ctx: Context) {
        val app = ctx.applicationContext
        if (Prefs(app).extractedV2 && Prefs(app).extractedV3 && Prefs(app).extractedV4 || running || !SmsStore(app).canRead()) return
        Bg.run { all(app); Reminders.check(app) }
    }
}

/** What the Money tab and the reminders show, worked out from the stored rows. */
object MoneyView {
    private const val DAY = 24L * 3600 * 1000

    data class CardDue(val who: String, val account: String?, val total: Long, val minDue: Long?, val due: Long?, val statementAt: Long, val paid: Long) {
        val key: String get() = "card:$who:${account ?: ""}"
        val settled: Boolean get() = paid >= total
        val left: Long get() = (total - paid).coerceAtLeast(0)
    }

    data class BillDue(val who: String, val name: String, val amount: Long, val due: Long, val at: Long) {
        val key: String get() = "bill:$who:$name"
    }

    data class Month(val start: Long, val spent: Long, val received: Long, val count: Int)

    /** Latest statement per card, with the card payments received after it. */
    fun cards(rows: List<Db.MoneyRow>): List<CardDue> {
        val latest = LinkedHashMap<String, Db.MoneyRow>()
        for (r in rows) if (r.kind == MoneyEvent.Kind.CARD_DUE) {
            val k = r.who + ":" + (r.account ?: "")
            val have = latest[k]
            if (have == null || r.date > have.date) latest[k] = r
        }
        return latest.values.map { s ->
            val paid = rows.filter { it.kind == MoneyEvent.Kind.CARD_PAID && it.date >= s.date && it.who == s.who && (it.account == null || s.account == null || it.account == s.account) }.sumOf { it.amount }
            CardDue(s.who, s.account, s.amount, s.minDue, s.due, s.date, paid)
        }.sortedWith(Comparator { x, y -> java.lang.Long.compare(x.due ?: Long.MAX_VALUE, y.due ?: Long.MAX_VALUE) })
    }

    /** Bills and EMIs with a due date from three days ago onwards, latest message per biller. */
    fun bills(rows: List<Db.MoneyRow>, now: Long = System.currentTimeMillis()): List<BillDue> {
        val latest = LinkedHashMap<String, Db.MoneyRow>()
        for (r in rows) if (r.kind == MoneyEvent.Kind.BILL_DUE && r.due != null) {
            val k = r.who + ":" + (r.account ?: "")
            val have = latest[k]
            if (have == null || r.date > have.date) latest[k] = r
        }
        val from = Dates.startOfDay(now) - 3 * DAY
        return latest.values.filter { (it.due ?: 0) >= from }
            .map { BillDue(it.who, it.account ?: "Bill", it.amount, it.due!!, it.date) }
            .sortedWith(Comparator { x, y -> java.lang.Long.compare(x.due, y.due) })
    }

    /** Spends and credits per calendar month, newest first. */
    fun months(rows: List<Db.MoneyRow>, count: Int = 6): List<Month> {
        val cal = Calendar.getInstance()
        cal.set(Calendar.DAY_OF_MONTH, 1); cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        val out = ArrayList<Month>()
        for (i in 0 until count) {
            val start = cal.timeInMillis
            cal.add(Calendar.MONTH, 1)
            val end = cal.timeInMillis
            cal.add(Calendar.MONTH, -2)
            val inMonth = rows.filter { it.date in start until end }
            val spent = inMonth.filter { it.kind == MoneyEvent.Kind.DEBIT }.sumOf { it.amount }
            val got = inMonth.filter { it.kind == MoneyEvent.Kind.CREDIT }.sumOf { it.amount }
            out.add(Month(start, spent, got, inMonth.count { it.kind == MoneyEvent.Kind.DEBIT || it.kind == MoneyEvent.Kind.CREDIT }))
        }
        // Keep this month always; leave out earlier months with nothing in them.
        return out.filterIndexed { i, m -> i == 0 || m.spent > 0 || m.received > 0 }
    }

    /** One bank account's latest reported balance. */
    data class BankBalance(val bankKey: String, val bankName: String, val bankShort: String, val account: String?, val amount: Long, val at: Long, val threadId: Long) {
        val key: String get() = "$bankKey:${account ?: ""}"
    }

    /**
     * The newest balance per bank account, newest update first. A message that doesn't name the
     * account is counted under that bank's only account when the bank has just one.
     */
    fun balances(rows: List<Db.BalanceRow>): List<BankBalance> {
        val accounts = rows.filter { it.account != null }.groupBy { it.bankKey }.mapValues { e -> e.value.mapNotNull { it.account }.toSet() }
        val latest = LinkedHashMap<String, Db.BalanceRow>()
        for (r in rows) {
            val acct = r.account ?: accounts[r.bankKey]?.singleOrNull()
            val k = r.bankKey + ":" + (acct ?: "")
            val have = latest[k]
            if (have == null || r.date > have.date) latest[k] = if (acct != r.account) r.copy(account = acct) else r
        }
        // With two or more accounts at one bank, a message that names none can't be placed, so it's left out.
        val named = latest.values.filter { it.account != null }.map { it.bankKey }.toSet()
        return latest.values
            .filter { it.account != null || it.bankKey !in named }
            .map { BankBalance(it.bankKey, it.bankName, it.bankShort, it.account, it.amount, it.date, it.threadId) }
            .sortedWith(Comparator { x, y -> java.lang.Long.compare(y.at, x.at) })
    }

    /** Bank tag for a money row, from its sender. */
    fun bankOf(r: Db.MoneyRow): `in`.acmpro.smsmaster.core.Banks.Bank? =
        `in`.acmpro.smsmaster.core.Banks.of(r.senderKey.ifBlank { r.who }) ?: `in`.acmpro.smsmaster.core.Banks.of(r.who)

    fun monthName(start: Long): String = java.text.SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(start)
}

/** Quiet reminders a day or two before a card or bill is due. Each one is sent once. */
object Reminders {
    private const val DAY = 24L * 3600 * 1000

    fun check(ctx: Context) {
        val days = Prefs(ctx).reminderDays
        if (days <= 0) return
        val db = Db.get(ctx)
        val now = System.currentTimeMillis()
        val today = Dates.startOfDay(now)
        val rows = db.money(now - 120 * DAY)
        val fmt = java.text.SimpleDateFormat("d MMM", Locale.getDefault())
        var n = 0
        for (c in MoneyView.cards(rows)) {
            val due = c.due ?: continue
            if (c.settled) continue
            val d = Dates.startOfDay(due)
            if (today < d - days * DAY || today > d) continue
            val item = c.key + ":" + d
            if (db.wasReminded(item)) continue
            val card = if (c.account != null) "${c.who} card ending ${c.account}" else "${c.who} card"
            Notifier.reminder(ctx, 66000 + (item.hashCode() and 0xFFF), "$card due ${fmt.format(due)}",
                "${Rupees.show(c.left)} is due on ${fmt.format(due)}." + (c.minDue?.let { " Minimum ${Rupees.show(it)}." } ?: ""), "open.money")
            db.markReminded(item); n++
        }
        for (b in MoneyView.bills(rows, now)) {
            val d = Dates.startOfDay(b.due)
            if (today < d - days * DAY || today > d) continue
            val item = b.key + ":" + d
            if (db.wasReminded(item)) continue
            Notifier.reminder(ctx, 66000 + (item.hashCode() and 0xFFF), "${b.name} due ${fmt.format(b.due)}",
                "${Rupees.show(b.amount)} to ${b.who}, due on ${fmt.format(b.due)}.", "open.money")
            db.markReminded(item); n++
        }
        if (n > 0) android.util.Log.i("SMSM", "reminders: $n")
    }
}
