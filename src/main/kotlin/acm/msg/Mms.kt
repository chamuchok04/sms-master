package `in`.acmpro.smsmaster.msg

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.Telephony
import `in`.acmpro.smsmaster.core.Bucket
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.data.Changes
import `in`.acmpro.smsmaster.data.Db
import `in`.acmpro.smsmaster.core.Sender
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Minimal reader for MMS PDUs (WAP-209 / OMA MMS encapsulation).
 * Reads the two messages we need: m-notification-ind (130) and m-retrieve-conf (132).
 */
class Pdu(private val b: ByteArray) {
    var pos = 0
    val headers = HashMap<Int, Any>()
    var contentType: String = ""
    val parts = ArrayList<Part>()

    class Part(val type: String, val name: String?, val cid: String?, val location: String?, val charset: Int, val data: ByteArray)

    private fun more() = pos < b.size
    private fun u8(): Int = b[pos++].toInt() and 0xFF
    private fun peek(): Int = b[pos].toInt() and 0xFF

    fun uintvar(): Long {
        var v = 0L
        while (true) {
            val x = u8()
            v = (v shl 7) or (x and 0x7F).toLong()
            if (x and 0x80 == 0) return v
        }
    }

    fun text(): String {
        if (more() && peek() == 0x7F) pos++
        val start = pos
        while (more() && b[pos].toInt() != 0) pos++
        val s = String(b, start, pos - start, Charsets.UTF_8)
        if (more()) pos++
        return s
    }

    fun valueLength(): Int {
        val x = u8()
        return if (x < 31) x else if (x == 31) uintvar().toInt() else { pos--; 0 }
    }

    fun longInt(): Long {
        val n = u8()
        var v = 0L
        for (i in 0 until n) v = (v shl 8) or u8().toLong()
        return v
    }

    fun integer(): Long { val x = peek(); return if (x >= 0x80) (u8() and 0x7F).toLong() else longInt() }

    /** Encoded-string-value: plain text, or length + charset + text. */
    fun encodedString(): String {
        val x = peek()
        if (x < 31 || x == 31) {
            val len = valueLength(); val end = pos + len
            integer()
            val s = text()
            pos = end
            return s
        }
        return text()
    }

    fun skipValue() {
        val x = peek()
        when {
            x < 31 -> { pos++; pos += x }
            x == 31 -> { pos++; pos += uintvar().toInt() }
            x < 128 -> text()
            else -> pos++
        }
    }

    /** Content-Type with parameters. Returns media type, fills params. */
    fun contentTypeValue(params: HashMap<String, Any>): String {
        val x = peek()
        if (x >= 0x80) { pos++; return wellKnown(x and 0x7F) }
        if (x in 32..127) return text()
        val len = valueLength(); val end = pos + len
        val media = if (peek() >= 0x80) wellKnown(u8() and 0x7F) else text()
        while (pos < end) {
            val p = peek()
            if (p >= 0x80) {
                val code = u8() and 0x7F
                when (code) {
                    0x01 -> params["charset"] = integer()
                    0x05, 0x17 -> params["name"] = text()
                    0x0A, 0x19 -> params["start"] = text()
                    0x09, 0x1A -> { if (peek() >= 0x80) params["type"] = wellKnown(u8() and 0x7F) else params["type"] = text() }
                    else -> skipValue()
                }
            } else {
                val name = text()
                if (pos < end) { if (peek() in 32..127) params[name.lowercase()] = text() else skipValue() }
            }
        }
        pos = end
        return media
    }

    fun parseHeaders() {
        while (more()) {
            val f = u8()
            if (f < 0x80) { pos--; text(); if (more()) text(); continue }
            when (val code = f and 0x7F) {
                0x0C, 0x0D, 0x0A, 0x0F, 0x06, 0x10, 0x11, 0x14, 0x15, 0x12 -> {
                    if (peek() >= 0x80) headers[code] = u8() and 0x7F else skipValue()
                }
                0x03, 0x0B, 0x18 -> headers[code] = text()
                0x05, 0x0E -> headers[code] = longInt()
                0x08, 0x07 -> {
                    val len = valueLength(); val end = pos + len
                    val tok = u8(); headers[code] = (if (tok == 0x80) "abs:" else "rel:") + longInt(); pos = end
                }
                0x09 -> {
                    val len = valueLength(); val end = pos + len
                    val tok = u8()
                    headers[code] = if (tok == 0x80) encodedString() else ""
                    pos = end
                }
                0x16, 0x17, 0x02, 0x01, 0x13 -> {
                    val s = encodedString()
                    if (code == 0x17) headers[code] = ((headers[code] as? String)?.let { "$it;" } ?: "") + s else headers[code] = s
                }
                0x04 -> {
                    val params = HashMap<String, Any>()
                    contentType = contentTypeValue(params)
                    return // body follows Content-Type
                }
                else -> skipValue()
            }
        }
    }

