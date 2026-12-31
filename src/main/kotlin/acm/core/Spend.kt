package `in`.acmpro.smsmaster.core

import java.util.Locale

/**
 * 0.8: who a debit went to, and what kind of spend it was, for the Spending chart in Money.
 * Everything runs on the phone with fixed word lists. No AI and no internet. Anything it can't
 * place goes to Others, and the user can re-tag a payee once for all its spends.
 */
object Spend {
    enum class Category(val key: String, val label: String) {
        FOOD("food", "Food"),
        SHOPPING("shopping", "Shopping"),
        BILLS("bills", "Bills and recharge"),
        TRAVEL("travel", "Travel"),
        FUEL("fuel", "Fuel"),
        PEOPLE("people", "Transfers to people"),
        OTHERS("others", "Others");
        companion object { fun of(k: String?): Category? = values().firstOrNull { it.key == k } }
    }

    /** Why a debit is left out of the chart, so the same money isn't counted twice. */
    enum class Skip(val key: String) {
        CARD_BILL("card_bill"), SELF("self");
        companion object { fun of(k: String?): Skip? = values().firstOrNull { it.key == k } }
    }

    data class Info(val payee: String?, val category: Category, val skip: Skip?)

    private val VPA = Regex("(?i)\\b([a-z0-9][a-z0-9._\\-]{1,60}@[a-z][a-z0-9]{1,30})\\b")

    // Payee cues, most specific first. Group 1 is the payee, cut short by clean().
    private val CUES = listOf(
        Regex("(?i)\\bUPI/P2[AM]/[0-9A-Z]{4,}/([^/\\n]{2,60})"),             // Axis: UPI/P2M/123456/SWIGGY
        Regex("(?i)\\b(?:UPI|IMPS|NEFT|RTGS)[-/]([A-Z][^-/\\n]{1,50})[-/]"),   // Info: UPI-SWIGGY-swiggy@icici-…
        Regex("(?i)\\bInfo\\s*[:\\-]\\s*([^\\n]{2,60})"),                      // Info: ACH*BAJAJ FIN / Info: POS/SWIGGY
        Regex("(?i);\\s*([^;\\n]{2,60}?)\\s+credited\\b"),                     // ICICI: …; SWIGGY credited.
        Regex("(?i)\\btrf\\s+to\\s+([^\\n]{2,60})"),                           // SBI: trf to SWIGGY Refno …
        Regex("(?i)\\b(?:paid|sent|transferred|debited)\\b[\\s\\S]{0,80}?\\bto\\s+(?:VPA\\s+)?([^\\n]{2,60})"),
        Regex("(?i)\\b(?:spent|used|purchase|txn|transaction)\\b[\\s\\S]{0,90}?\\bat\\s+([^\\n]{2,60})"),
        Regex("(?i)\\b(?:debited|spent)\\b[^\\n]{0,60}?\\btowards\\s+([^\\n]{2,60})"),
        Regex("(?i)\\bspent\\b[^\\n]{0,90}?\\bon\\s+\\d{1,2}[-/ ][A-Za-z0-9]{2,3}[-/ ]\\d{2,4}\\s+(?:on|at)\\s+([^\\n]{2,60})"), // ICICI card
        Regex("(?i)\\bfavou?ring\\s+([^\\n]{2,60})"),
        Regex("(?i)\\b(?:debited|deducted)\\b[^\\n]{0,60}?\\bfor\\s+(?!rs\\b|rs\\.|inr\\b|₹)([^\\n]{2,60})"),   // ICICI: … on 03-Dec-26 for BESCOM.
    )

