package `in`.acmpro.smsmaster.core

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Reads dates written the ways Indian banks, billers and travel sites write them. */
object Dates {
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private const val MON = "(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*"
    // 05-Jan-27, 05 Jan 2027, 5th Jan, 05JAN27, 05-JAN-2027
    private val D_MON_Y = Regex("(?i)\\b(\\d{1,2})(?:st|nd|rd|th)?[\\s\\-/.,]*$MON[\\s\\-/.,']*(\\d{2,4})?\\b")
    // Jan 05, 2027 / January 5
    private val MON_D_Y = Regex("(?i)\\b$MON[\\s\\-/.]*(\\d{1,2})(?:st|nd|rd|th)?\\b,?\\s*(\\d{4})?")
    // 05/01/2027, 05-01-27, 05.01.2027
    private val NUM = Regex("\\b(\\d{1,2})[\\-/.](\\d{1,2})[\\-/.](\\d{2,4})\\b")
    // 2027-01-05
    private val ISO = Regex("\\b(20\\d{2})-(\\d{1,2})-(\\d{1,2})\\b")

    /**
     * Every date in [text], as midnight (local time) epoch millis, in the order they appear.
     * [ref] is used to fill a missing year: the date is placed within ±6 months of it.
     */
    fun all(text: String, ref: Long, tz: TimeZone = TimeZone.getDefault()): List<Pair<IntRange, Long>> {
        val out = ArrayList<Pair<IntRange, Long>>()
        fun add(r: IntRange, d: Int, m: Int, y: Int?) {
            if (m !in 1..12 || d !in 1..31) return
            val t = make(d, m, y, ref, tz) ?: return
            if (out.none { it.first.first <= r.last && r.first <= it.first.last }) out.add(r to t)
        }
        for (x in ISO.findAll(text)) add(x.range, x.groupValues[3].toInt(), x.groupValues[2].toInt(), x.groupValues[1].toInt())
        for (x in NUM.findAll(text)) {
            // Indian order: day first.
            add(x.range, x.groupValues[1].toInt(), x.groupValues[2].toInt(), x.groupValues[3].toInt())
        }
        for (x in D_MON_Y.findAll(text)) add(x.range, x.groupValues[1].toInt(), mon(x.groupValues[2]), x.groupValues[3].takeIf { it.isNotEmpty() }?.toInt())
        for (x in MON_D_Y.findAll(text)) add(x.range, x.groupValues[2].toInt(), mon(x.groupValues[1]), x.groupValues[3].takeIf { it.isNotEmpty() }?.toInt())
        return out.sortedWith(Comparator { x, y -> Integer.compare(x.first.first, y.first.first) })
    }

    private fun mon(s: String): Int = MONTHS.indexOf(s.lowercase(Locale.ROOT).take(3)) + 1

    private fun make(d: Int, m: Int, y: Int?, ref: Long, tz: TimeZone): Long? {
        val c = Calendar.getInstance(tz)
        c.timeInMillis = ref
        val refYear = c.get(Calendar.YEAR)
        fun at(year: Int): Long? {
            val k = Calendar.getInstance(tz)
            k.isLenient = false
            k.clear()
            k.set(year, m - 1, d, 0, 0, 0)
            return try { k.timeInMillis } catch (_: Exception) { null }
        }
        if (y != null) {
            val year = if (y < 100) 2000 + y else y
            if (year < 2000 || year > 2100) return null
            return at(year)
        }
        val half = 183L * 86_400_000L
        for (yr in listOf(refYear, refYear + 1, refYear - 1)) {
            val t = at(yr) ?: continue
            if (t in (ref - half)..(ref + half)) return t
        }
        return at(refYear)
    }

    /** First date that appears after one of the cue words ("due", "by", "on"...), or null. */
    fun after(text: String, cue: Regex, ref: Long): Long? {
        val dates = all(text, ref)
        if (dates.isEmpty()) return null
        val cues = cue.findAll(text).map { it.range.last }.toList()
        for (c in cues) dates.firstOrNull { it.first.first > c && it.first.first - c < 40 }?.let { return it.second }
        return null
    }

    fun startOfDay(t: Long, tz: TimeZone = TimeZone.getDefault()): Long {
        val c = Calendar.getInstance(tz); c.timeInMillis = t
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }
}

/** Rupee amounts, in paise so sums stay exact. */
object Rupees {
    private val AMT = Regex("(?i)(?:rs\\.?|inr|₹)\\s?([0-9][0-9,]*(?:\\.[0-9]{1,2})?)")

