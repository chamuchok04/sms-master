package `in`.acmpro.smsmaster.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.SubscriptionManager
import `in`.acmpro.smsmaster.core.Sender

/** One conversation as Android's SMS store keeps it. */
data class Conv(val threadId: Long, val addresses: List<String>, val date: Long, val snippet: String, val read: Boolean, val count: Int) {
    val address: String get() = addresses.firstOrNull() ?: ""
    val isGroup: Boolean get() = addresses.size > 1
    val senderKey: String get() = if (isGroup) "group:$threadId" else Sender.key(address)
}

/** One message (SMS or MMS) inside a conversation. */
data class Msg(
    val id: Long, val mms: Boolean, val threadId: Long, val address: String, val body: String, val date: Long,
    val type: Int, val read: Boolean, val subId: Int, val images: List<Uri> = emptyList()
) {
    val incoming: Boolean get() = type == Telephony.Sms.MESSAGE_TYPE_INBOX
    val failed: Boolean get() = type == Telephony.Sms.MESSAGE_TYPE_FAILED
    val pending: Boolean get() = type == Telephony.Sms.MESSAGE_TYPE_OUTBOX || type == Telephony.Sms.MESSAGE_TYPE_QUEUED
}

/** Access to Android's SMS/MMS store. Only works fully while SMS Master is the default SMS app. */
class SmsStore(private val ctx: Context) {
    private val cr = ctx.contentResolver

    fun canRead(): Boolean = ctx.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
    fun isDefault(): Boolean = Telephony.Sms.getDefaultSmsPackage(ctx) == ctx.packageName

    private fun canonical(): HashMap<Long, String> {
        val m = HashMap<Long, String>()
        try {
            cr.query(Uri.parse("content://mms-sms/canonical-addresses"), arrayOf("_id", "address"), null, null, null)?.use { c ->
                while (c.moveToNext()) m[c.getLong(0)] = c.getString(1) ?: ""
            }
        } catch (_: Exception) {}
        return m
    }

