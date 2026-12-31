package `in`.acmpro.smsmaster.core

import java.util.Locale

/**
 * Checks web links in a message, on the phone, before they open. It never goes online: it reads the
 * address itself and the message around it, and looks for the usual signs of a scam link.
 * It can't prove a link is safe. A clean result only means none of these signs were found.
 */
object LinkCheck {
    enum class Level { OK, CAUTION, DANGER }

    /** One link and what the check found. [site] is the part of the address that names the real owner. */
    data class Result(val link: String, val host: String, val site: String, val level: Level, val reasons: List<String>, val trustedName: String? = null)

    /** Who sent the message, for the sender check. */
    data class From(val address: String, val isContact: Boolean)

    private class Brand(val name: String, val tokens: List<String>, val sites: List<String>)

    private val BRANDS = listOf(
        Brand("SBI", listOf("sbi", "onlinesbi", "yonosbi"), listOf("sbi.co.in", "onlinesbi.sbi", "onlinesbi.com", "sbicard.com", "sbilife.co.in", "sbimf.com", "yonosbi.com", "sbigeneral.in")),
        Brand("HDFC Bank", listOf("hdfc"), listOf("hdfcbank.com", "hdfc.com", "hdfclife.com", "hdfcergo.com", "hdfcfund.com", "hdfcsec.com")),
        Brand("ICICI Bank", listOf("icici"), listOf("icicibank.com", "icicilombard.com", "iciciprulife.com", "icicidirect.com", "icicisecurities.com")),
        Brand("Axis Bank", listOf("axisbank", "axis"), listOf("axisbank.com", "axisbank.co.in", "axismf.com", "axisdirect.in")),
        Brand("Kotak", listOf("kotak"), listOf("kotak.com", "kotaksecurities.com", "kotaklife.com", "kotakmf.com")),
        Brand("Punjab National Bank", listOf("pnb", "pnbindia"), listOf("pnbindia.in", "netpnb.com")),
        Brand("Bank of Baroda", listOf("bankofbaroda", "bob"), listOf("bankofbaroda.in", "bankofbaroda.com", "bobfinancial.com", "bobibanking.com")),
        Brand("Canara Bank", listOf("canarabank", "canara"), listOf("canarabank.com", "canarabank.in")),
        Brand("Union Bank", listOf("unionbank"), listOf("unionbankofindia.co.in", "unionbankonline.co.in")),
        Brand("Paytm", listOf("paytm"), listOf("paytm.com", "paytm.in", "paytm.me", "paytmbank.com", "paytmmoney.com")),
        Brand("PhonePe", listOf("phonepe"), listOf("phonepe.com", "phon.pe")),
        Brand("Google Pay", listOf("gpay", "googlepay"), listOf("google.com", "g.co")),
        Brand("Amazon", listOf("amazon", "amzn"), listOf("amazon.in", "amazon.com", "amzn.in", "amzn.to", "amzn.eu", "amazonpay.in", "media-amazon.com")),
        Brand("Flipkart", listOf("flipkart", "fkrt"), listOf("flipkart.com", "fkrt.it", "fkrt.cc", "fkrt.co")),
        Brand("Airtel", listOf("airtel"), listOf("airtel.in", "airtel.com", "airtelbank.com")),
        Brand("Jio", listOf("jio"), listOf("jio.com", "jiomart.com", "jiocinema.com", "jiohotstar.com")),
        Brand("IRCTC", listOf("irctc"), listOf("irctc.co.in", "irctc.com")),
        Brand("Income Tax", listOf("incometax", "itr", "efiling"), listOf("incometax.gov.in", "incometaxindia.gov.in")),
        Brand("EPFO", listOf("epfo", "epfindia"), listOf("epfindia.gov.in")),
        Brand("UIDAI (Aadhaar)", listOf("uidai", "aadhaar", "aadhar"), listOf("uidai.gov.in")),
        Brand("RBI", listOf("rbi"), listOf("rbi.org.in")),
        Brand("NPCI / BHIM UPI", listOf("npci", "bhim", "upi"), listOf("npci.org.in", "bhimupi.org.in")),
        Brand("LIC", listOf("lic", "licindia"), listOf("licindia.in")),
        Brand("India Post", listOf("indiapost"), listOf("indiapost.gov.in")),
        Brand("Blue Dart", listOf("bluedart"), listOf("bluedart.com")),
        Brand("Delhivery", listOf("delhivery"), listOf("delhivery.com")),
        Brand("DTDC", listOf("dtdc"), listOf("dtdc.in", "dtdc.com")),
        Brand("MSEDCL (Mahavitaran)", listOf("mahadiscom", "msedcl", "mseb", "mahavitaran"), listOf("mahadiscom.in")),
        Brand("Adani Electricity", listOf("adanielectricity"), listOf("adanielectricity.com")),
        Brand("Tata Power", listOf("tatapower"), listOf("tatapower.com", "tatapower-ddl.com")),
        Brand("Netflix", listOf("netflix"), listOf("netflix.com")),
        Brand("WhatsApp", listOf("whatsapp"), listOf("whatsapp.com", "wa.me")),
        Brand("Swiggy", listOf("swiggy"), listOf("swiggy.com", "swiggy.in", "swig.gy")),
        Brand("Zomato", listOf("zomato"), listOf("zomato.com", "zoma.to")),
        Brand("Myntra", listOf("myntra"), listOf("myntra.com", "myntr.it")),
    )