    // Words that end a payee name ("SWIGGY on 17-12-26", "SWIGGY Ref 123", "SWIGGY. Avl bal").
    private val STOP = Regex("(?i)(\\s+(on|ref|refno|ref\\.?no|rrn|upi|imps|avl|avbl|avlbal|bal|balance|not you|if not|info|via|using|dated|txn|from|for|is|was|has|by|thru|through|w\\.e\\.f|call|sms|clr|available|limit|credited|debited|at)\\b|[;:(\\n]|\\.\\s|\\.$|\\s-\\s|\\s{2,}|\\s+\\d{1,2}[-/][0-9A-Za-z]{2,3}[-/]\\d{2,4})")
    // Payment gateways put their name in front of the merchant: "RAZ*SWIGGY", "PYU*Zomato".
    private val GATEWAY = Regex("(?i)^(?:raz(?:orpay)?|pyu|payu|paytm|bd|billdesk|cca(?:venue)?|cf|cashfree|phonepe|ppe|ach|nach|ecs|pos|ecom|vps|upi|bil|ib|mb|net|imps|neft)\\s*[*/:\\-]\\s*")
    private val TRAILING = Regex("(?i)(\\s+(pvt|private|ltd|limited|llp|india|in|inc|co|corp|corporation|technologies|tech|retail|services|online|payments?|mumbai|bangalore|bengaluru|delhi|new delhi|pune|chennai|hyderabad|kolkata|gurgaon|gurugram|noida|thane|navi mumbai))+\\.?$")

    /** The payee as the message names it, cleaned up for showing, or null when the message names none. */
    fun payee(body: String): String? {
        // A UPI ID is the clearest payee there is.
        VPA.find(body)?.let { m ->
            val v = m.groupValues[1].lowercase(Locale.ROOT).trimEnd('.', '-', '_')
            if (!Regex("(?i)\\bfrom\\s+(?:vpa\\s+)?$").containsMatchIn(body.substring(0, m.range.first).takeLast(12))) return v
        }
        val t = body.lowercase(Locale.ROOT)
        if (Regex("\\b(atm|cash withdrawal|withdrawn)\\b").containsMatchIn(t)) return "ATM cash"
        for (re in CUES) {
            val m = re.find(body) ?: continue
            val name = clean(m.groupValues[1]) ?: continue
            return name
        }
        return null
    }

    private fun clean(raw: String): String? {
        var s = raw.trim()
        STOP.find(s)?.let { s = s.substring(0, it.range.first) }
        s = s.replace(GATEWAY, "")
        // "ACH*BAJAJ FIN" style left by a second gateway word.
        s = s.replace(GATEWAY, "")
        s = s.trim(' ', '.', ',', '-', '*', '/', '\'', '"')
        s = s.replace(TRAILING, "").trim(' ', '.', ',', '-', '*')
        s = s.replace(Regex("\\s+"), " ")
        if (s.length < 2) return null
        val low = s.lowercase(Locale.ROOT)
        // Things that are not a payee: an account number, a bank's own wording, "your a/c".
        if (Regex("^(a/?c|acct|account|your|you|the|beneficiary|merchant|xx|x+\\d+|\\*+\\d+|\\d+)\\b").containsMatchIn(low) && !low.startsWith("your a/c") ) return null
        if (s.count { it.isDigit() } > s.count { it.isLetter() }) return null
        return s.take(40)
    }

    /** A stable key for one payee, so a re-tag covers every spend to it. */
    fun key(payee: String): String {
        val p = payee.trim().lowercase(Locale.ROOT)
        if (p.contains('@')) return p
        return p.filter { it.isLetterOrDigit() }.ifEmpty { p }
    }

    private fun has(t: String, words: List<String>) = words.any { w -> Regex("(?<![a-z0-9])" + Regex.escape(w) + "(?![a-z0-9])").containsMatchIn(t) }

