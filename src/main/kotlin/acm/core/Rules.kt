package `in`.acmpro.smsmaster.core

import java.util.Locale

/** Inbox buckets. QUIET is internal (blocked senders) and never shown as a chip. */
enum class Bucket(val key: String, val label: String) {
    PEOPLE("people", "People"),
    UPDATES("updates", "Updates"),
    DEALS("deals", "Deals"),
    QUIET("quiet", "Spam");

    companion object {
        fun of(key: String?): Bucket? = values().firstOrNull { it.key == key }
    }
}

/** What kind of sender an address is. */
object Sender {
    // Indian DLT headers: two-letter operator/circle prefix, 3-9 char header, optional -S/-T/-P/-G suffix.
    private val DLT = Regex("^([A-Z]{2})-([A-Z0-9]{3,9})(?:-([STPG]))?$", RegexOption.IGNORE_CASE)
    private val HEADER_ONLY = Regex("^[A-Z0-9]{3,9}$", RegexOption.IGNORE_CASE)

    /** True when the address is a business header that can't take replies (letters in it, or a short code). */
    fun isBusiness(address: String): Boolean {
        val a = address.trim()
        if (a.isEmpty()) return false
        if (a.any { it.isLetter() }) return true
        val digits = a.filter { it.isDigit() }
        return digits.length in 3..6 && !a.startsWith("+")
    }

    fun dltParts(address: String): Triple<String, String, Char?>? {
        val m = DLT.matchEntire(address.trim()) ?: return null
        val suffix = m.groupValues[3].takeIf { it.isNotEmpty() }?.uppercase(Locale.ROOT)?.first()
        return Triple(m.groupValues[1].uppercase(Locale.ROOT), m.groupValues[2].uppercase(Locale.ROOT), suffix)
    }

    /**
     * A stable key for "this sender", used by Move to and Block. DLT headers lose their
     * operator prefix and suffix so AX-NOVABK and VM-NOVABK-T count as one sender.
     * Phone numbers keep their last 10 digits.
     */
    fun key(address: String): String {
        val a = address.trim()
        dltParts(a)?.let { return it.second }
        if (a.any { it.isLetter() }) return a.uppercase(Locale.ROOT).replace(" ", "")
        val digits = a.filter { it.isDigit() }
        return if (digits.length > 10) digits.takeLast(10) else digits.ifEmpty { a }
    }

    /** Name to show for a sender with no saved contact. */
    fun displayName(address: String): String {
        dltParts(address)?.let { return it.second }
        return address.trim()
    }

    fun isHeaderLike(address: String): Boolean = dltParts(address) != null || HEADER_ONLY.matches(address.trim()) && address.any { it.isLetter() }
}

/**
 * On-device sorting engine. Rule order (spec F2):
 * 0. the user's own Move to rule for this sender
 * 1. Indian sender-ID suffix (-T/-S/-G -> Updates, -P -> Deals)
 * 2. saved contact -> People
 * 3. pattern rules on the text
 * 4. fallback: phone numbers -> People, business headers -> Updates
 */
object Sorter {
    private val DEAL_WORDS = listOf(
        "% off", "offer", "sale", "discount", "cashback", "coupon", "deal", "shop now", "buy now", "t&c", "t & c",
        "limited time", "hurry", "free gift", "flat ", "upto", "up to", "lowest price", "exclusive", "voucher",
        "click", "subscribe", "best price", "grab", "win ", "lucky", "festive", "loan offer", "pre-approved",
        "pre approved", "apply now", "download the app", "register now", "visit our", "new arrivals", "renew this",
        "extra months", "unsubscribe", "to stop", "opt out", "optout"
    )
    private val UPDATE_WORDS = listOf(
        "debited", "credited", "a/c", "acct", "account", "avl bal", "available balance", "balance", "txn",
        "transaction", "upi", "imps", "neft", "rtgs", "otp", "one time password", "verification", "code",
        "bill", "due", "payment", "paid", "received", "order", "delivered", "shipped", "out for delivery",
        "dispatched", "parcel", "courier", "booking", "booked", "pnr", "ticket", "flight", "train", "boarding",
        "recharge", "validity", "policy", "premium", "statement", "emi", "appointment", "refund", "invoice",
        "kyc", "e-mandate", "autopay", "electricity", "gas", "water bill", "sim", "data pack", "password",
        "login", "sign-in", "sign in"
    )