    fun conversations(): List<Conv> {
        if (!canRead()) return emptyList()
        val addr = canonical()
        val out = ArrayList<Conv>()
        try {
            cr.query(
                Uri.parse("content://mms-sms/conversations?simple=true"),
                arrayOf("_id", "date", "message_count", "recipient_ids", "snippet", "read"),
                null, null, "date DESC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val count = c.getInt(2)
                    if (count == 0) continue
                    val ids = (c.getString(3) ?: "").split(' ').mapNotNull { it.trim().toLongOrNull() }
                    val addrs = ids.mapNotNull { addr[it] }.filter { it.isNotBlank() }
                    out.add(Conv(c.getLong(0), addrs, c.getLong(1), c.getString(4) ?: "", c.getInt(5) == 1, count))
                }
            }
        } catch (_: Exception) {}
        return out
    }

    /** Unread inbound count per thread (SMS + MMS). */
    fun unreadCounts(): HashMap<Long, Int> {
        val m = HashMap<Long, Int>()
        if (!canRead()) return m
        try {
            cr.query(Telephony.Sms.CONTENT_URI, arrayOf("thread_id"), "read=0 AND type=1", null, null)?.use { c ->
                while (c.moveToNext()) { val t = c.getLong(0); m[t] = (m[t] ?: 0) + 1 }
            }
            cr.query(Telephony.Mms.CONTENT_URI, arrayOf("thread_id"), "read=0 AND msg_box=1", null, null)?.use { c ->
                while (c.moveToNext()) { val t = c.getLong(0); m[t] = (m[t] ?: 0) + 1 }
            }
        } catch (_: Exception) {}
        return m
    }

    /** Latest messages of a thread, oldest first. */
    fun messages(threadId: Long, limit: Int): List<Msg> {
        val out = ArrayList<Msg>()
        try {
            cr.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf("_id", "address", "body", "date", "type", "read", "sub_id"),
                "thread_id=?", arrayOf(threadId.toString()), "date DESC LIMIT $limit"
            )?.use { c ->
                while (c.moveToNext()) out.add(Msg(c.getLong(0), false, threadId, c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3), c.getInt(4), c.getInt(5) == 1, c.getInt(6)))
            }
        } catch (_: Exception) {}
        out.addAll(mms(threadId, limit))
        out.sortWith(Comparator { x, y -> java.lang.Long.compare(x.date, y.date) })
        return if (out.size > limit) out.subList(out.size - limit, out.size) else out
    }

    private fun mms(threadId: Long, limit: Int): List<Msg> {
        val rows = ArrayList<Msg>()
        try {
            cr.query(
                Telephony.Mms.CONTENT_URI, arrayOf("_id", "date", "msg_box", "read", "sub_id"),
                "thread_id=?", arrayOf(threadId.toString()), "date DESC LIMIT $limit"
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val box = c.getInt(2)
                    val (text, images) = mmsParts(id)
                    val from = if (box == Telephony.Mms.MESSAGE_BOX_INBOX) mmsFrom(id) else ""
                    rows.add(Msg(id, true, threadId, from, text, c.getLong(1) * 1000L, box, c.getInt(3) == 1, c.getInt(4), images))
                }
            }
        } catch (_: Exception) {}
        return rows
    }

    fun mmsParts(id: Long): Pair<String, List<Uri>> {
        val sb = StringBuilder()
        val imgs = ArrayList<Uri>()
        try {
            cr.query(Uri.parse("content://mms/part"), arrayOf("_id", "ct", "text"), "mid=?", arrayOf(id.toString()), null)?.use { c ->
                while (c.moveToNext()) {
                    val ct = c.getString(1) ?: ""
                    when {
                        ct == "text/plain" -> { val t = c.getString(2); if (!t.isNullOrEmpty()) { if (sb.isNotEmpty()) sb.append('\n'); sb.append(t) } }
                        ct.startsWith("image/") -> imgs.add(Uri.parse("content://mms/part/" + c.getLong(0)))
                    }
                }
            }
        } catch (_: Exception) {}
        return sb.toString() to imgs
    }

    private fun mmsFrom(id: Long): String {
        try {
            cr.query(Uri.parse("content://mms/$id/addr"), arrayOf("address", "type"), "type=137", null, null)?.use { c ->
                if (c.moveToFirst()) return c.getString(0) ?: ""
            }
        } catch (_: Exception) {}
        return ""
    }

    fun threadIdFor(addresses: Set<String>): Long = Telephony.Threads.getOrCreateThreadId(ctx, addresses)

    fun insertInbox(address: String, body: String, dateSent: Long, subId: Int, read: Boolean = false, date: Long = System.currentTimeMillis()): Uri? {
        val v = ContentValues().apply {
            put("address", address); put("body", body); put("date", date); put("date_sent", dateSent)
            put("read", if (read) 1 else 0); put("seen", if (read) 1 else 0); put("type", Telephony.Sms.MESSAGE_TYPE_INBOX)
            if (subId >= 0) put("sub_id", subId)
        }
        return cr.insert(Telephony.Sms.Inbox.CONTENT_URI, v)
    }

    fun insertOutgoing(address: String, body: String, subId: Int): Uri? {
        val v = ContentValues().apply {
            put("address", address); put("body", body); put("date", System.currentTimeMillis())
            put("read", 1); put("seen", 1); put("type", Telephony.Sms.MESSAGE_TYPE_OUTBOX)
            if (subId >= 0) put("sub_id", subId)
        }
        return cr.insert(Telephony.Sms.CONTENT_URI, v)
    }

    fun setType(uri: Uri, type: Int) {
        try { cr.update(uri, ContentValues().apply { put("type", type) }, null, null) } catch (_: Exception) {}
    }

    fun threadOf(uri: Uri): Long = try {
        cr.query(uri, arrayOf("thread_id"), null, null, null)?.use { c -> if (c.moveToFirst()) c.getLong(0) else -1L } ?: -1L
    } catch (_: Exception) { -1L }

    fun smsById(id: Long): Msg? = try {
        cr.query(Telephony.Sms.CONTENT_URI, arrayOf("_id", "address", "body", "date", "type", "read", "sub_id", "thread_id"), "_id=?", arrayOf(id.toString()), null)?.use { c ->
            if (c.moveToFirst()) Msg(c.getLong(0), false, c.getLong(7), c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3), c.getInt(4), c.getInt(5) == 1, c.getInt(6)) else null
        }
    } catch (_: Exception) { null }

    fun markThreadRead(threadId: Long) {
        val v = ContentValues().apply { put("read", 1); put("seen", 1) }
        try { cr.update(Telephony.Sms.CONTENT_URI, v, "thread_id=? AND (read=0 OR seen=0)", arrayOf(threadId.toString())) } catch (_: Exception) {}
        try { cr.update(Telephony.Mms.CONTENT_URI, v, "thread_id=? AND (read=0 OR seen=0)", arrayOf(threadId.toString())) } catch (_: Exception) {}
    }

    fun markThreadUnread(threadId: Long) {
        try {
            cr.query(Telephony.Sms.CONTENT_URI, arrayOf("_id"), "thread_id=? AND type=1", arrayOf(threadId.toString()), "date DESC LIMIT 1")?.use { c ->
                if (c.moveToFirst()) cr.update(Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, c.getLong(0).toString()), ContentValues().apply { put("read", 0) }, null, null)
            }
        } catch (_: Exception) {}
    }

    fun markSmsRead(id: Long) {
        try { cr.update(Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, id.toString()), ContentValues().apply { put("read", 1); put("seen", 1) }, null, null) } catch (_: Exception) {}
    }

    fun deleteThread(threadId: Long) {
        try { cr.delete(Uri.withAppendedPath(Telephony.Threads.CONTENT_URI, threadId.toString()), null, null) } catch (_: Exception) {}
    }

    fun deleteMessage(m: Msg) {
        val base = if (m.mms) Telephony.Mms.CONTENT_URI else Telephony.Sms.CONTENT_URI
        try { cr.delete(Uri.withAppendedPath(base, m.id.toString()), null, null) } catch (_: Exception) {}
    }

    fun deleteSms(ids: Collection<Long>): Int {
        var n = 0
        for (id in ids) try { n += cr.delete(Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, id.toString()), null, null) } catch (_: Exception) {}
        return n
    }

    /** Plain search over SMS text and sender. */
    fun search(q: String, limit: Int = 200): List<Msg> {
        val out = ArrayList<Msg>()
        if (q.isBlank() || !canRead()) return out
        val like = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        try {
            cr.query(
                Telephony.Sms.CONTENT_URI, arrayOf("_id", "address", "body", "date", "type", "read", "sub_id", "thread_id"),
                "body LIKE ? ESCAPE '\\' OR address LIKE ? ESCAPE '\\'", arrayOf(like, like), "date DESC LIMIT $limit"
            )?.use { c ->
                while (c.moveToNext()) out.add(Msg(c.getLong(0), false, c.getLong(7), c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3), c.getInt(4), c.getInt(5) == 1, c.getInt(6)))
            }
        } catch (_: Exception) {}
        return out
    }

    /**
     * Inbox search: words in the text, the sender's name or number (contacts included), and amounts
     * written any way ("12500", "12,500", "₹12,500.00").
     */
    fun searchSmart(q: String, limit: Int = 200): List<Msg> {
        val out = ArrayList<Msg>()
        val query = q.trim()
        if (query.isBlank() || !canRead()) return out
        fun esc(x: String) = "%" + x.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        val where = ArrayList<String>(); val args = ArrayList<String>()
        fun add(col: String, v: String) { where.add("$col LIKE ? ESCAPE '\\'"); args.add(esc(v)) }
        add("body", query); add("address", query)
        // Amounts: match with and without grouping commas.
        val digits = query.replace("₹", "").replace("Rs.", "", true).replace("Rs", "", true).replace("INR", "", true).replace(",", "").replace(" ", "")
        if (digits.isNotEmpty() && digits.all { it.isDigit() || it == '.' } && digits.any { it.isDigit() }) {
            val whole = digits.substringBefore('.')
            val frac = digits.substringAfter('.', "")
            if (whole.length >= 2) {
                val variants = linkedSetOf(whole, indian(whole), western(whole))
                for (v in variants) add("body", if (frac.isNotEmpty()) "$v.$frac" else v)
            }
        }
        // Sender names: contacts whose name matches, and business senders shown by name (HDFC Bank -> HDFCBK).
        for (e in (if (Contacts.can(ctx)) Contacts.search(ctx, query, 10) else emptyList())) {
            val d = e.number.filter { it.isDigit() }.takeLast(10)
            if (d.length >= 6) add("address", d)
        }
        val compact = query.replace(" ", "").uppercase()
        if (compact.length >= 3 && compact != query) add("address", compact)
        try {
            cr.query(
                Telephony.Sms.CONTENT_URI, arrayOf("_id", "address", "body", "date", "type", "read", "sub_id", "thread_id"),
                where.joinToString(" OR "), args.toTypedArray(), "date DESC LIMIT $limit"
            )?.use { c ->
                while (c.moveToNext()) out.add(Msg(c.getLong(0), false, c.getLong(7), c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3), c.getInt(4), c.getInt(5) == 1, c.getInt(6)))
            }
        } catch (_: Exception) {}
        return out
    }

    /**
     * Filtered search (spec 5). [keyword] matches text, sender and amounts written any way; [sender] matches
     * the number, header or a contact's name; dates are inclusive millis (0 = open). AND across fields.
     */
    fun filtered(keyword: String, sender: String, from: Long, to: Long, subId: Int, unreadOnly: Boolean, limit: Int = 3000): List<Msg> {
        val out = ArrayList<Msg>()
        if (!canRead()) return out
        fun esc(x: String) = "%" + x.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        val and = ArrayList<String>(); val args = ArrayList<String>()
        if (from > 0) { and.add("date >= ?"); args.add(from.toString()) }
        if (to > 0) { and.add("date <= ?"); args.add(to.toString()) }
        if (subId >= 0) { and.add("sub_id = ?"); args.add(subId.toString()) }
        if (unreadOnly) and.add("read = 0")
        val kw = keyword.trim()
        if (kw.isNotEmpty()) {
            val or = ArrayList<String>()
            fun add(col: String, v: String) { or.add("$col LIKE ? ESCAPE '\\'"); args.add(esc(v)) }
            add("body", kw); add("address", kw)
            val digits = kw.replace("₹", "").replace("Rs.", "", true).replace("Rs", "", true).replace("INR", "", true).replace(",", "").replace(" ", "")
            if (digits.isNotEmpty() && digits.all { it.isDigit() || it == '.' } && digits.any { it.isDigit() }) {
                val whole = digits.substringBefore('.'); val frac = digits.substringAfter('.', "")
                if (whole.length >= 2) for (v in linkedSetOf(whole, indian(whole), western(whole))) add("body", if (frac.isNotEmpty()) "$v.$frac" else v)
            }
            and.add("(" + or.joinToString(" OR ") + ")")
        }
        val sd = sender.trim()
        if (sd.isNotEmpty()) {
            val or = ArrayList<String>()
            fun add(v: String) { or.add("address LIKE ? ESCAPE '\\'"); args.add(esc(v)) }
            add(sd)
            val compact = sd.replace(" ", "").uppercase()
            if (compact.length >= 3 && compact != sd) add(compact)
            val d = sd.filter { it.isDigit() }
            if (d.length >= 6) add(d.takeLast(10))
            for (e in (if (Contacts.can(ctx)) Contacts.search(ctx, sd, 10) else emptyList())) {
                val n = e.number.filter { it.isDigit() }.takeLast(10)
                if (n.length >= 6) add(n)
            }
            and.add("(" + or.joinToString(" OR ") + ")")
        }
        try {
            cr.query(
                Telephony.Sms.CONTENT_URI, arrayOf("_id", "address", "body", "date", "type", "read", "sub_id", "thread_id"),
                if (and.isEmpty()) null else and.joinToString(" AND "), if (args.isEmpty()) null else args.toTypedArray(), "date DESC LIMIT $limit"
            )?.use { c ->
                while (c.moveToNext()) out.add(Msg(c.getLong(0), false, c.getLong(7), c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3), c.getInt(4), c.getInt(5) == 1, c.getInt(6)))
            }
        } catch (_: Exception) {}
        return out
    }

    private fun indian(w: String): String {
        if (w.length <= 3) return w
        val last3 = w.takeLast(3); var rest = w.dropLast(3)
        val parts = ArrayList<String>()
        while (rest.length > 2) { parts.add(0, rest.takeLast(2)); rest = rest.dropLast(2) }
        if (rest.isNotEmpty()) parts.add(0, rest)
        return parts.joinToString(",") + "," + last3
    }

    private fun western(w: String): String = w.reversed().chunked(3).joinToString(",").reversed()

    fun totalSms(): Int = try {
        cr.query(Telephony.Sms.CONTENT_URI, arrayOf("_id"), null, null, null)?.use { it.count } ?: 0
    } catch (_: Exception) { 0 }
}