    fun parseBody() {
        if (!contentType.startsWith("application/vnd.wap.multipart") && !contentType.startsWith("multipart/")) {
            if (more()) parts.add(Part(contentType, null, null, null, 106, b.copyOfRange(pos, b.size)))
            return
        }
        val n = uintvar().toInt()
        for (i in 0 until n) {
            if (!more()) break
            val hLen = uintvar().toInt()
            val dLen = uintvar().toInt()
            val hEnd = pos + hLen
            val params = HashMap<String, Any>()
            val type = contentTypeValue(params)
            var cid: String? = null
            var loc: String? = null
            while (pos < hEnd) {
                val h = peek()
                if (h >= 0x80) {
                    pos++
                    when (h and 0x7F) {
                        0x40 -> cid = text().trim('<', '>', '"')
                        0x0E -> loc = text()
                        else -> skipValue()
                    }
                } else {
                    val name = text().lowercase()
                    val v = if (pos < hEnd) text() else ""
                    if (name == "content-id") cid = v.trim('<', '>', '"')
                    if (name == "content-location") loc = v
                }
            }
            pos = hEnd
            val end = minOf(b.size, pos + dLen)
            val data = b.copyOfRange(pos, end)
            pos = end
            parts.add(Part(type, params["name"] as? String, cid, loc, ((params["charset"] as? Long) ?: 106L).toInt(), data))
        }
    }

    val messageType: Int get() = (headers[0x0C] as? Int) ?: 0
    val from: String get() = ((headers[0x09] as? String) ?: "").substringBefore("/TYPE=")
    val contentLocation: String? get() = headers[0x03] as? String
    val transactionId: String? get() = headers[0x18] as? String
    val subject: String? get() = (headers[0x16] as? String)?.takeIf { it.isNotBlank() }
    val date: Long get() = (headers[0x05] as? Long) ?: (System.currentTimeMillis() / 1000)
    val messageId: String? get() = headers[0x0B] as? String

    companion object {
        fun parse(bytes: ByteArray, body: Boolean): Pdu? = try {
            Pdu(bytes).apply { parseHeaders(); if (body) parseBody() }
        } catch (e: Exception) { android.util.Log.e("SMSM", "pdu", e); null }

        private val TYPES = mapOf(
            0x00 to "*/*", 0x01 to "text/*", 0x02 to "text/html", 0x03 to "text/plain", 0x06 to "text/x-vCalendar",
            0x07 to "text/x-vCard", 0x0C to "multipart/mixed", 0x0D to "multipart/form-data", 0x0E to "multipart/byterantes",
            0x0F to "multipart/alternative", 0x10 to "application/*", 0x1C to "image/*", 0x1D to "image/gif", 0x1E to "image/jpeg",
            0x1F to "image/tiff", 0x20 to "image/png", 0x21 to "image/vnd.wap.wbmp", 0x22 to "application/vnd.wap.multipart.*",
            0x23 to "application/vnd.wap.multipart.mixed", 0x26 to "application/vnd.wap.multipart.alternative",
            0x33 to "application/vnd.wap.multipart.related", 0x3E to "application/smil"
        )
        fun wellKnown(code: Int): String = TYPES[code] ?: "application/octet-stream"
    }
}

/** MMS arrive as a WAP push notification. We fetch the content through the platform. */
class WapPushReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) return
        if (intent.type != "application/vnd.wap.mms-message") return
        val data = intent.getByteArrayExtra("data") ?: return
        val subId = intent.getIntExtra("android.telephony.extra.SUBSCRIPTION_INDEX", intent.getIntExtra("subscription", -1))
        val pdu = Pdu.parse(data, false) ?: return
        if (pdu.messageType != 130) return
        val loc = pdu.contentLocation ?: return
        val app = ctx.applicationContext
        val file = File(app.cacheDir, "mms/${System.nanoTime()}.pdu").apply { parentFile?.mkdirs(); createNewFile() }
        val uri = MmsFileProvider.uriFor(file.name)
        try { app.grantUriPermission("com.android.phone", uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
        val done = Intent(app, MmsDownloadedReceiver::class.java).setAction(MmsDownloadedReceiver.ACTION)
            .putExtra("file", file.absolutePath).putExtra("sub", subId).putExtra("from", pdu.from)
        val pi = PendingIntent.getBroadcast(app, (System.nanoTime() and 0x7fffffff).toInt(), done, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        try {
            Sending.manager(app, subId).downloadMultimediaMessage(app, loc, uri, null, pi)
        } catch (e: Exception) {
            android.util.Log.e("SMSM", "mms download", e)
            Notifier.system(app, 66001, "Picture message not downloaded", "From ${Notifier.display(app, pdu.from)}. Check mobile data and try again later.")
        }
    }
}

class MmsDownloadedReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val path = intent.getStringExtra("file") ?: return
        val subId = intent.getIntExtra("sub", -1)
        val from = intent.getStringExtra("from") ?: ""
        val ok = resultCode == Activity.RESULT_OK
        val app = ctx.applicationContext
        val pending = goAsync()
        Bg.run {
            try {
                val f = File(path)
                val bytes = if (ok && f.exists()) f.readBytes() else ByteArray(0)
                f.delete()
                val pdu = if (bytes.isNotEmpty()) Pdu.parse(bytes, true) else null
                if (pdu == null || pdu.messageType != 132) {
                    Notifier.system(app, 66001, "Picture message not downloaded", "From ${Notifier.display(app, from)}. Check mobile data and try again later.")
                } else {
                    val res = MmsWriter.persist(app, pdu, subId)
                    if (res != null) {
                        val sender = pdu.from.ifBlank { from }
                        val text = pdu.parts.firstOrNull { it.type.startsWith("text/plain") }?.let { String(it.data, Charsets.UTF_8) }
                        Notifier.incoming(app, res.second, res.first, sender, text ?: pdu.subject ?: "Picture message", Bucket.PEOPLE.takeIf { !Sender.isBusiness(sender) } ?: Bucket.UPDATES, null, subId)
                    }
                }
                Changes.fire()
            } finally { pending.finish() }
        }
    }
    companion object { const val ACTION = "in.acmpro.labs.smsmaster.MMS_DOWNLOADED" }
}