    fun classify(address: String, body: String, isContact: Boolean, userRule: Bucket? = null): Bucket {
        if (userRule != null) return userRule
        Sender.dltParts(address)?.third?.let { suffix ->
            return if (suffix == 'P') Bucket.DEALS else Bucket.UPDATES
        }
        if (isContact) return Bucket.PEOPLE
        val text = body.lowercase(Locale.ROOT)
        val business = Sender.isBusiness(address)
        if (CodeDetector.detect(body) != null) return Bucket.UPDATES
        val deal = DEAL_WORDS.count { text.contains(it) }
        val upd = UPDATE_WORDS.count { text.contains(it) } + (if (Money.amount(body) != null) 1 else 0)
        if (business) {
            if (deal > 0 && deal >= upd) return Bucket.DEALS
            return Bucket.UPDATES
        }
        // Phone numbers: personal unless the text reads clearly as business.
        if (deal >= 2 && deal > upd) return Bucket.DEALS
        if (upd >= 2) return Bucket.UPDATES
        return Bucket.PEOPLE
    }
}

/** An OTP (one-time password) found in a message. */
/** [stated] is false when the SMS gives no validity and [validMinutes] is only an estimate. */
data class FoundCode(val code: String, val label: String, val validMinutes: Int, val stated: Boolean = true)

/**
 * Finds one-time codes: a 4-8 character code near a cue word (OTP, code, PIN, password,
 * verification...), in English or common Hinglish.
 */
object CodeDetector {
    private val CUE = Regex(
        "(?i)\\b(otp|one[ -]?time[ -]?(?:password|passcode|code|pin)|verification|verify|code|pin|passcode|password|" +
            "security code|auth(?:entication)?|login|sign[ -]?in|handover|kod|sankhya)\\b"
    )
    private val TOKEN = Regex("(?<![A-Za-z0-9₹\$.,/:-])(?:[A-Z]-)?([0-9]{4,8}|[0-9]{3}[ -][0-9]{3}|[A-Za-z0-9]{4,8})(?![A-Za-z0-9/:%]|[.,][0-9])")
    private val MONEY_BEFORE = Regex("(?i)(rs\\.?|inr|₹|\\$|usd|amt|amount|bal)\\s*$")
    private val MASK_BEFORE = Regex("(?i)(a/c|acct|account|card|ending|xx|\\*\\*|no\\.?|number|ref|pnr|order|awb|id|ca|txn|upi ref|call|toll[- ]free)\\s*[:#]?\\s*$")
    private val VALID = Regex("(?i)(?:valid|expires?|expiring)\\s*(?:for|in|within)?\\s*(\\d{1,3})\\s*(min|mins|minutes|minute|hr|hrs|hour|hours|sec|secs|seconds)")
    private val PURPOSE = Regex("(?i)\\b(?:for|to)\\s+(?:your\\s+)?([A-Za-z][A-Za-z ]{2,30}?)(?:\\s*[.,:;!]|\\s+(?:is|on|at|of|valid|and|please|do|never)\\b|\\s*$)")

    fun detect(body: String): FoundCode? {
        val cues = CUE.findAll(body).map { it.range }.toList()
        if (cues.isEmpty()) return null
        var best: String? = null
        var bestScore = Int.MAX_VALUE
        for (m in TOKEN.findAll(body)) {
            val raw = m.groupValues[1]
            val compact = raw.replace(" ", "").replace("-", "")
            if (compact.length !in 4..8) continue
            val digits = compact.count { it.isDigit() }
            val isNumeric = digits == compact.length
            if (!isNumeric) {
                // Letters + digits codes must have at least two digits and not be an ordinary word.
                if (digits < 2 || compact.count { it.isLetter() } < 1) continue
                if (compact.any { it.isLowerCase() } && compact.any { it.isUpperCase() }) continue
            }
            val before = body.substring(0, m.range.first)
            if (MONEY_BEFORE.containsMatchIn(before.takeLast(8))) continue
            if (MASK_BEFORE.containsMatchIn(before.takeLast(14))) continue
            if (isNumeric && compact.length == 4 && (compact.startsWith("19") || compact.startsWith("20")) &&
                Regex("(?i)(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec|-|/)\\s*$").containsMatchIn(before.takeLast(6))) continue
            if (CUE.matches(raw)) continue
            val dist = cues.minOf { r ->
                when {
                    m.range.first > r.last -> m.range.first - r.last
                    r.first > m.range.last -> r.first - m.range.last
                    else -> 0
                }
            }
            if (dist > 60) continue
            val score = dist + (if (isNumeric) 0 else 15)
            if (score < bestScore) { bestScore = score; best = compact }
        }
        val code = best ?: return null
        val v = statedValidity(body)
        return FoundCode(code, purpose(body), v ?: 10, v != null)
    }