/** Saved contacts, matched on the last 10 digits of a number. */
object Contacts {
    @Volatile private var cache: HashMap<String, String>? = null
    @Volatile private var loadedAt = 0L

    fun can(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun all(ctx: Context): HashMap<String, String> {
        val now = System.currentTimeMillis()
        cache?.let { if (now - loadedAt < 60_000) return it }
        val m = HashMap<String, String>()
        if (can(ctx)) try {
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME), null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    val n = c.getString(0) ?: continue
                    val d = n.filter { it.isDigit() }
                    if (d.length < 6) continue
                    m[d.takeLast(10)] = c.getString(1) ?: n
                }
            }
        } catch (_: Exception) {}
        cache = m; loadedAt = now
        return m
    }

    fun invalidate() { loadedAt = 0 }

    fun nameFor(ctx: Context, address: String): String? {
        if (address.any { it.isLetter() }) return null
        val d = address.filter { it.isDigit() }
        if (d.length < 6) return null
        return all(ctx)[d.takeLast(10)]
    }

    data class Entry(val name: String, val number: String)

    fun search(ctx: Context, q: String, limit: Int = 30): List<Entry> {
        val out = ArrayList<Entry>()
        if (!can(ctx) || q.isBlank()) return out
        try {
            ctx.contentResolver.query(
                Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(q)),
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null
            )?.use { c -> while (c.moveToNext() && out.size < limit) out.add(Entry(c.getString(0) ?: "", c.getString(1) ?: "")) }
        } catch (_: Exception) {}
        return out
    }
}

/** Dual-SIM helpers. */
object Sims {
    data class Sim(val subId: Int, val slot: Int, val name: String)

    @SuppressLint("MissingPermission")
    fun active(ctx: Context): List<Sim> {
        if (ctx.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return emptyList()
        return try {
            val sm = ctx.getSystemService(SubscriptionManager::class.java)
            (sm.activeSubscriptionInfoList ?: emptyList()).map { Sim(it.subscriptionId, it.simSlotIndex + 1, (it.displayName ?: "SIM ${it.simSlotIndex + 1}").toString()) }
                .sortedWith(Comparator { x, y -> Integer.compare(x.slot, y.slot) })
        } catch (_: Exception) { emptyList() }
    }

    fun defaultSms(): Int = SubscriptionManager.getDefaultSmsSubscriptionId()

    /** "SIM 1" for a sub id, or null on single-SIM phones. */
    fun label(ctx: Context, subId: Int, sims: List<Sim> = active(ctx)): String? {
        if (sims.size < 2) return null
        return sims.firstOrNull { it.subId == subId }?.let { "SIM ${it.slot}" }
    }
}
