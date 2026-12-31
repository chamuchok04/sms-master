package `in`.acmpro.smsmaster.core

/**
 * Finds the parts of a message worth picking out when it is shown in the app:
 * amounts, OTPs, dates, card and account numbers, reference numbers and a few status words.
 * Pure text matching, so it can be unit tested without Android.
 */
object KeyTerms {
    enum class Kind { AMOUNT, CODE, DATE, ACCOUNT, REF, GOOD, BAD }

    data class Hit(val range: IntRange, val kind: Kind)

    // Card and account numbers: XX1234, xxxx1234, a/c **1234, card ending 1234, A/c no. 1234
    private val ACCOUNT = Regex("(?i)(?:\\b[xX*]{2,}[0-9]{3,6}\\b|(?<=ending(?: in| with)? )[0-9]{4}\\b|(?<=a/c(?: no\\.?)? )[0-9]{4,6}\\b)")
    // PNR, order, AWB, booking and reference numbers
    private val REF = Regex("(?i)\\b(?:pnr|order(?:\\s*id)?|awb|tracking(?:\\s*(?:id|no))?|booking(?:\\s*(?:id|ref|no))?|ref(?:erence)?(?:\\s*no)?|txn(?:\\s*id)?|upi\\s*ref(?:\\s*no)?)\\s*(?:no\\.?|number)?\\s*[:#\\-]?\\s*((?=[A-Z\\-]*[0-9])[A-Z0-9][A-Z0-9\\-]{4,19})\\b")
    private val PNR_BARE = Regex("(?<![0-9])[0-9]{10}(?![0-9])")
    private val GOOD = Regex("(?i)\\b(credited|received|refund(?:ed)?|delivered|confirmed|booked|successful(?:ly)?|paid|cashback)\\b")
    private val BAD = Regex("(?i)\\b(debited|spent|withdrawn|overdue|late fee|cancelled|canceled|failed|declined|expir(?:es|ed|y)|waitlist(?:ed)?|blocked)\\b")

    /** Every hit in [text], in order, with no two overlapping. Earlier kinds in the list below win a tie. */
    fun find(text: String, ref: Long = System.currentTimeMillis()): List<Hit> {
        val hits = ArrayList<Hit>()
        fun add(r: IntRange, k: Kind) {
            if (r.isEmpty() || r.first < 0 || r.last >= text.length) return
            if (hits.any { it.range.first <= r.last && r.first <= it.range.last }) return
            hits.add(Hit(r, k))
        }
        CodeDetector.detect(text)?.let { c ->
            val i = text.indexOf(c.code).takeIf { it >= 0 }
                ?: CodeDetector.pretty(c.code).let { pc -> text.indexOf(pc).takeIf { it >= 0 } }
            if (i != null) add(i until i + (if (text.startsWith(c.code, i)) c.code.length else CodeDetector.pretty(c.code).length), Kind.CODE)
        }
        for ((r, _) in Rupees.all(text)) add(r, Kind.AMOUNT)
        for ((r, _) in Dates.all(text, ref)) add(trim(text, r), Kind.DATE)
        for (m in ACCOUNT.findAll(text)) add(m.range, Kind.ACCOUNT)
        for (m in REF.findAll(text)) m.groups[1]?.range?.let { add(it, Kind.REF) }
        if (Regex("(?i)\\bpnr\\b").containsMatchIn(text)) for (m in PNR_BARE.findAll(text)) add(m.range, Kind.REF)
        for (m in GOOD.findAll(text)) add(m.range, Kind.GOOD)
        for (m in BAD.findAll(text)) add(m.range, Kind.BAD)
        return hits.sortedWith(Comparator { x, y -> Integer.compare(x.range.first, y.range.first) })
    }

    /** Date matches can swallow a trailing space or comma; keep the highlight on the date itself. */
    private fun trim(text: String, r: IntRange): IntRange {
        var s = r.first; var e = r.last
        while (s <= e && !text[s].isLetterOrDigit()) s++
        while (e >= s && !text[e].isLetterOrDigit()) e--
        return s..e
    }
}

/**
 * Which Plans filter a plan falls under. Travel: train, flight and bus tickets, hotel stays and rides.
 * Courier: parcels and deliveries. Others: shows, tables, appointments and any other booking.
 */
object PlanFilter {
    fun of(kind: PlanEvent.Kind, title: String): String = when {
        kind == PlanEvent.Kind.TRAVEL -> "travel"
        kind == PlanEvent.Kind.PARCEL -> "courier"
        title.startsWith("Hotel stay") || title.startsWith("Ride") -> "travel"
        else -> "others"
    }
}
