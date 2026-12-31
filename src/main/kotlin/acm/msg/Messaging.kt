package `in`.acmpro.smsmaster.msg

import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PersistableBundle
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SmsMessage
import android.telephony.TelephonyManager
import android.widget.Toast
import `in`.acmpro.smsmaster.core.Bucket
import `in`.acmpro.smsmaster.core.CodeDetector
import `in`.acmpro.smsmaster.core.Sender
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.data.Changes
import `in`.acmpro.smsmaster.data.Contacts
import `in`.acmpro.smsmaster.data.Db
import `in`.acmpro.smsmaster.data.Derive
import `in`.acmpro.smsmaster.data.Reminders
import `in`.acmpro.smsmaster.data.Indexer
import `in`.acmpro.smsmaster.data.Prefs
import `in`.acmpro.smsmaster.data.SmsStore
import `in`.acmpro.smsmaster.work.Jobs

class SmsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.channels(this)
        Jobs.scheduleAll(this)
        if (Prefs(this).setupDone) Derive.ensure(this)
    }
}

/** Copies codes as sensitive so Android 13+ hides them in the clipboard preview. */
object Clip {
    fun copy(ctx: Context, text: String, label: String = "OTP") {
        val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return
        val clip = ClipData.newPlainText(label, text)
        clip.description.extras = PersistableBundle().apply {
            putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
        }
        try { cm.setPrimaryClip(clip) } catch (_: Exception) {}
    }

    fun copyPlain(ctx: Context, text: String) {
        val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return
        try { cm.setPrimaryClip(ClipData.newPlainText("Message", text)) } catch (_: Exception) {}
    }
}

/** Sending SMS. As the default SMS app we must write sent messages to the SMS store ourselves. */
object Sending {
    fun manager(ctx: Context, subId: Int): SmsManager {
        return if (Build.VERSION.SDK_INT >= 31) {
            val base = ctx.getSystemService(SmsManager::class.java)
            if (subId >= 0) base.createForSubscriptionId(subId) else base
        } else {
            @Suppress("DEPRECATION")
            if (subId >= 0) SmsManager.getSmsManagerForSubscriptionId(subId) else SmsManager.getDefault()
        }
    }

    /** Returns the new message's thread id, or -1. */
    fun send(ctx: Context, address: String, body: String, subId: Int): Long {
        val app = ctx.applicationContext
        val store = SmsStore(app)
        val uri = store.insertOutgoing(address, body, subId) ?: return -1
        val thread = store.threadOf(uri)
        try {
            val sm = manager(app, subId)
            val parts = sm.divideMessage(body)
            val intents = ArrayList<PendingIntent>()
            for (i in parts.indices) {
                val it = Intent(app, SentReceiver::class.java).setAction(SentReceiver.ACTION).setData(uri)
                    .putExtra("part", i).putExtra("parts", parts.size)
                intents.add(PendingIntent.getBroadcast(app, i, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }
            if (parts.size > 1) sm.sendMultipartTextMessage(address, null, parts, intents, null)
            else sm.sendTextMessage(address, null, body, intents[0], null)
        } catch (e: Exception) {
            android.util.Log.e("SMSM", "send", e)
            store.setType(uri, Telephony.Sms.MESSAGE_TYPE_FAILED)
        }
        Changes.fire()
        return thread
    }

    fun retry(ctx: Context, id: Long, address: String, body: String, subId: Int) {
        SmsStore(ctx).deleteSms(listOf(id))
        send(ctx, address, body, subId)
    }
}

class SentReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val uri = intent.data ?: return
        val part = intent.getIntExtra("part", 0)
        val parts = intent.getIntExtra("parts", 1)
        val store = SmsStore(ctx)
        if (resultCode == Activity.RESULT_OK) {
            if (part == parts - 1) store.setType(uri, Telephony.Sms.MESSAGE_TYPE_SENT)
        } else {
            store.setType(uri, Telephony.Sms.MESSAGE_TYPE_FAILED)
            Notifier.sendFailed(ctx, store.threadOf(uri))
        }
        Changes.fire()
    }

    companion object { const val ACTION = "in.acmpro.labs.smsmaster.SENT" }
}

/** Receives new SMS. Only the default SMS app gets SMS_DELIVER, and it must store the message itself. */
class SmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (parts.isEmpty()) return
        val subId = intent.getIntExtra("android.telephony.extra.SUBSCRIPTION_INDEX", intent.getIntExtra("subscription", -1))
        val pending = goAsync()
        val app = ctx.applicationContext
        Bg.run {
            try { Incoming.handle(app, parts, subId) } finally { pending.finish() }
        }
    }
}

object Incoming {
    fun handle(ctx: Context, parts: Array<SmsMessage>, subId: Int) {
        val address = parts[0].displayOriginatingAddress ?: parts[0].originatingAddress ?: return
        val body = parts.joinToString("") { it.displayMessageBody ?: it.messageBody ?: "" }
        val sent = parts[0].timestampMillis
        deliver(ctx, address, body, sent, subId)
    }

