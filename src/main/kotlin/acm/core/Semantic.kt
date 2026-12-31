package `in`.acmpro.smsmaster.core

import java.util.Locale

/** A message's semantic tag (spec 6). Colours are fixed and independent of the app accent. */
enum class Tag(val label: String, val light: Long, val dark: Long) {
    CREDIT("Credit", 0xFF20764B, 0xFF8CD5AF),
    DEBIT("Debit", 0xFFB73D45, 0xFFF3A5A5),
    REFUND("Refund", 0xFF168A80, 0xFF8FD3CB),
    BILL("Bill due", 0xFF936315, 0xFFEAC27C),
    FAILED("Failed", 0xFFB73D45, 0xFFF3A5A5),
    REVERSAL("Reversal", 0xFF66727F, 0xFFB8C0CA),
    OTP("OTP", 0xFF4169D8, 0xFFA9BEF5),
    OFFER("Offer", 0xFF8358C5, 0xFFC9B3EC);

    /** Sign shown before the amount: money in is +, money out is −, everything else has none. */
    val sign: String get() = when (this) { CREDIT, REFUND -> "+"; DEBIT -> "\u2212"; else -> "" }
    /** Arrow or symbol drawn with the tag, so colour is never the only cue. */
    val symbol: String get() = when (this) {
        CREDIT -> "\u2199"; DEBIT -> "\u2197"; REFUND -> "\u21A9"; BILL -> "\u25A4"; FAILED -> "\u2715"
        REVERSAL -> "\u21C4"; OTP -> "\u26BF"; OFFER -> "%"
    }

    companion object { fun of(name: String?): Tag? = values().firstOrNull { it.name == name } }
}

/**
 * Tags one message from its text alone, on the phone. Uncertain messages get no tag rather than a
 * guess. Failed transactions, refunds and reversals are told apart from ordinary credits and debits,
 * and "credit card", "available balance" or "limit" never count as money received.
 */
object Semantic {
    data class Result(val tag: Tag, val amount: Long?)

    private fun has(t: String, vararg w: String) = w.any { t.contains(it) }
    private val MONEYISH = listOf("debit", "credit", "txn", "transaction", "payment", "upi", "a/c", "acct", "account", "card", "rs", "inr", "₹")

    fun of(address: String, body: String, date: Long = System.currentTimeMillis()): Result? {
        if (body.isBlank()) return null
        val t = body.lowercase(Locale.ROOT)
        val amount = Rupees.all(body).firstOrNull { (r, _) ->
            !Regex("(?i)(bal|balance|limit)[^0-9]{0,12}$").containsMatchIn(body.substring(0, r.first).takeLast(16))
        }?.second
        val code = CodeDetector.detect(body)
        val moneyWords = has(t, "debited", "credited", "spent", "refund", "reversed", "sent rs", "sent inr", "sent ₹")
        // A delivery or handover code isn't a login OTP: leave it untagged (spec: delivery PIN is a later Smart Peek).
        val delivery = has(t, "delivery code", "out for delivery", "handover", "delivery pin", "share this code with the delivery", "delivered")
        if (code != null && !moneyWords && !delivery) return Result(Tag.OTP, null)
        // A reversal that has happened ("reversed to your A/c") comes before failed, whose text often says "will be reversed".
        if (amount != null && has(t, "reversed to", "reversed in", "reversed for", "has been reversed", "is reversed", "reversal of", "reversal for", "amount reversed") &&
            !has(t, "will be reversed", "would be reversed")) return Result(Tag.REVERSAL, amount)
        if (amount != null && has(t, "failed", "declined", "unsuccessful", "could not be processed", "not processed", "has been rejected") &&
            MONEYISH.any { t.contains(it) } && !has(t, "offer", "win ")) return Result(Tag.FAILED, amount)
        if (amount != null && has(t, "refund") && !has(t, "no refund", "non-refundable", "refundable deposit")) {
            if (has(t, "refunded", "refund of", "refund has been", "refund for", "refund received", "refund initiated", "refund processed", "credited")) return Result(Tag.REFUND, amount)
        }
        val m = try { Extract.money(address, body, date) } catch (_: Exception) { null }
        if (m != null) return when (m.kind) {
            MoneyEvent.Kind.DEBIT -> Result(Tag.DEBIT, m.amount)
            MoneyEvent.Kind.CREDIT -> Result(Tag.CREDIT, m.amount)
            MoneyEvent.Kind.CARD_DUE, MoneyEvent.Kind.BILL_DUE -> Result(Tag.BILL, m.amount)
            MoneyEvent.Kind.CARD_PAID -> null
        }
        if (Sender.dltParts(address)?.third == 'P') return Result(Tag.OFFER, null)
        return null
    }
}