object MmsWriter {
    /** Writes a retrieved MMS to the system store. Returns (mmsId, threadId). */
    fun persist(ctx: Context, pdu: Pdu, subId: Int): Pair<Long, Long>? {
        val cr = ctx.contentResolver
        val from = pdu.from
        val others = (pdu.headers[0x17] as? String)?.split(';')?.map { it.substringBefore("/TYPE=") }?.filter { it.isNotBlank() } ?: emptyList()
        val thread = try { Telephony.Threads.getOrCreateThreadId(ctx, setOf(from)) } catch (_: Exception) { return null }
        val v = ContentValues().apply {
            put(Telephony.Mms.THREAD_ID, thread)
            put(Telephony.Mms.DATE, pdu.date)
            put(Telephony.Mms.DATE_SENT, pdu.date)
            put(Telephony.Mms.MESSAGE_BOX, Telephony.Mms.MESSAGE_BOX_INBOX)
            put(Telephony.Mms.READ, 0)
            put(Telephony.Mms.SEEN, 0)
            put(Telephony.Mms.MESSAGE_TYPE, 132)
            put(Telephony.Mms.MMS_VERSION, 0x12)
            put(Telephony.Mms.CONTENT_TYPE, pdu.contentType)
            pdu.subject?.let { put(Telephony.Mms.SUBJECT, it); put(Telephony.Mms.SUBJECT_CHARSET, 106) }
            pdu.messageId?.let { put(Telephony.Mms.MESSAGE_ID, it) }
            pdu.transactionId?.let { put(Telephony.Mms.TRANSACTION_ID, it) }
            put(Telephony.Mms.SUBSCRIPTION_ID, subId)
            put(Telephony.Mms.TEXT_ONLY, if (pdu.parts.all { it.type.startsWith("text/") || it.type == "application/smil" }) 1 else 0)
        }
        val uri = cr.insert(Telephony.Mms.Inbox.CONTENT_URI, v) ?: return null
        val id = uri.lastPathSegment?.toLongOrNull() ?: return null
        val addrUri = Uri.parse("content://mms/$id/addr")
        cr.insert(addrUri, ContentValues().apply { put("address", from); put("type", 137); put("charset", 106); put("msg_id", id) })
        for (o in others) cr.insert(addrUri, ContentValues().apply { put("address", o); put("type", 151); put("charset", 106); put("msg_id", id) })
        val partUri = Uri.parse("content://mms/$id/part")
        for ((i, p) in pdu.parts.withIndex()) {
            val pv = ContentValues().apply {
                put("mid", id)
                put("seq", i)
                put("ct", p.type)
                put("chset", p.charset)
                put("cid", "<" + (p.cid ?: "part$i") + ">")
                put("cl", p.location ?: p.name ?: "part$i")
                p.name?.let { put("name", it) }
                if (p.type.startsWith("text/") || p.type == "application/smil") put("text", String(p.data, Charsets.UTF_8))
            }
            val pu = cr.insert(partUri, pv) ?: continue
            if (!(p.type.startsWith("text/") || p.type == "application/smil")) {
                try { cr.openOutputStream(pu)?.use { it.write(p.data) } } catch (e: Exception) { android.util.Log.e("SMSM", "part", e) }
            }
        }
        return id to thread
    }
}

/** Private file hand-off for MMS downloads. Not exported; the phone process gets a one-off grant. */
class MmsFileProvider : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri) = "application/vnd.wap.mms-message"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val name = uri.lastPathSegment ?: return null
        if (name.contains('/') || name.contains("..")) return null
        val f = File(File(context!!.cacheDir, "mms"), name)
        val m = if (mode.contains('w')) ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
                else ParcelFileDescriptor.MODE_READ_ONLY
        return ParcelFileDescriptor.open(f, m)
    }
    companion object {
        const val AUTH = "in.acmpro.labs.smsmaster.mmsfiles"
        fun uriFor(name: String): Uri = Uri.parse("content://$AUTH/$name")
    }
}

@Suppress("unused") private fun keep(o: ByteArrayOutputStream, d: Db?) = Unit
