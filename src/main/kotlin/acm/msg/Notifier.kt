package `in`.acmpro.smsmaster.msg

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.core.Bucket
import `in`.acmpro.smsmaster.core.CodeDetector
import `in`.acmpro.smsmaster.core.FoundCode
import `in`.acmpro.smsmaster.core.Sender
import `in`.acmpro.smsmaster.data.Contacts
import `in`.acmpro.smsmaster.data.Prefs
import `in`.acmpro.smsmaster.ui.Palette

object Notifier {
    const val CH_PEOPLE = "people"
    const val CH_UPDATES = "updates"
    const val CH_DEALS = "deals"
    const val CH_CODES = "codes"
    const val CH_SYSTEM = "system"
    const val CH_REMIND = "reminders"
    const val KEY_REPLY = "reply"

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(listOf(
            NotificationChannel(CH_PEOPLE, "People", NotificationManager.IMPORTANCE_HIGH).apply { description = "Messages from people" },
            NotificationChannel(CH_UPDATES, "Updates", NotificationManager.IMPORTANCE_LOW).apply { description = "Bank, bills, travel and other updates" },
            NotificationChannel(CH_DEALS, "Deals", NotificationManager.IMPORTANCE_MIN).apply { description = "Offers and promotions" },
            NotificationChannel(CH_CODES, "OTP", NotificationManager.IMPORTANCE_HIGH).apply { description = "OTPs, shown in large type once the phone is unlocked" },
            NotificationChannel(CH_REMIND, "Reminders", NotificationManager.IMPORTANCE_LOW).apply { description = "Quiet reminders a day or two before a bill or card is due" },
            NotificationChannel(CH_SYSTEM, "App status", NotificationManager.IMPORTANCE_LOW).apply { description = "Backup and sending problems" },
        ))
    }

    fun allowed(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun nm(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)

    fun cancel(ctx: Context, id: Int) { nm(ctx).cancel(id) }

    fun openThread(ctx: Context, thread: Long, req: Int): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).setAction("open.thread").putExtra("thread", thread)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(ctx, req, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun action(ctx: Context, act: String, req: Int, fill: Intent.() -> Unit, mutable: Boolean = false): PendingIntent {
        val i = Intent(ctx, ActionReceiver::class.java).setAction(act).apply(fill)
        val flag = if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(ctx, req, i, flag or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun incoming(ctx: Context, thread: Long, smsId: Long, address: String, body: String, bucket: Bucket, code: FoundCode?, subId: Int) {
        val prefs = Prefs(ctx)
        if (code != null) {
            when (prefs.codeAlert) {
                "popup" -> if (Settings.canDrawOverlays(ctx) && !locked(ctx)) {
                    Bg2.ui { CodeOverlay.show(ctx, display(ctx, address), code) }
                    return
                } else { codeNotification(ctx, thread, address, code); return }
                "notif" -> { codeNotification(ctx, thread, address, code); return }
            }
        }
        if (!allowed(ctx)) return
        val name = display(ctx, address)
        val id = notifId(thread)
        val channel = when (bucket) { Bucket.PEOPLE -> CH_PEOPLE; Bucket.DEALS -> CH_DEALS; else -> CH_UPDATES }
        val shown = if (prefs.hidePreviews) "New message" else body
        val b = Notification.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(Palette.notifColor(ctx))
            .setContentTitle(name)
            .setContentText(shown)
            .setStyle(Notification.BigTextStyle().bigText(shown))
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setContentIntent(openThread(ctx, thread, id))
            .setVisibility(if (prefs.hidePreviews) Notification.VISIBILITY_PRIVATE else Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(Notification.Builder(ctx, channel).setSmallIcon(R.drawable.ic_notif).setColor(Palette.notifColor(ctx))
                .setContentTitle("SMS Master").setContentText("New message").build())
        // A risky link is flagged in the notification too, so you know before you open the message.
        try {
            val r = `in`.acmpro.smsmaster.core.LinkCheck.worst(body, `in`.acmpro.smsmaster.core.LinkCheck.From(address, Contacts.nameFor(ctx, address) != null))
            when (r?.level) {
                `in`.acmpro.smsmaster.core.LinkCheck.Level.DANGER -> b.setSubText("Suspicious link")
                `in`.acmpro.smsmaster.core.LinkCheck.Level.CAUTION -> b.setSubText("Check the link first")
                else -> {}
            }
        } catch (_: Exception) {}
        b.addAction(Notification.Action.Builder(null, "Mark read", action(ctx, ActionReceiver.ACTION_READ, id * 10 + 1, { putExtra("thread", thread); putExtra("notif", id) })).build())
        if (bucket == Bucket.PEOPLE && !Sender.isBusiness(address)) {
            val ri = RemoteInput.Builder(KEY_REPLY).setLabel("Reply").build()
            val pi = action(ctx, ActionReceiver.ACTION_REPLY, id * 10 + 2, {
                putExtra("thread", thread); putExtra("notif", id); putExtra("address", address); putExtra("sub", subId)
            }, mutable = true)
            b.addAction(Notification.Action.Builder(null, "Reply", pi).addRemoteInput(ri).setAllowGeneratedReplies(true).build())
        }
        try { nm(ctx).notify(id, b.build()) } catch (_: SecurityException) {}
    }

    /**
     * OTP notification. The OTP is in large type in the expanded view, which Android shows only
     * on an unlocked phone. With "Keep OTP private" on (the default) the lock screen shows
     * "OTP received" and the heads-up preview shows the OTP masked.
     */
    fun codeNotification(ctx: Context, thread: Long, address: String, code: FoundCode) {
        if (!allowed(ctx)) return
        val prefs = Prefs(ctx)
        val id = CODE_ID
        val name = display(ctx, address)
        val big = CodeDetector.pretty(code.code)
        val shown = if (prefs.otpPrivate) CodeDetector.masked(code.code) else big
        val note = "${code.label}. Valid for ${code.validMinutes} min."
        val expanded = android.widget.RemoteViews(ctx.packageName, R.layout.notif_otp_big).apply {
            setTextViewText(R.id.otp_from, "OTP from $name")
            setTextViewText(R.id.otp_code, big)
            setTextViewText(R.id.otp_note, note)
        }
        val b = Notification.Builder(ctx, CH_CODES)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(Palette.notifColor(ctx))
            .setContentTitle("$shown  ·  OTP from $name")
            .setContentText(if (prefs.otpPrivate) "Swipe down to see it, or tap Copy OTP." else note)
            .setStyle(Notification.DecoratedCustomViewStyle())
            .setCustomBigContentView(expanded)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setTimeoutAfter(code.validMinutes * 60_000L)
            .setContentIntent(openThread(ctx, thread, id))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(Notification.Builder(ctx, CH_CODES).setSmallIcon(R.drawable.ic_notif).setColor(Palette.notifColor(ctx))
                .setContentTitle("OTP received").setContentText("Unlock to see it").build())
            .addAction(Notification.Action.Builder(null, "Copy OTP", action(ctx, ActionReceiver.ACTION_COPY, 77001, { putExtra("code", code.code); putExtra("notif", id) })).build())
        try { nm(ctx).notify(id, b.build()) } catch (_: SecurityException) {}
    }

    /** A quiet reminder: low importance, no sound, no pop-up. */
    fun reminder(ctx: Context, id: Int, title: String, text: String, action: String) {
        if (!allowed(ctx)) return
        val i = Intent(ctx, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(ctx, id, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = Notification.Builder(ctx, CH_REMIND).setSmallIcon(R.drawable.ic_notif).setColor(Palette.notifColor(ctx))
            .setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true).setOnlyAlertOnce(true).setContentIntent(pi)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(Notification.Builder(ctx, CH_REMIND).setSmallIcon(R.drawable.ic_notif).setContentTitle("Payment reminder").build())
        try { nm(ctx).notify(id, b.build()) } catch (_: SecurityException) {}
    }

    fun sendFailed(ctx: Context, thread: Long) {
        if (!allowed(ctx)) return
        val b = Notification.Builder(ctx, CH_SYSTEM)
            .setSmallIcon(R.drawable.ic_notif).setColor(Palette.notifColor(ctx))
            .setContentTitle("Message not sent")
            .setContentText("Open the conversation to try again.")
            .setAutoCancel(true)
            .setContentIntent(openThread(ctx, thread, 88000 + (thread % 1000).toInt()))
        try { nm(ctx).notify(88000 + (thread % 1000).toInt(), b.build()) } catch (_: SecurityException) {}
    }

    fun system(ctx: Context, id: Int, title: String, text: String) {
        if (!allowed(ctx)) return
        val pi = PendingIntent.getActivity(ctx, id, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val b = Notification.Builder(ctx, CH_SYSTEM).setSmallIcon(R.drawable.ic_notif).setColor(Palette.notifColor(ctx))
            .setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true).setContentIntent(pi)
        try { nm(ctx).notify(id, b.build()) } catch (_: SecurityException) {}
    }

    private fun locked(ctx: Context): Boolean =
        ctx.getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == true

    fun clearThread(ctx: Context, thread: Long) = cancel(ctx, notifId(thread))

    fun display(ctx: Context, address: String): String = Contacts.nameFor(ctx, address) ?: Sender.displayName(address)

    private fun notifId(thread: Long): Int = 1000 + (thread % 50000).toInt()
    const val CODE_ID = 77000
}

/** Main-thread helper that doesn't depend on the data package's pool. */
object Bg2 {
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    fun ui(task: () -> Unit) { main.post(task) }
}