    /** Sites that only banks, government offices or the named company can hold, plus big brands' own short links. */
    private val TRUSTED_SUFFIX = listOf("bank.in", "gov.in", "nic.in")
    private val ALSO_TRUSTED = mapOf("youtu.be" to "YouTube", "youtube.com" to "YouTube", "google.com" to "Google", "goo.gl" to "Google", "g.co" to "Google")

    private val SHORTENERS = setOf("bit.ly", "tinyurl.com", "goo.su", "ow.ly", "is.gd", "cutt.ly", "rb.gy", "shorturl.at", "tiny.cc", "rebrand.ly",
        "t.ly", "bit.do", "v.gd", "buff.ly", "s.id", "tny.im", "shrtco.de", "surl.li", "u.to", "clck.ru", "t.co", "short.gy", "tiny.one",
        "rotf.lol", "qr.ae", "lnkd.in", "shorte.st", "adf.ly", "bl.ink", "urlz.fr", "2u.pw", "zpr.io", "kutt.it", "1url.com", "dub.sh")

    private val ODD_TLDS = setOf("xyz", "top", "club", "online", "site", "icu", "buzz", "live", "click", "link", "work", "tk", "ml", "ga", "cf", "gq",
        "rest", "cam", "monster", "cyou", "sbs", "lol", "vip", "win", "loan", "bid", "stream", "download", "zip", "mov", "country", "fit", "pw",
        "support", "su", "quest", "bond", "cfd", "beauty", "hair", "skin", "makeup", "autos", "boats", "homes", "yachts", "mom", "bar", "uno", "best")

    // Second-level endings: "example.co.in" belongs to "example".
    private val TWO_PART = setOf("co.in", "org.in", "net.in", "firm.in", "gen.in", "ind.in", "ac.in", "edu.in", "res.in", "gov.in", "nic.in", "mil.in",
        "bank.in", "fin.in", "co.uk", "org.uk", "gov.uk", "ac.uk", "com.au", "net.au", "org.au", "co.nz", "com.sg", "com.my", "co.za", "com.br", "co.jp",
        "com.cn", "com.hk", "co.id", "com.ph", "com.pk", "com.bd", "com.np", "com.lk", "ae.org")

    // Words that push you to act or promise money. Grouped so the warning can say which kind it is.
    private val THREAT = listOf("kyc", "pan card", "update pan", "pan update", "link pan", "blocked", "will be blocked", "suspended", "deactivat",
        "disconnect", "will be closed", "expire today", "expires today", "expiring today", "last date today", "verify now", "verify your", "urgent",
        "immediately", "within 24 hours", "within 2 hours", "tonight", "last warning", "final notice", "penalty", "on hold", "customs", "re-delivery",
        "redelivery", "address incomplete", "unpaid", "pending refund")
    private val REWARD = listOf("you won", "you have won", "winner", "lottery", "prize", "jackpot", "reward points", "redeem", "claim", "free gift",
        "cashback of", "refund of", "tax refund", "part time", "part-time", "work from home", "earn rs", "earn ₹", "daily income", "loan approved",
        "instant loan", "betting", "casino", "crypto", "double your")