    // Lowercase words; matched as whole words in the payee (and, for some, the message).
    private val FOOD = listOf("swiggy", "zomato", "dominos", "domino", "pizza", "pizzahut", "mcdonalds", "mcdonald", "kfc", "burger", "burgerking", "starbucks",
        "cafe", "coffee", "chaayos", "restaurant", "restro", "dhaba", "biryani", "bakery", "bakers", "sweets", "haldiram", "haldirams", "bikanervala", "faasos",
        "eatsure", "eatclub", "behrouz", "box8", "freshmenu", "dunzo", "zepto", "blinkit", "grofers", "bigbasket", "bbnow", "instamart", "dmart", "avenue supermarts",
        "jiomart", "more retail", "spencers", "nature basket", "kirana", "grocery", "groceries", "supermarket", "dairy", "milk", "amul", "licious", "freshtohome", "country delight", "milkbasket")
    private val SHOPPING = listOf("amazon", "amzn", "flipkart", "myntra", "ajio", "meesho", "nykaa", "tatacliq", "tata cliq", "croma", "reliance digital", "vijay sales",
        "decathlon", "ikea", "lifestyle", "shoppers stop", "westside", "pantaloons", "max fashion", "trends", "zudio", "h&m", "uniqlo", "lenskart", "firstcry",
        "pepperfry", "urban ladder", "snapdeal", "shopsy", "bewakoof", "boat", "titan", "tanishq", "caratlane", "mall", "store", "stores", "mart", "shop", "fashion", "apparel", "footwear", "electronics")
    private val BILLS = listOf("airtel", "jio", "reliance jio", "vodafone", "vi", "vodafone idea", "bsnl", "mtnl", "tata play", "tatasky", "tata sky", "dish tv", "dishtv", "d2h", "sun direct",
        "act fibernet", "hathway", "excitel", "you broadband", "bescom", "msedcl", "mahadiscom", "mahavitaran", "tata power", "adani electricity", "best", "torrent power", "tneb", "tangedco",
        "kseb", "cesc", "bses", "mahanagar gas", "mgl", "igl", "indane", "hp gas", "bharat gas", "electricity", "broadband", "recharge", "postpaid", "prepaid", "dth", "water", "municipal",
        "property tax", "lic", "insurance", "premium", "emi", "loan", "bajaj fin", "bajaj finance", "netflix", "hotstar", "jiohotstar", "spotify", "youtube", "google play", "apple", "prime video", "sonyliv", "zee5",
        "bill", "bills", "billpay", "society", "maintenance", "rent", "school fee", "fees", "tuition")
    private val TRAVEL = listOf("irctc", "makemytrip", "mmt", "goibibo", "cleartrip", "yatra", "ixigo", "easemytrip", "redbus", "abhibus", "uber", "ola", "olacabs", "rapido", "blusmart",
        "indigo", "interglobe", "air india", "akasa", "spicejet", "vistara", "air india express", "metro", "mmrda", "dmrc", "bmrcl", "fastag", "netc", "toll", "parking", "airbnb", "oyo",
        "railway", "railways", "bus", "travels", "tours", "airlines", "airport", "taxi", "cab", "cabs")
    private val FUEL = listOf("petrol", "petroleum", "fuel", "fuels", "diesel", "hpcl", "bpcl", "iocl", "indian oil", "indianoil", "bharat petroleum", "hindustan petroleum", "shell",
        "nayara", "jio-bp", "jio bp", "jiobp", "filling station", "service station", "petro", "cng", "fuel station", "auto fuels")
    private val BUSINESS = listOf("ltd", "limited", "pvt", "private", "llp", "enterprises", "enterprise", "traders", "trading", "agency", "agencies", "industries", "store", "stores", "mart", "shop",
        "centre", "center", "services", "service", "solutions", "hospital", "clinic", "pharmacy", "pharma", "medical", "medicals", "chemist", "chemists", "hotel", "lodge", "salon", "studio",
        "academy", "school", "college", "foundation", "trust", "society", "associates", "co", "company", "bank", "finance", "fin", "payments", "pay", "technologies", "tech", "labs")
    private val CARD_BILL_PAYEE = listOf("cred", "credclub", "cred club", "cred.club", "ccpay", "cc pay", "cc payment", "card payment", "credit card", "card bill", "cardbill")
    private val CARD_BILL_TEXT = listOf("credit card payment", "card payment", "cc payment", "credit card bill", "card bill payment", "towards your credit card", "towards credit card",
        "to your credit card", "to credit card", "towards card", "towards cc", "cc bill", "credit card a/c", "credit card account")
    private val CARD_BILL_RE = Regex("\\b(towards|to)\\s+(your\\s+)?[a-z ]{0,30}\\b(credit card|cc)\\b|\\bcredit card\\b[^.]{0,30}\\b(payment|bill)\\b")
    private val SELF_TEXT = listOf("to self", "self transfer", "own account", "own a/c", "transfer to your", "to your a/c", "to your account", "to your own", "linked account",
        "sweep", "fixed deposit", "recurring deposit", "fd booked", "rd installment", "rd instalment", "to fd", "to rd")

