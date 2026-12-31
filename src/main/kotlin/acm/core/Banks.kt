package `in`.acmpro.smsmaster.core

import java.util.Locale

/**
 * Which bank a business sender is, read from its SMS header (AX-HDFCBK -> HDFC Bank).
 * Used for the bank tags and the per-bank balances in Money. Headers that aren't on the list
 * but end in BK, BNK or BANK still count as a bank, shown under their header.
 */
object Banks {
    data class Bank(val key: String, val name: String, val short: String)

    // header text it contains -> bank. Checked in order, so longer or more specific entries come first.
    private val LIST: List<Pair<List<String>, Bank>> = listOf(
        listOf("HDFCBK", "HDFCBN", "HDFCBANK") to Bank("hdfc", "HDFC Bank", "HDFC"),
        listOf("ICICIB", "ICICIT", "ICICIBANK") to Bank("icici", "ICICI Bank", "ICICI"),
        listOf("SBICRD", "SBICARD", "SBICAR") to Bank("sbicard", "SBI Card", "SBI Card"),
        listOf("SBIINB", "SBIPSG", "CBSSBI", "ATMSBI", "SBIBNK", "SBYONO", "SBISMS", "SBIOTP", "SBIBK", "SBIUPI", "SBIN") to Bank("sbi", "State Bank of India", "SBI"),
        listOf("AXISBK", "AXISMR", "AXISBANK", "AXISB") to Bank("axis", "Axis Bank", "Axis"),
        listOf("KOTAKB", "KOTAKBANK", "KOTAK") to Bank("kotak", "Kotak Mahindra Bank", "Kotak"),
        listOf("BOBTXN", "BOBSMS", "BOBCRD", "BARODA", "BOBBNK") to Bank("bob", "Bank of Baroda", "BoB"),
        listOf("PNBSMS", "PUNBNK", "PNBBNK") to Bank("pnb", "Punjab National Bank", "PNB"),
        listOf("CANBNK", "CANARA") to Bank("canara", "Canara Bank", "Canara"),
        listOf("UNIONB", "UBINBK", "UBOI") to Bank("union", "Union Bank of India", "Union"),
        listOf("IDFCFB", "IDFCBK", "IDFCFIRST") to Bank("idfc", "IDFC FIRST Bank", "IDFC"),
        listOf("YESBNK", "YESBK", "YESBANK") to Bank("yes", "Yes Bank", "Yes"),
        listOf("INDUSB", "INDUSIND") to Bank("indusind", "IndusInd Bank", "IndusInd"),
        listOf("AUBANK", "AUSFB", "AUBNK") to Bank("au", "AU Small Finance Bank", "AU"),
        listOf("FEDBNK", "FEDERL", "FEDBK") to Bank("federal", "Federal Bank", "Federal"),
        listOf("IDBIBK", "IDBIBN", "IDBI") to Bank("idbi", "IDBI Bank", "IDBI"),
        listOf("BOIIND", "BOISMS", "BOIBNK") to Bank("boi", "Bank of India", "BOI"),
        listOf("IOBCHN", "IOBBNK", "IOBSMS") to Bank("iob", "Indian Overseas Bank", "IOB"),
        listOf("INDBNK", "INDBK") to Bank("indian", "Indian Bank", "Indian Bank"),
        listOf("CENTBK", "CBOIBK", "CBOI") to Bank("central", "Central Bank of India", "Central"),
        listOf("UCOBNK", "UCOBK") to Bank("uco", "UCO Bank", "UCO"),
        listOf("MAHABK", "BOMBNK", "MAHABANK") to Bank("bom", "Bank of Maharashtra", "BoM"),
        listOf("PSBANK", "PSBBNK") to Bank("psb", "Punjab & Sind Bank", "PSB"),
        listOf("RBLBNK", "RBLBK", "RBLBANK") to Bank("rbl", "RBL Bank", "RBL"),
        listOf("DBSBNK", "DBSBK", "DIGIBK") to Bank("dbs", "DBS Bank", "DBS"),
        listOf("HSBCIN", "HSBCBK", "HSBC") to Bank("hsbc", "HSBC", "HSBC"),
        listOf("SCBANK", "STANCB", "SCBNK") to Bank("sc", "Standard Chartered", "StanChart"),
        listOf("CITIBK", "CITIBA", "CITI") to Bank("citi", "Citibank", "Citi"),
        listOf("PAYTMB", "PYTMBK", "PAYTMBK") to Bank("paytm", "Paytm Payments Bank", "Paytm Bank"),
        listOf("AIRBNK", "AIRTBK", "AIRTELB") to Bank("airtel", "Airtel Payments Bank", "Airtel Bank"),
        listOf("IPBMSG", "IPPBNK", "IPPB") to Bank("ippb", "India Post Payments Bank", "IPPB"),
        listOf("JKBANK", "JKBNK") to Bank("jkb", "J&K Bank", "J&K"),
        listOf("KVBANK", "KVBBNK") to Bank("kvb", "Karur Vysya Bank", "KVB"),
        listOf("KBLBNK", "KTKBNK") to Bank("kbl", "Karnataka Bank", "KBL"),
        listOf("SIBSMS", "SIBBNK") to Bank("sib", "South Indian Bank", "SIB"),
        listOf("CSBBNK", "CSBBK") to Bank("csb", "CSB Bank", "CSB"),
        listOf("DCBBNK", "DCBBK") to Bank("dcb", "DCB Bank", "DCB"),
        listOf("BANDHN", "BANDHAN") to Bank("bandhan", "Bandhan Bank", "Bandhan"),
        listOf("EQUTAS", "EQUITAS") to Bank("equitas", "Equitas Bank", "Equitas"),
        listOf("UJJIVN", "UJJIVAN") to Bank("ujjivan", "Ujjivan Bank", "Ujjivan"),
        listOf("SARSWT", "SARASW", "SARBNK") to Bank("saraswat", "Saraswat Bank", "Saraswat"),
        listOf("COSMOS", "COSBNK") to Bank("cosmos", "Cosmos Bank", "Cosmos"),
        listOf("TJSBNK", "TJSB") to Bank("tjsb", "TJSB Bank", "TJSB"),
        listOf("NKGSB") to Bank("nkgsb", "NKGSB Bank", "NKGSB"),
        listOf("SVCBNK", "SVCBK") to Bank("svc", "SVC Bank", "SVC"),
    )
    private val GENERIC = Regex("^[A-Z0-9]{2,}(BK|BNK|BANK)$")