    fun all(text: String): List<Pair<IntRange, Long>> = AMT.findAll(text).mapNotNull { m ->
        parse(m.groupValues[1])?.let { m.range to it }
    }.toList()

    fun parse(s: String): Long? {
        val clean = s.replace(",", "").trimEnd('.')
        if (clean.isEmpty()) return null
        val parts = clean.split('.')
        val whole = parts[0].toLongOrNull() ?: return null
        val frac = parts.getOrNull(1)?.padEnd(2, '0')?.take(2)?.toLongOrNull() ?: 0
        return whole * 100 + frac
    }

    /** First amount that follows a cue ("total due", "amount due"...) within a short distance. */
    fun after(text: String, cue: Regex): Long? {
        val amts = all(text)
        for (c in cue.findAll(text)) amts.firstOrNull { it.first.first >= c.range.last && it.first.first - c.range.last < 30 }?.let { return it.second }
        return null
    }

    /** What an amount shows as while numbers are hidden. Same for every amount, so nothing leaks its size. */
    const val MASKED = "₹ \u2022\u2022\u2022\u2022"

    /** "₹12,345" or "₹12,345.50", Indian grouping. */
    fun show(paise: Long): String {
        val neg = paise < 0
        val p = kotlin.math.abs(paise)
        val whole = p / 100
        val frac = p % 100
        val s = whole.toString()
        val grouped = if (s.length <= 3) s else {
            val last3 = s.takeLast(3)
            var rest = s.dropLast(3)
            val parts = ArrayList<String>()
            while (rest.length > 2) { parts.add(0, rest.takeLast(2)); rest = rest.dropLast(2) }
            if (rest.isNotEmpty()) parts.add(0, rest)
            parts.joinToString(",") + "," + last3
        }
        return (if (neg) "-" else "") + "₹" + grouped + (if (frac > 0) "." + frac.toString().padStart(2, '0') else "")
    }
}

/** A money fact read from one message. */
data class MoneyEvent(
    val kind: Kind, val who: String, val account: String?, val amount: Long, val due: Long?, val minDue: Long?
) {
    enum class Kind(val key: String) {
        DEBIT("debit"), CREDIT("credit"), CARD_DUE("card_due"), CARD_PAID("card_paid"), BILL_DUE("bill_due");
        companion object { fun of(k: String?) = values().firstOrNull { it.key == k } }
    }
}

/** A plan read from one message: a ticket, booking or parcel. */
data class PlanEvent(val kind: Kind, val title: String, val ref: String?, val status: String, val at: Long?) {
    enum class Kind(val key: String, val label: String) {
        TRAVEL("travel", "Ticket"), BOOKING("booking", "Booking"), PARCEL("parcel", "Parcel");
        companion object { fun of(k: String?) = values().firstOrNull { it.key == k } }
    }
}

/**
 * Reads bank, card, bill, ticket, booking and parcel messages. Everything runs on the phone.
 * Heuristics only: anything it can't read with confidence is left out rather than guessed.
 */
object Extract {
    private fun has(t: String, vararg w: String) = w.any { t.contains(it) }

    private val CARD_LAST4 = Regex("(?i)(?:card|cc)[^0-9]{0,30}?(?:x+|\\*+|ending(?: with| in)?\\s*|no\\.?\\s*)?([0-9]{4})\\b")
    private val ACCT_LAST4 = Regex("(?i)(?:a/c|acct|account|ac)[^0-9]{0,15}?(?:x+|\\*+|ending\\s*|no\\.?\\s*)?([0-9]{3,6})\\b")
    private val TOTAL_DUE = Regex("(?i)(total\\s*(?:amount|amt)?\\s*due|total\\s*(?:outstanding|amt|amount)|amount\\s*due|amt\\s*due|stmt\\s*(?:amt|amount)|statement\\s*(?:amount|balance)|outstanding)")
    private val MIN_DUE = Regex("(?i)(min(?:imum)?\\.?\\s*(?:amount|amt)?\\s*due|mad)")
    private val DUE_CUE = Regex("(?i)(due\\s*(?:date|dt|on|by)?|pay\\s*by|payable\\s*by|last\\s*date|before|by)")
    private val NOT_REAL = listOf("will be debited", "will be credited", "to be debited", "request", "requested", "collect request",
        "failed", "declined", "unsuccessful", "could not", "is due", "otp", "one time password", "pre-approved", "pre approved",
        "eligible", "offer", "get upto", "get up to", "win ", "apply now", "loan of")