    /** Payee, category and whether to leave the debit out, read from one debit message. */
    fun read(body: String, isCardSpend: Boolean = false): Info {
        val payee = payee(body)
        val t = body.lowercase(Locale.ROOT)
        val p = payee?.lowercase(Locale.ROOT) ?: ""
        val skip = when {
            // A card spend is the real spend; the bank debit that later pays the card bill is the same money.
            !isCardSpend && (has(p, CARD_BILL_PAYEE) || CARD_BILL_TEXT.any { t.contains(it) } || CARD_BILL_RE.containsMatchIn(t) || Regex("(?i)^[a-z]*card[a-z]*@|cardbill|ccbill|cred\\.?club").containsMatchIn(p)) -> Skip.CARD_BILL
            SELF_TEXT.any { t.contains(it) } -> Skip.SELF
            else -> null
        }
        return Info(payee, category(payee, body), skip)
    }

    /** The built-in category for a payee. [body] adds hints the payee alone doesn't carry. */
    fun category(payee: String?, body: String = ""): Category {
        val p0 = (payee ?: "").lowercase(Locale.ROOT)
        val t = body.lowercase(Locale.ROOT)
        if (p0 == "atm cash") return Category.OTHERS
        // For a UPI ID, the part before @ names the merchant ("swiggy.stores@axb" -> "swiggy stores").
        val vpa = p0.contains('@')
        val local = if (vpa) p0.substringBefore('@') else ""
        val p = if (vpa) local.replace(Regex("[._\\-]+"), " ").replace(Regex("\\d+"), " ").trim() else p0
        if (p.isNotEmpty()) {
            if (has(p, FUEL)) return Category.FUEL
            if (has(p, FOOD)) return Category.FOOD
            if (has(p, TRAVEL)) return Category.TRAVEL
            if (has(p, BILLS)) return Category.BILLS
            if (has(p, SHOPPING)) return Category.SHOPPING
        }
        // A few messages say what the money was for even when the payee is plain.
        if (has(t, listOf("recharge", "bill payment", "electricity bill", "postpaid", "dth", "emi", "insurance premium"))) return Category.BILLS
        if (has(t, listOf("fastag", "irctc", "toll"))) return Category.TRAVEL
        if (has(t, listOf("fuel", "petrol"))) return Category.FUEL
        if (person(payee, body)) return Category.PEOPLE
        return Category.OTHERS
    }

    /** True when the payee looks like a person rather than a business. */
    fun person(payee: String?, body: String): Boolean {
        val t = body.lowercase(Locale.ROOT)
        if (t.contains("upi/p2a/") || t.contains("p2a")) return true
        if (t.contains("upi/p2m/")) return false
        val p = payee?.trim()?.lowercase(Locale.ROOT) ?: return false
        if (p.isEmpty() || p == "atm cash") return false
        if (p.contains('@')) {
            val local = p.substringBefore('@')
            // A phone-number UPI ID, or a name with a few digits, is a person's.
            if (local.filter { it.isDigit() }.length >= 8) return true
            if (Regex("^[a-z]+([._][a-z]+)*\\d{0,4}$").matches(local) && !has(local.replace('.', ' ').replace('_', ' '), BUSINESS) && local.length <= 24) {
                return Regex("(?i)\\b(imps|neft|rtgs|p2a|sent|transferred|paid to)\\b").containsMatchIn(body) && !Regex("(?i)\\b(merchant|p2m|purchase|order)\\b").containsMatchIn(body)
            }
            return false
        }
        if (has(p, BUSINESS)) return false
        val words = p.split(' ').filter { it.isNotEmpty() }
        if (words.size !in 1..4 || words.any { w -> w.any { !it.isLetter() && it != '.' } }) return false
        // A name sent by IMPS, NEFT or UPI with no merchant wording reads as a person.
        val transfer = Regex("(?i)\\b(imps|neft|rtgs|upi|sent|transferred|trf|paid to)\\b").containsMatchIn(body)
        return transfer && words.size >= 2 && !Regex("(?i)\\b(merchant|purchase|spent|pos|order)\\b").containsMatchIn(body)
    }
}