    fun validity(body: String): Int = statedValidity(body) ?: 10

    /** Minutes of validity the SMS states, or null when it states none. */
    fun statedValidity(body: String): Int? {
        val m = VALID.find(body) ?: return null
        val n = m.groupValues[1].toIntOrNull() ?: return null
        val unit = m.groupValues[2].lowercase(Locale.ROOT)
        return when {
            unit.startsWith("h") -> (n * 60).coerceAtMost(24 * 60)
            unit.startsWith("s") -> 1
            else -> n.coerceIn(1, 24 * 60)
        }
    }

    fun purpose(body: String): String {
        val m = PURPOSE.find(body) ?: return "OTP"
        val p = m.groupValues[1].trim()
        val stop = setOf("you", "the", "this", "use", "any", "anyone", "share", "login to", "log in")
        if (p.lowercase(Locale.ROOT) in stop || p.length < 3) return "OTP"
        return p.replaceFirstChar { it.uppercase() }
    }

    /** "482913" -> "482 913" for easy reading. */
    fun pretty(code: String): String = when {
        code.length == 6 -> code.substring(0, 3) + " " + code.substring(3)
        code.length == 8 -> code.substring(0, 4) + " " + code.substring(4)
        else -> code
    }

    /** The OTP with every character hidden, keeping the grouping: "••• •••". */
    fun masked(code: String): String = pretty(code).map { if (it == ' ') ' ' else '\u2022' }.joinToString("")
}

/** Light money reading used for the tag on an inbox row. The Money tab uses [Extract]. */
object Money {
    private val AMOUNT = Regex("(?i)(?:rs\\.?|inr|₹)\\s?([0-9][0-9,]*(?:\\.[0-9]{1,2})?)")

    fun amount(body: String): String? = AMOUNT.find(body)?.groupValues?.get(1)?.trimEnd('.', ',')

    /** "Debit ₹1,240" / "Credit ₹500", or null. */
    fun tag(body: String): String? {
        val a = amount(body) ?: return null
        val t = body.lowercase(Locale.ROOT)
        val shown = "₹" + a.substringBefore(".00").let { if (it.endsWith(".0")) it.dropLast(2) else it }
        return when {
            t.contains("debited") || t.contains("spent") || t.contains("paid to") || t.contains("sent to") || t.contains("withdrawn") -> "Debit $shown"
            t.contains("credited") || t.contains("received") || t.contains("deposited") -> "Credit $shown"
            t.contains("due") -> "Due $shown"
            else -> null
        }
    }
}

/** Which flat icon and tile colour a business thread gets. */
object Topic {
    enum class Kind { BANK, CARD, BILL, TRAVEL, DEAL, PARCEL, CODE, PHONE, CHAT }

    fun of(body: String, bucket: Bucket): Kind {
        val t = body.lowercase(Locale.ROOT)
        if (CodeDetector.detect(body) != null) return Kind.CODE
        if (bucket == Bucket.DEALS) return Kind.DEAL
        return when {
            t.contains("card") && (t.contains("spent") || t.contains("due") || t.contains("statement")) -> Kind.CARD
            t.contains("a/c") || t.contains("debited") || t.contains("credited") || t.contains("upi") || t.contains("bal") -> Kind.BANK
            t.contains("pnr") || t.contains("flight") || t.contains("train") || t.contains("boarding") || t.contains("trip") -> Kind.TRAVEL
            t.contains("parcel") || t.contains("deliver") || t.contains("shipped") || t.contains("order") || t.contains("courier") -> Kind.PARCEL
            t.contains("recharge") || t.contains("data") || t.contains("validity") || t.contains("plan") -> Kind.PHONE
            t.contains("bill") || t.contains("electricity") || t.contains("due") -> Kind.BILL
            else -> Kind.CHAT
        }
    }
}