    fun deliver(ctx: Context, address: String, body: String, sentAt: Long, subId: Int) {
        val db = Db.get(ctx)
        val prefs = Prefs(ctx)
        val key = Sender.key(address)
        val isContact = Contacts.nameFor(ctx, address) != null
        if (db.sender(key)?.blocked == true) {
            db.putQuiet(address, body, System.currentTimeMillis(), subId, "Blocked sender")
            Changes.fire(); return
        }
        if (!isContact) {
            val low = body.lowercase()
            db.keywords().firstOrNull { low.contains(it) }?.let { kw ->
                db.putQuiet(address, body, System.currentTimeMillis(), subId, "Word: $kw")
                Changes.fire(); return
            }
        }
        val store = SmsStore(ctx)
        val uri = store.insertInbox(address, body, sentAt, subId)
        val id = uri?.lastPathSegment?.toLongOrNull() ?: -1L
        val thread = uri?.let { store.threadOf(it) } ?: -1L
        val bucket = Indexer.bucketFor(ctx, address, body)
        val code = CodeDetector.detect(body)
        if (code != null && id > 0) {
            val now = System.currentTimeMillis()
            val mins = if (code.stated) code.validMinutes else prefs.otpFallbackMins
            db.putCode(Db.CodeRow(id, address, code.code, code.label, now, now + mins * 60_000L, !code.stated), key)
            if (prefs.autoCopy) Clip.copy(ctx, code.code)
        }
        try {
            Derive.one(ctx, id, thread, address, body, sentAt.takeIf { it > 0 } ?: System.currentTimeMillis())
            Reminders.check(ctx)
        } catch (e: Exception) { android.util.Log.e("SMSM", "derive one", e) }
        // A sender flagged as spam (not blocked) lands in the Spam folder with only a quiet notification.
        // OTPs still alert as usual. Blocked senders never get this far and get no notification.
        val flagged = db.sender(key)?.spam == true
        if (flagged && code == null) Notifier.incoming(ctx, thread, id, address, body, Bucket.DEALS, null, subId)
        else Notifier.incoming(ctx, thread, id, address, body, bucket, code, subId)
        Changes.fire()
    }
}

/** Quick reply from the lock screen or call screen ("Respond via message"). */
class HeadlessSmsSendService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == TelephonyManager.ACTION_RESPOND_VIA_MESSAGE) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            val to = intent.data?.schemeSpecificPart?.substringBefore('?')
            if (!text.isNullOrBlank() && !to.isNullOrBlank()) {
                val app = applicationContext
                Bg.run {
                    for (a in to.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }) Sending.send(app, a, text, -1)
                    stopSelf(startId)
                }
                return START_NOT_STICKY
            }
        }
        stopSelf(startId)
        return START_NOT_STICKY
    }
}

/** Notification buttons: Copy OTP, Mark read, Reply. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val app = ctx.applicationContext
        val notifId = intent.getIntExtra("notif", 0)
        when (intent.action) {
            ACTION_COPY -> {
                val code = intent.getStringExtra("code") ?: return
                Clip.copy(app, code)
                if (Build.VERSION.SDK_INT < 33) Toast.makeText(app, "OTP copied", Toast.LENGTH_SHORT).show()
                Notifier.cancel(app, notifId)
            }
            ACTION_READ -> {
                val thread = intent.getLongExtra("thread", -1)
                val pending = goAsync()
                Bg.run { try { if (thread > 0) SmsStore(app).markThreadRead(thread); Notifier.cancel(app, notifId); Changes.fire() } finally { pending.finish() } }
            }
            ACTION_REPLY -> {
                val text = android.app.RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Notifier.KEY_REPLY)?.toString()
                val address = intent.getStringExtra("address")
                val sub = intent.getIntExtra("sub", -1)
                val thread = intent.getLongExtra("thread", -1)
                if (text.isNullOrBlank() || address.isNullOrBlank()) return
                val pending = goAsync()
                Bg.run {
                    try {
                        Sending.send(app, address, text, sub)
                        if (thread > 0) SmsStore(app).markThreadRead(thread)
                        Notifier.cancel(app, notifId)
                    } finally { pending.finish() }
                }
            }
        }
    }

    companion object {
        const val ACTION_COPY = "in.acmpro.labs.smsmaster.COPY"
        const val ACTION_READ = "in.acmpro.labs.smsmaster.READ"
        const val ACTION_REPLY = "in.acmpro.labs.smsmaster.REPLY"
    }
}

/** Helper so screens can tell whether a thread can take replies. */
fun canReplyTo(address: String, isGroup: Boolean): Boolean = !isGroup && address.isNotBlank() && !Sender.isBusiness(address)

fun smsUri(address: String): Uri = Uri.fromParts("smsto", address, null)

@Suppress("unused") private val keepBucket = Bucket.PEOPLE