    private val BARE_DEBIT = Regex("(?i)\\b(?:a/c|acct|account)\\b[^\\n]{0,30}?\\bdebited\\s+(?:by|for)\\s+([0-9][0-9,]*(?:\\.[0-9]{1,2})?)\\b")
    private val SENT_UPI = Regex("(^|\\n)\\s*sent\\s*(rs\\.?|inr|₹)\\s?[0-9]")

    fun money(address: String, body: String, date: Long): MoneyEvent? {
        val t = body.lowercase(Locale.ROOT)
        // 0.8: HDFC and Kotak UPI debits start "Sent Rs.250.00 From … To …" with no "debited".
        val sentDebit = SENT_UPI.containsMatchIn(t)
        if (CodeDetector.detect(body) != null && !has(t, "debited", "credited", "spent") && !sentDebit) return null
        if (Sender.dltParts(address)?.third == 'P') return null
        val who = Sender.displayName(address)
        // 0.8: SBI's UPI debits give the amount with no Rs or INR ("debited by 450.0").
        val amounts = Rupees.all(body).ifEmpty {
            BARE_DEBIT.find(body)?.let { m -> Rupees.parse(m.groupValues[1])?.let { listOf(m.groups[1]!!.range to it) } } ?: emptyList()
        }
        if (amounts.isEmpty()) return null
        val card = has(t, "credit card", "card ending", "card no", "card xx", "cc ", " card ") && !has(t, "debit card")

        // Credit card statement / due reminder
        if (card && has(t, "due") && has(t, "total", "amount due", "amt due", "statement", "stmt", "outstanding", "minimum", "min amt", "min. amt", "payment due")) {
            val total = Rupees.after(body, TOTAL_DUE) ?: amounts.first().second
            val min = Rupees.after(body, MIN_DUE)
            val due = Dates.after(body, DUE_CUE, date)
            if (total > 0) return MoneyEvent(MoneyEvent.Kind.CARD_DUE, who, last4(CARD_LAST4, body), total, due, min)
        }
        // Card payment received
        if (card && has(t, "payment", "paid") && has(t, "received", "credited", "thank", "successful", "processed") && !has(t, "due on", "is due", "reminder")) {
            return MoneyEvent(MoneyEvent.Kind.CARD_PAID, who, last4(CARD_LAST4, body), amounts.first().second, null, null)
        }
        // Bills and EMIs
        val billWords = has(t, "bill", "emi", "electricity", "broadband", "postpaid", "premium", "gas ", "water", "dth", "fibre", "fiber", "insurance", "rent", "loan")
        if (billWords && has(t, "due", "pay by", "payable by", "last date", "before") && !has(t, "has been paid", "payment received", "successfully paid", "thank you for your payment", "received your payment")) {
            val due = Dates.after(body, DUE_CUE, date)
            val amt = Rupees.after(body, Regex("(?i)(bill|amount|amt|emi|premium|payable|due)")) ?: amounts.first().second
            if (due != null && amt > 0) return MoneyEvent(MoneyEvent.Kind.BILL_DUE, who, billName(t), amt, due, null)
        }
        // Debits and credits
        if (NOT_REAL.any { t.contains(it) }) return null
        val debit = sentDebit || has(t, "debited", "spent", "withdrawn", "paid to", "sent to", "purchase of", "txn of", "transaction of", "used at", "deducted")
        val credit = has(t, "credited", "deposited", "received from", "refund", "reversed", "cashback of")
        val kind = when {
            debit && credit -> {
                val d = listOf("debited", "spent", "withdrawn", "paid to", "sent to", "deducted").mapNotNull { w -> t.indexOf(w).takeIf { it >= 0 } }.minOrNull() ?: Int.MAX_VALUE
                val c = listOf("credited", "deposited", "received from", "refund", "reversed").mapNotNull { w -> t.indexOf(w).takeIf { it >= 0 } }.minOrNull() ?: Int.MAX_VALUE
                if (d <= c) MoneyEvent.Kind.DEBIT else MoneyEvent.Kind.CREDIT
            }
            debit -> MoneyEvent.Kind.DEBIT
            credit -> MoneyEvent.Kind.CREDIT
            else -> return null
        }
        // Skip the balance figure: take the first amount that isn't right after "bal".
        val amt = amounts.firstOrNull { (r, _) -> !Regex("(?i)(bal|balance|limit)[^0-9]{0,12}$").containsMatchIn(body.substring(0, r.first).takeLast(16)) }?.second ?: return null
        if (amt <= 0) return null
        val acct = if (card) last4(CARD_LAST4, body) else last4(ACCT_LAST4, body)
        return MoneyEvent(kind, who, acct, amt, null, null)
    }

