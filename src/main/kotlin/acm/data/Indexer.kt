package `in`.acmpro.smsmaster.data

import android.content.Context
import android.provider.Telephony
import `in`.acmpro.smsmaster.core.Bucket
import `in`.acmpro.smsmaster.core.CodeDetector
import `in`.acmpro.smsmaster.core.Sender
import `in`.acmpro.smsmaster.core.Sorter
import java.util.concurrent.Executors

/** Background work and simple change notifications for the UI. */
object Bg {
    private val pool = Executors.newFixedThreadPool(2)
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    fun run(task: () -> Unit) { pool.execute { try { task() } catch (e: Throwable) { android.util.Log.e("SMSM", "bg", e) } } }
    fun ui(task: () -> Unit) { main.post(task) }
    fun uiDelayed(ms: Long, task: Runnable) { main.postDelayed(task, ms) }
    fun cancel(task: Runnable) { main.removeCallbacks(task) }
}

/** In-process "something changed" signal, so open screens refresh after a new SMS or a send. */
object Changes {
    private val listeners = LinkedHashSet<() -> Unit>()
    fun listen(l: () -> Unit) { synchronized(listeners) { listeners.add(l) } }
    fun unlisten(l: () -> Unit) { synchronized(listeners) { listeners.remove(l) } }
    fun fire() { val copy = synchronized(listeners) { listeners.toList() }; Bg.ui { copy.forEach { it() } } }
}

/**
 * Reads Android's SMS store (Path A import) and derives our index: a bucket per sender and the
 * list of one-time codes. Safe to run again: it only fills gaps and never overrides "Move to" choices.
 */
class Indexer(private val ctx: Context) {
    data class Progress(val read: Int, val total: Int, val people: Int, val updates: Int, val deals: Int, val codes: Int, val done: Boolean)

    fun run(onProgress: (Progress) -> Unit) {
        val store = SmsStore(ctx)
        val db = Db.get(ctx)
        val fallback = `in`.acmpro.smsmaster.data.Prefs(ctx).otpFallbackMins
        val contacts = Contacts.all(ctx)
        val known = db.allSenders()
        val total = store.totalSms()
        val latestBody = HashMap<String, String>()    // sender key -> most recent inbound text
        val senderAddr = HashMap<String, String>()
        val codes = ArrayList<Pair<Db.CodeRow, String>>()
        val since = System.currentTimeMillis() - 30L * 24 * 3600 * 1000
        var read = 0
        var lastTick = 0L
        try {
            ctx.contentResolver.query(
                Telephony.Sms.CONTENT_URI, arrayOf("_id", "address", "body", "date", "type"), null, null, "date DESC"
            )?.use { c ->
                while (c.moveToNext()) {
                    read++
                    val address = c.getString(1) ?: continue
                    val body = c.getString(2) ?: ""
                    val type = c.getInt(4)
                    val key = Sender.key(address)
                    if (!senderAddr.containsKey(key)) senderAddr[key] = address
                    if (type == Telephony.Sms.MESSAGE_TYPE_INBOX) {
                        if (!latestBody.containsKey(key)) latestBody[key] = body
                        val date = c.getLong(3)
                        if (date > since) {
                            CodeDetector.detect(body)?.let { f ->
                                val mins = if (f.stated) f.validMinutes else fallback
                                codes.add(Db.CodeRow(c.getLong(0), address, f.code, f.label, date, date + mins * 60_000L, !f.stated) to key)
                            }
                        }
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastTick > 250) { lastTick = now; onProgress(Progress(read, total, 0, 0, 0, codes.size, false)) }
                }
            }
        } catch (e: Exception) { android.util.Log.e("SMSM", "index", e) }

        // Groups and MMS-only senders come from the conversation list.
        for (conv in store.conversations()) {
            val key = conv.senderKey
            if (!senderAddr.containsKey(key)) { senderAddr[key] = conv.address; latestBody[key] = conv.snippet }
        }

        val auto = HashMap<String, Bucket>()
        for ((key, address) in senderAddr) {
            val isContact = !address.any { it.isLetter() } && address.filter { it.isDigit() }.let { it.length >= 6 && contacts.containsKey(it.takeLast(10)) }
            auto[key] = if (key.startsWith("group:")) Bucket.PEOPLE
            else Sorter.classify(address, latestBody[key] ?: "", isContact, known[key]?.user)
        }
        db.setAutoBatch(auto)
        db.putCodes(codes)
        val merged = db.allSenders()
        var people = 0; var updates = 0; var deals = 0
        // Count messages per bucket for the setup summary.
        val perKey = HashMap<String, Int>()
        try {
            ctx.contentResolver.query(Telephony.Sms.CONTENT_URI, arrayOf("address"), null, null, null)?.use { c ->
                while (c.moveToNext()) { val k = Sender.key(c.getString(0) ?: ""); perKey[k] = (perKey[k] ?: 0) + 1 }
            }
        } catch (_: Exception) {}
        for ((k, n) in perKey) when (merged[k]?.bucket ?: Bucket.UPDATES) {
            Bucket.PEOPLE -> people += n
            Bucket.DEALS -> deals += n
            else -> updates += n
        }
        Prefs(ctx).indexedOnce = true
        onProgress(Progress(read, total, people, updates, deals, codes.size, true))
        Changes.fire()
    }

    companion object {
        /** Bucket for a sender, classifying it now if we have never seen it. */
        fun bucketFor(ctx: Context, address: String, body: String): Bucket {
            val db = Db.get(ctx)
            val key = Sender.key(address)
            val row = db.sender(key)
            if (row?.blocked == true) return Bucket.QUIET
            row?.user?.let { return it }
            row?.auto?.let { a ->
                // Keep earlier verdicts for people; let business senders re-sort on new text.
                if (a == Bucket.PEOPLE || Sender.dltParts(address)?.third != null) return a
            }
            val b = Sorter.classify(address, body, Contacts.nameFor(ctx, address) != null)
            db.setAuto(key, b)
            return b
        }
    }
}