/** 0.8: the Spending chart and Top payees list, worked out from stored debits. Pure, so it's unit tested. */
object SpendView {
    /** One debit as the chart sees it. [category] is already the user's re-tag when there is one. */
    data class Item(val id: Long, val payee: String?, val category: Spend.Category, val skip: Spend.Skip?, val amount: Long, val date: Long, val bank: String? = null)

    data class Slice(val category: Spend.Category, val amount: Long, val items: List<Item>) {
        fun share(total: Long): Double = if (total <= 0) 0.0 else amount.toDouble() / total
    }

    data class Month(val total: Long, val slices: List<Slice>, val leftOut: List<Item>, val count: Int)

    data class Payee(val name: String, val key: String, val category: Spend.Category, val thisMonth: Long, val lastMonth: Long, val count: Int)

    /** Category for a stored debit: the user's re-tag for its payee, or the built-in one. */
    fun category(payee: String?, stored: String?, tags: Map<String, String>): Spend.Category =
        payee?.let { tags[Spend.key(it)] }?.let { Spend.Category.of(it) } ?: Spend.Category.of(stored) ?: Spend.Category.OTHERS

    /** Spends in [start, end), biggest category first. Card bill payments and self transfers are kept apart. */
    fun month(items: List<Item>, start: Long, end: Long): Month {
        val inMonth = items.filter { it.date in start until end }
        val counted = inMonth.filter { it.skip == null }
        val slices = counted.groupBy { it.category }
            .map { (c, l) -> Slice(c, l.sumOf { it.amount }, l.sortedWith(Comparator { x, y -> java.lang.Long.compare(y.date, x.date) })) }
            .filter { it.amount > 0 }
            .sortedWith(Comparator { x, y -> if (x.amount != y.amount) java.lang.Long.compare(y.amount, x.amount) else x.category.ordinal - y.category.ordinal })
        return Month(slices.sumOf { it.amount }, slices, inMonth.filter { it.skip != null }, counted.size)
    }

    /** Top [n] payees by spend in [start, end), with what went to each in the month before ([prevStart], start). */
    fun payees(items: List<Item>, prevStart: Long, start: Long, end: Long, n: Int = 5): List<Payee> {
        val counted = items.filter { it.skip == null && it.payee != null && it.payee != "ATM cash" }
        val now = counted.filter { it.date in start until end }.groupBy { Spend.key(it.payee!!) }
        val before = counted.filter { it.date in prevStart until start }.groupBy { Spend.key(it.payee!!) }
        return now.map { (k, l) ->
            val newest = l.maxByOrNull { it.date }!!
            Payee(newest.payee!!, k, newest.category, l.sumOf { it.amount }, before[k]?.sumOf { it.amount } ?: 0L, l.size)
        }.sortedWith(Comparator { x, y -> if (x.thisMonth != y.thisMonth) java.lang.Long.compare(y.thisMonth, x.thisMonth) else x.name.compareTo(y.name, true) })
            .take(n)
    }

    /** Whole percent for a legend, so the shown percents add up to 100. */
    fun percents(slices: List<Slice>): List<Int> {
        val total = slices.sumOf { it.amount }
        if (total <= 0) return slices.map { 0 }
        val raw = slices.map { it.amount * 100.0 / total }
        val floor = raw.map { it.toInt() }.toMutableList()
        var left = 100 - floor.sum()
        for (i in raw.indices.sortedWith(Comparator { x, y -> java.lang.Double.compare(raw[y] - floor[y], raw[x] - floor[x]) })) { if (left <= 0) break; floor[i]++; left-- }
        return floor
    }
}