    private fun last4(re: Regex, body: String): String? = re.find(body)?.groupValues?.get(1)?.takeLast(4)

    private fun billName(t: String): String = when {
        has(t, "electricity", "mseb", "msedcl", "bescom", "tata power", "adani elec", "best ", "power") -> "Electricity"
        has(t, "broadband", "fibre", "fiber", "internet", "jiofiber", "airtel xstream") -> "Broadband"
        has(t, "postpaid", "mobile bill") -> "Mobile postpaid"
        has(t, "jio", "airtel", "vodafone", "bsnl", "vi bill") -> "Phone or broadband"
        has(t, "emi") -> "EMI"
        has(t, "premium", "insurance", "policy") -> "Insurance premium"
        has(t, "gas") -> "Gas"
        has(t, "water") -> "Water"
        has(t, "dth") -> "DTH"
        has(t, "rent") -> "Rent"
        has(t, "loan") -> "Loan"
        else -> "Bill"
    }

    private val PNR = Regex("(?i)\\bpnr(?:\\s*(?:no|number))?\\s*[:\\-]?\\s*([A-Z0-9]{5,10})\\b")
    private val AWB = Regex("(?i)\\b(?:awb|tracking(?:\\s*(?:id|no|number))?|order(?:\\s*(?:id|no|number))?|shipment(?:\\s*(?:id|no))?)\\s*[:#\\-]?\\s*([A-Z0-9][A-Z0-9\\-]{5,24})\\b")
    private val BOOKING_ID = Regex("(?i)\\b(?:booking(?:\\s*(?:id|ref|no|number))?|confirmation(?:\\s*(?:no|number|code))?|ref(?:erence)?(?:\\s*no)?)\\s*[:#\\-]?\\s*((?=[A-Z]*[0-9])[A-Z0-9]{5,16})\\b")
    private val TRAIN = Regex("(?i)\\b(?:train|trn)\\s*(?:no\\.?)?\\s*[:\\-]?\\s*(\\d{5})\\b")
    private val FLIGHT = Regex("\\b(6E|AI|UK|SG|QP|IX|I5|G8|EK|QR|SQ|LH|BA)[ \\-]?(\\d{2,4})\\b")
    private val ROUTE = Regex("\\b([A-Z]{3,4})\\s*(?:-|to|->|→)\\s*([A-Z]{3,4})\\b")