    // Links in text: with a scheme, starting with www., or a bare domain with a known ending.
    private val TLDS = "com|in|net|org|co|io|me|ly|gl|to|it|cc|gy|info|biz|app|dev|page|site|online|xyz|top|club|live|link|click|shop|store|icu|buzz|" +
        "work|tk|ml|ga|cf|gq|vip|win|loan|cam|sbs|cfd|bond|pw|su|ru|cn|uk|us|ai|tv|ws|id|sbi|bank|gov|edu|be|gd|at|sh|lol|fit|best|uno|bar|support"
    private val URL = Regex("(?i)(?:https?://[^\\s<>\"']+|www\\.[^\\s<>\"']+|(?<![@\\w.-])(?:[a-z0-9-]+\\.)+(?:$TLDS)(?![a-z0-9-])(?:/[^\\s<>\"']*)?)")
    private val IPV4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

    /** Every link in [body], with where it sits in the text. */
    fun find(body: String): List<Pair<IntRange, String>> = URL.findAll(body).mapNotNull { m ->
        var v = m.value.trimEnd('.', ',', ')', ']', '!', '?', ':', ';', '\'', '"')
        if (v.isEmpty()) return@mapNotNull null
        // "Rs.500" and "a/c.no" aren't links.
        if (!v.contains("://") && !v.lowercase(Locale.ROOT).startsWith("www.") && v.substringBefore('/').count { it == '.' } == 0) return@mapNotNull null
        IntRange(m.range.first, m.range.first + v.length - 1) to v
    }.toList()

    /** The worst result across all links in a message, or null when there are none. */
    fun worst(body: String, from: From?): Result? =
        find(body).map { check(it.second, body, from) }.maxByOrNull { it.level.ordinal }

    /** Host part of a link, lower case, without "www.", port or user name. */
    fun host(link: String): String {
        var s = link.trim()
        s = s.substringAfter("://", s)
        s = s.substringBefore('/').substringBefore('?').substringBefore('#')
        s = s.substringAfterLast('@')
        s = s.substringBefore(':')
        s = s.lowercase(Locale.ROOT).trimEnd('.')
        return s.removePrefix("www.")
    }

    /** The registrable part: "secure.hdfcbank.com" -> "hdfcbank.com", "abc.co.in" -> "abc.co.in". */
    fun site(host: String): String {
        if (IPV4.matches(host)) return host
        val parts = host.split('.').filter { it.isNotEmpty() }
        if (parts.size <= 2) return host
        val last2 = parts.takeLast(2).joinToString(".")
        return if (last2 in TWO_PART) parts.takeLast(3).joinToString(".") else last2
    }

    fun check(link: String, body: String = "", from: From? = null): Result {
        val authority = link.substringAfter("://", link).substringBefore('/')
        val host = host(link)
        val site = site(host)
        val strong = ArrayList<String>()
        val weak = ArrayList<String>()
        val notes = ArrayList<String>()
        val lower = link.lowercase(Locale.ROOT)
        val tld = host.substringAfterLast('.', "")

        val trustedSuffix = TRUSTED_SUFFIX.firstOrNull { site == it || site.endsWith(".$it") }
        val ownBrand = BRANDS.firstOrNull { b -> b.sites.any { site == it } }
        val trusted = when {
            trustedSuffix == "bank.in" -> "a registered Indian bank (.bank.in)"
            trustedSuffix != null -> "an Indian government site (.$trustedSuffix)"
            ownBrand != null -> ownBrand.name
            tld == "sbi" -> "SBI"
            else -> ALSO_TRUSTED[site]
        }

        if (authority.contains('@')) strong.add("The address hides its real destination behind an @ sign. The link really goes to $site.")
        if (IPV4.matches(host)) strong.add("It goes to a bare number address (an IP) instead of a named website.")
        if (host.contains("xn--") || host.any { it.code > 127 }) strong.add("The web address uses look-alike letters from another alphabet.")
        if (Regex("\\.apk(\\b|$|\\?)").containsMatchIn(lower)) strong.add("It downloads an app file. Installing an app from an SMS link can give a scammer control of your phone.")

        if (trusted == null) {
            lookalike(host)?.let { strong.add("It pretends to be $it's website, but it goes to $site, which isn't $it's own site.") }
            if (site in SHORTENERS) weak.add("It's a short link, which hides where it really goes.")
            if (tld in ODD_TLDS) weak.add("It ends in .$tld, a web ending that scam sites use a lot.")
            if (site.substringBefore('.').count { it == '-' } >= 2) weak.add("The website name is strung together with hyphens, a common trick in fake sites.")
            val t = body.lowercase(Locale.ROOT)
            val business = from != null && Sender.isBusiness(from.address) && Sender.dltParts(from.address)?.third != 'P'
            val threat = THREAT.filter { t.contains(it) }
            val reward = REWARD.filter { t.contains(it) }
            if (threat.isNotEmpty()) weak.add("The message pushes you to act fast (${quote(threat, body)}). Banks and offices don't ask for this by SMS link.")
            if (reward.isNotEmpty() && !business) weak.add("The message promises money or a prize (${quote(reward, body)}).")
            if (from != null && !from.isContact && !Sender.isBusiness(from.address))
                weak.add("It came from a personal mobile number, not a registered business sender. Banks and shops send from names like AX-HDFCBK.")
            if (lower.startsWith("http://")) notes.add("It isn't a secure (https) link.")
        }

        val level = when {
            strong.isNotEmpty() -> Level.DANGER
            weak.size >= 2 -> Level.DANGER
            weak.size == 1 -> Level.CAUTION
            else -> Level.OK
        }
        val reasons = strong + weak + (if (level != Level.OK) notes else emptyList())
        return Result(link, host, site, level, reasons, trusted)
    }