    /** The bank behind a sender address or sender key, or null when it isn't a bank. */
    fun of(addressOrKey: String): Bank? {
        val a = addressOrKey.trim()
        if (a.isEmpty() || !a.any { it.isLetter() }) return null
        val h = (Sender.dltParts(a)?.second ?: a).uppercase(Locale.ROOT).replace(" ", "")
        for ((keys, bank) in LIST) if (keys.any { h.contains(it) }) return bank
        if (GENERIC.matches(h)) return Bank("h:" + h.lowercase(Locale.ROOT), h, h)
        return null
    }

    /** A balance read from one bank message. [amount] in paise, negative for an overdrawn account. */
    data class Balance(val bank: Bank, val account: String?, val amount: Long)

    private val ACCT = Regex("(?i)(?:a/c|acct|account|ac)[^0-9]{0,15}?(?:x+|\\*+|ending\\s*|no\\.?\\s*)?([0-9]{3,6})\\b")
    // "Avl Bal Rs 12,345.67", "Available balance is INR 1,234", "Bal:Rs.500 Cr", "balance in A/c XX12 is Rs 9"
    private val BAL_WORD = Regex("(?i)(?:\\b|(?<=avl)|(?<=avbl))(bal|balance)\\b")
    private val AMT = Regex("(?i)(?:rs\\.?|inr|₹)\\s?(-)?\\s?([0-9][0-9,]*(?:\\.[0-9]{1,2})?)(\\s*(?:dr|cr)\\b)?")
    // Balance words that are not the account balance.
    private val NOT_THIS = Regex("(?i)(min(?:imum)?\\.?|avg|average|aqb|amb|outstanding|out\\.?|o/s|loan|due|limit|reward|points?|wallet|fastag|tag|gift|card|voucher|data|talktime|main|pending)\\s*\\.?\\s*$")
    private val SKIP_MSG = listOf("card limit", "available limit", "avl limit", "avl lmt", "fastag", "wallet balance", "loyalty",
        "reward points", "data balance", "talktime", "will be debited", "insufficient balance", "insufficient funds", "low balance alert to maintain")

    /** The account balance a bank message reports, or null. Reads only clear statements like "Avl Bal Rs 1,234". */
    fun balance(address: String, body: String): Balance? {
        val bank = of(address) ?: return null
        if (bank.key == "sbicard") return null
        if (Sender.dltParts(address)?.third == 'P') return null
        val t = body.lowercase(Locale.ROOT)
        if (SKIP_MSG.any { t.contains(it) }) return null
        // Credit card alerts report the card's limit, not an account balance.
        if (t.contains("credit card") && !Regex("a/c|acct|account").containsMatchIn(t)) return null
        if (CodeDetector.detect(body) != null && !t.contains("debited") && !t.contains("credited")) return null
        for (w in BAL_WORD.findAll(body)) {
            val before = body.substring(0, w.range.first).takeLast(18)
            if (NOT_THIS.containsMatchIn(before)) continue
            val after = body.substring(w.range.last + 1).take(60)
            val m = AMT.find(after) ?: continue
            // The amount has to be close and in the same sentence: "Bal Rs 500", "balance is INR 500", "bal in A/c XX12 is Rs 500".
            val gap = after.substring(0, m.range.first)
            if (gap.length > 34 || gap.contains(". ") || gap.contains(";") || gap.contains("\n")) continue
            if (Regex("(?i)(debited|credited|spent|paid|charge|fee|withdrawn)").containsMatchIn(gap)) continue
            val v = Rupees.parse(m.groupValues[2]) ?: continue
            val neg = m.groupValues[1] == "-" || m.groupValues[3].trim().equals("dr", true)
            val acct = ACCT.find(body)?.groupValues?.get(1)?.takeLast(4)
            return Balance(bank, acct, if (neg) -v else v)
        }
        return null
    }
}