    fun plan(address: String, body: String, date: Long): PlanEvent? {
        val t = body.lowercase(Locale.ROOT)
        if (Sender.dltParts(address)?.third == 'P') return null
        if (CodeDetector.detect(body) != null && !has(t, "pnr", "boarding", "out for delivery", "delivery code", "handover")) return null
        if (has(t, "offer", "% off", "cashback upto", "sale ", "coupon") && !has(t, "pnr", "booked", "shipped", "delivered")) return null
        val who = Sender.displayName(address)

        // Travel tickets
        val pnr = PNR.find(body)?.groupValues?.get(1)
        val flight = FLIGHT.find(body)
        val train = TRAIN.find(body)?.groupValues?.get(1)
        if (pnr != null || flight != null && has(t, "flight", "boarding", "booking", "pnr", "web check", "departure") || train != null && has(t, "pnr", "berth", "coach", "chart")) {
            val travel = Dates.after(body, Regex("(?i)(doj|date of journey|journey|travel(?:ling)?|departure|dep|on|dt|date)"), date)
                ?: Dates.all(body, date).firstOrNull()?.second
            val route = ROUTE.find(body)?.let { "${it.groupValues[1]} to ${it.groupValues[2]}" }
            val what = when {
                flight != null -> "Flight ${flight.groupValues[1]} ${flight.groupValues[2]}"
                train != null -> "Train $train"
                has(t, "bus") -> "Bus"
                else -> "Trip"
            }
            val status = when {
                has(t, "cancel") -> "Cancelled"
                has(t, "chart prepared", "coach", "berth") && has(t, "cnf", "confirmed", "coach") -> "Confirmed"
                has(t, "wl", "waitlist", "rac") -> "Waitlisted"
                has(t, "boarding") -> "Boarding info"
                has(t, "delay", "reschedul") -> "Changed"
                else -> "Booked"
            }
            return PlanEvent(PlanEvent.Kind.TRAVEL, listOfNotNull(what, route).joinToString(" · "), pnr ?: flight?.value ?: train, status, travel)
        }
        // Parcels
        if (has(t, "shipped", "dispatched", "out for delivery", "delivered", "in transit", "courier", "parcel", "package", "consignment", "arriving", "will be delivered")
            && !has(t, "credited", "debited")) {
            val ref = AWB.find(body)?.groupValues?.get(1)
            val status = when {
                has(t, "out for delivery") -> "Out for delivery"
                Regex("\\bdelivered\\b").containsMatchIn(t) && !has(t, "will be delivered", "to be delivered", "be delivered") -> "Delivered"
                has(t, "cancel") -> "Cancelled"
                has(t, "return") -> "Return"
                has(t, "shipped", "dispatched", "in transit") -> "Shipped"
                else -> "On the way"
            }
            val expected = Dates.after(body, Regex("(?i)(by|on|expected|arriving|delivery|before)"), date)
            return PlanEvent(PlanEvent.Kind.PARCEL, who, ref, status, expected)
        }
        // Bookings: hotels, movies, appointments, cabs, events
        if (has(t, "booking confirmed", "booking is confirmed", "booked", "reservation", "appointment", "check-in", "check in", "your tickets", "show time", "showtime", "table for")
            && !has(t, "debited", "credited", "recharge")) {
            val at = Dates.after(body, Regex("(?i)(on|for|date|check-in|check in|show|at)"), date) ?: Dates.all(body, date).firstOrNull()?.second
            val ref = BOOKING_ID.find(body)?.groupValues?.get(1)
            val what = when {
                has(t, "hotel", "check-in", "check in", "stay") -> "Hotel stay"
                has(t, "movie", "show", "screen", "tickets") -> "Show tickets"
                has(t, "appointment", "doctor", "clinic", "hospital") -> "Appointment"
                has(t, "table") -> "Table booking"
                has(t, "cab", "ride") -> "Ride"
                else -> "Booking"
            }
            val status = if (has(t, "cancel")) "Cancelled" else "Confirmed"
            return PlanEvent(PlanEvent.Kind.BOOKING, "$what · $who", ref, status, at)
        }
        return null
    }
}

/** Spam suggestions. Never for banks, OTP senders or saved contacts: those are the user's call alone. */
object SpamCheck {
    private val SHORT_LINK = Regex("(?i)\\b(bit\\.ly|tinyurl|goo\\.gl|t\\.ly|cutt\\.ly|rb\\.gy|is\\.gd|shorturl|wa\\.me|tiny\\.cc|ow\\.ly|s\\.id)/")
    private val ANY_LINK = Regex("(?i)(https?://|www\\.)\\S+|\\b[a-z0-9-]+\\.(apk|xyz|top|click|link|icu|buzz|live|online|site|club|vip)\\b")
    private val BAIT = listOf("kyc", "account will be blocked", "account is blocked", "suspended", "update your pan", "electricity will be disconnected",
        "power will be disconnected", "you have won", "you won", "lottery", "prize", "jackpot", "claim", "reward points expire", "work from home", "part time job",
        "earn rs", "earn ₹", "loan approved", "instant loan", "click here", "click the link", "betting", "casino", "crypto", "investment plan", "apk")

    /** Why a message looks like spam, or null. */
    fun reason(address: String, body: String, isContact: Boolean, isBank: Boolean, hasOtp: Boolean): String? {
        if (isContact || isBank || hasOtp) return null
        if (CodeDetector.detect(body) != null) return null
        val t = body.lowercase(Locale.ROOT)
        val shortLink = SHORT_LINK.containsMatchIn(body)
        val link = shortLink || ANY_LINK.containsMatchIn(body)
        val bait = BAIT.count { t.contains(it) }
        val dlt = Sender.dltParts(address)
        val unknownNumber = !Sender.isBusiness(address) && !isContact
        return when {
            unknownNumber && link -> "Unknown number with a link"
            unknownNumber && bait >= 1 -> "Unknown number asking you to act"
            shortLink && bait >= 1 -> "Short link with a warning or prize"
            dlt?.third == 'P' && (link || bait >= 1) -> "Promotional sender"
            bait >= 2 && link -> "Suspicious link"
            else -> null
        }
    }
}