    /** The words as the message wrote them: "KYC" and "blocked". */
    private fun quote(words: List<String>, body: String): String = words.distinct().take(2).joinToString(" and ") { w ->
        val i = body.lowercase(Locale.ROOT).indexOf(w)
        "\u201C" + (if (i >= 0) body.substring(i, i + w.length) else w) + "\u201D"
    }

    /** The brand a host pretends to be, or null. */
    private fun lookalike(host: String): String? {
        val labels = host.split('.').dropLast(1)            // leave out the ending (.com, .in)
        if (labels.isEmpty()) return null
        val variants = labels.flatMap { normal(it) }.toSet()
        for (b in BRANDS) {
            for (tk in b.tokens) {
                for (v in variants) {
                    val parts = v.split('-').filter { it.isNotEmpty() }
                    val hit = if (tk.length <= 4) {
                        parts.any { it == tk || (it.startsWith(tk) && BAIT_PARTS.any { bp -> it.drop(tk.length).startsWith(bp) }) || (it.endsWith(tk) && it.dropLast(tk.length) in BAIT_PARTS) }
                    } else v.contains(tk) || (tk.length >= 6 && parts.any { p -> p.length >= 5 && osa(p, tk) == 1 })
                    if (hit) return b.name
                }
            }
        }
        return null
    }

    private val BAIT_PARTS = setOf("kyc", "update", "verify", "online", "bank", "login", "secure", "care", "help", "support", "reward", "rewards",
        "card", "cards", "yono", "pay", "net", "netbanking", "app", "in", "india", "service", "services", "refund", "points", "official", "web")

    /** Spellings with digits swapped back for letters: "sb1-kyc" -> "sbi-kyc". */
    private fun normal(s: String): List<String> {
        val base = s.lowercase(Locale.ROOT).replace("rn", "m").replace("vv", "w")
        val a = base.replace('0', 'o').replace('1', 'i').replace('3', 'e').replace('4', 'a').replace('5', 's').replace('7', 't').replace('@', 'a')
        val b = a.replace('i', 'l')
        return listOf(s.lowercase(Locale.ROOT), a, b).distinct()
    }

    /** Edit distance with swapped neighbours counted as one change. */
    private fun osa(x: String, y: String): Int {
        val d = Array(x.length + 1) { IntArray(y.length + 1) }
        for (i in 0..x.length) d[i][0] = i
        for (j in 0..y.length) d[0][j] = j
        for (i in 1..x.length) for (j in 1..y.length) {
            val c = if (x[i - 1] == y[j - 1]) 0 else 1
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + c)
            if (i > 1 && j > 1 && x[i - 1] == y[j - 2] && x[i - 2] == y[j - 1]) d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
        }
        return d[x.length][y.length]
    }
}
