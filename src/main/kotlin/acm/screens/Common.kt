package `in`.acmpro.smsmaster.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.text.format.DateFormat
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.core.Bucket
import `in`.acmpro.smsmaster.core.Topic
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.ui.Ui
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object Fmt {
    private fun startOfDay(t: Long): Long = Calendar.getInstance().apply {
        timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun clock(ctx: Context, t: Long): String =
        SimpleDateFormat(if (DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm a", Locale.getDefault()).format(Date(t))

    /** List time: 10:42 AM, Yesterday, Tue, 3 Dec, 3 Dec 2025 */
    fun short(ctx: Context, t: Long): String {
        val today = startOfDay(System.currentTimeMillis())
        val day = 86_400_000L
        return when {
            t >= today -> clock(ctx, t)
            t >= today - day -> "Yesterday"
            t >= today - 6 * day -> SimpleDateFormat("EEE", Locale.getDefault()).format(Date(t))
            sameYear(t) -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(t))
            else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(t))
        }
    }

    /** Header between days in a conversation. */
    fun day(t: Long): String {
        val today = startOfDay(System.currentTimeMillis())
        val day = 86_400_000L
        return when {
            t >= today -> "Today"
            t >= today - day -> "Yesterday"
            sameYear(t) -> SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date(t))
            else -> SimpleDateFormat("d MMMM yyyy", Locale.getDefault()).format(Date(t))
        }
    }

    fun sameDay(a: Long, b: Long) = startOfDay(a) == startOfDay(b)
    private fun sameYear(t: Long) = Calendar.getInstance().get(Calendar.YEAR) == Calendar.getInstance().apply { timeInMillis = t }.get(Calendar.YEAR)

    fun ago(t: Long): String {
        if (t <= 0) return "never"
        val m = (System.currentTimeMillis() - t) / 60_000
        return when {
            m < 1 -> "just now"
            m < 60 -> "$m min ago"
            m < 24 * 60 -> "${m / 60} h ago"
            m < 48 * 60 -> "yesterday"
            else -> "${m / (24 * 60)} days ago"
        }
    }

    fun size(b: Long): String = when {
        b >= 1_048_576 -> String.format(Locale.US, "%.1f MB", b / 1_048_576.0)
        b >= 1024 -> "${b / 1024} KB"
        else -> "$b B"
    }
}

/** Icon and colour for a message tile, following the mock's flat tiles. */
object Look {
    fun icon(k: Topic.Kind): Int = when (k) {
        Topic.Kind.BANK -> R.drawable.ic_bank
        Topic.Kind.CARD -> R.drawable.ic_card
        Topic.Kind.BILL -> R.drawable.ic_bolt
        Topic.Kind.TRAVEL -> R.drawable.ic_plane
        Topic.Kind.DEAL -> R.drawable.ic_tag
        Topic.Kind.PARCEL -> R.drawable.ic_box
        Topic.Kind.CODE -> R.drawable.ic_lock
        Topic.Kind.PHONE -> R.drawable.ic_phone
        Topic.Kind.CHAT -> R.drawable.ic_chat
    }

    fun color(k: Topic.Kind): Int = when (k) {
        Topic.Kind.BANK -> 0xFF0E9F77.toInt()
        Topic.Kind.CARD -> 0xFF1F84E0.toInt()
        Topic.Kind.BILL -> 0xFFEA7A1A.toInt()
        Topic.Kind.TRAVEL -> 0xFF1F84E0.toInt()
        Topic.Kind.DEAL -> 0xFFD9467A.toInt()
        Topic.Kind.PARCEL -> 0xFFEA7A1A.toInt()
        Topic.Kind.CODE -> 0xFF4F46E5.toInt()
        Topic.Kind.PHONE -> 0xFF8B5CF6.toInt()
        Topic.Kind.CHAT -> 0xFF5E6475.toInt()
    }

    fun bucketLabel(b: Bucket): String = when (b) {
        Bucket.PEOPLE -> "Personal"; Bucket.UPDATES -> "Updates"; Bucket.DEALS -> "Offers"; Bucket.QUIET -> "Spam"
    }
}

/** Standard header: back arrow (optional), title, trailing icons. */
fun MainActivity.header(title: String, back: Boolean, vararg actions: View): LinearLayout {
    val r = ui.row(2, if (back) 4 else 20, 6)
    r.minimumHeight = ui.dp(60)
    if (back) r.addView(ui.iconButton(R.drawable.ic_back, "Back") { pop() })
    r.addView(ui.text(title, if (back) 20 else 28, 800, ui.p.text, 1).apply { if (back) setPadding(ui.dp(4), 0, 0, 0) }, ui.lp(0, ui.wrap(), 1f))
    for (a in actions) r.addView(a)
    if (!back && actions.isNotEmpty()) r.setPadding(ui.dp(20), ui.dp(6), ui.dp(8), ui.dp(6))
    return r
}

/**
 * The eye button on Money and OTP: numbers start hidden every time, and one tap shows them all.
 * Crossed-out eye = hidden (tap to show); open eye = shown (tap to hide).
 */
class EyeToggle(private val a: MainActivity, what: String, private val onChange: (Boolean) -> Unit) {
    var shown = false
        private set
    private val label = what
    val button: android.widget.FrameLayout = a.ui.iconButton(R.drawable.ic_eye_off, "Show $what") { set(!shown) }

    fun set(v: Boolean) {
        val changed = v != shown
        shown = v
        (button.getChildAt(0) as ImageView).setImageResource(if (v) R.drawable.ic_eye else R.drawable.ic_eye_off)
        (button.getChildAt(0) as ImageView).setColorFilter(if (v) a.ui.p.accent else a.ui.p.text)
        button.contentDescription = if (v) "Hide $label" else "Show $label"
        if (changed) onChange(v)
    }
}

/** A page: header on top, scrolling column below. Returns (root, column). */
fun MainActivity.page(header: View): Pair<LinearLayout, LinearLayout> {
    val root = ui.col()
    root.addView(header)
    val body = ui.col(14, 16, 8)
    val sv = ScrollView(this).apply { isFillViewport = true; clipToPadding = false; addView(body) }
    root.addView(sv, ui.lp(ui.match(), 0, 1f))
    return root to body
}

fun Ui.center(v: View): View { (v.layoutParams as? LinearLayout.LayoutParams)?.gravity = Gravity.CENTER_HORIZONTAL; return v }

/** Picture-message thumbnails, decoded off the main thread at a modest size. */
object Images {
    private val cache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun load(ctx: Context, uri: Uri, into: ImageView, maxPx: Int) {
        val key = uri.toString()
        into.tag = key
        cache.get(key)?.let { into.setImageBitmap(it); return }
        into.setImageDrawable(null)
        val app = ctx.applicationContext
        Bg.run {
            val bmp = decode(app, uri, maxPx)
            if (bmp != null) cache.put(key, bmp)
            Bg.ui { if (into.tag == key && bmp != null) into.setImageBitmap(bmp) }
        }
    }

    private fun decode(ctx: Context, uri: Uri, maxPx: Int): Bitmap? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1
        while (o.outWidth / (s * 2) >= maxPx || o.outHeight / (s * 2) >= maxPx) s *= 2
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }
    } catch (_: Exception) { null }
}
