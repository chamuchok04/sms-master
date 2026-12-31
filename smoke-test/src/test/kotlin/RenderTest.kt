import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import `in`.acmpro.smsmaster.ui.Palette
import `in`.acmpro.smsmaster.ui.Splash
import `in`.acmpro.smsmaster.ui.Theme
import `in`.acmpro.smsmaster.ui.Ui
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws the splash (and a dark background) to PNGs with real fonts, to look at without a phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.SQLiteMode(org.robolectric.annotation.SQLiteMode.Mode.LEGACY)
class RenderTest {
    private val out = File(System.getProperty("render.dir") ?: "/tmp/render").apply { mkdirs() }

    private fun snap(v: View, w: Int, h: Int, name: String) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try { v.draw(Canvas(b)) } catch (e: Throwable) { println("DRAWFAIL $name: $e"); e.printStackTrace(System.out) }
        println("PIX $name " + Integer.toHexString(b.getPixel(w / 2, h / 4)))
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun splashAt(dark: Boolean, theme: Theme, ms: Long, name: String, large: Boolean = false) {
        val a = Robolectric.buildActivity(Activity::class.java).setup().get()
        // Final, still frame: with animations off the splash draws its settled state.
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", java.lang.Float.TYPE).invoke(null, 0f)
        val ui = Ui(a, Palette(dark, theme, large))
        val host = FrameLayout(a)
        a.setContentView(host)
        val s = Splash(a, ui)
        s.show(host)
        val end = android.os.SystemClock.uptimeMillis() + ms
        while (android.os.SystemClock.uptimeMillis() < end) {
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(16))
            shadowOf(Looper.getMainLooper()).idle()
        }
        println("STATE $name showing=${s.isShowing} parent=${s.view.parent != null} alpha=${s.view.alpha} vis=${s.view.visibility} kids=${host.childCount}")
        val dm = a.resources.displayMetrics
        snap(host, dm.widthPixels, dm.heightPixels, name)
        // report where the name sits
        fun find(v: View): android.widget.TextView? { if (v is android.widget.TextView) return v; if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }; return null }
        val t = find(s.view)!!
        org.junit.Assert.assertEquals("name on one line", 1, t.lineCount)
        println("RENDER $name: name w=${t.width} h=${t.height} lines=${t.lineCount} text='${t.text}' layoutW=${t.layout?.width} screenW=${dm.widthPixels}")
    }

    @Test fun splash() {
                splashAt(false, Theme.OCEAN, 100, "splash-light")
        splashAt(true, Theme.OCEAN, 100, "splash-dark")
        splashAt(true, Theme.ROYAL, 100, "splash-dark-royal"); splashAt(false, Theme.SUNSET, 100, "splash-light-sunset")
        splashAt(false, Theme.CONTRAST, 100, "splash-large", large = true)
    }

    @Test fun darkBackground() {
        val a = Robolectric.buildActivity(Activity::class.java).setup().get()
        val dm = a.resources.displayMetrics
        for (t in listOf(Theme.OCEAN, Theme.ROYAL, Theme.FOREST)) {
            val v = View(a).apply { background = Palette(true, t).background() }
            snap(v, dm.widthPixels, dm.heightPixels, "bg-dark-${t.key}")
        }
        val v = View(a).apply { background = Palette(false, Theme.OCEAN).background() }
        snap(v, dm.widthPixels, dm.heightPixels, "bg-light-ocean")
        // 0.7 launcher icon from the app's own resources: gradient background, envelope foreground, monochrome layer.
        val icon = a.resources.getDrawable(`in`.acmpro.smsmaster.R.mipmap.ic_launcher, a.theme) as android.graphics.drawable.AdaptiveIconDrawable
        org.junit.Assert.assertNotNull("monochrome layer", icon.monochrome)
        for ((name, d) in listOf("icon-full" to icon, "icon-foreground" to icon.foreground, "icon-mono" to icon.monochrome!!)) {
            val iv = android.widget.ImageView(a).apply { setImageDrawable(d); setBackgroundColor(android.graphics.Color.WHITE) }
            snap(iv, 432, 432, "v07-$name")
        }
    }

    // The inbox render (dark and light) is part of screensV05: the app keeps one database per run,
    // so only one test in this class can start the real app.

    /** v0.5 screens: a sender's page, Money with amounts hidden, Plans filters, the OTP tab. Light and dark. */
    @Test fun screensV06() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        Robolectric.setupContentProvider(FakeTelephony::class.java, "sms")
        Robolectric.setupContentProvider(FakeTelephony::class.java, "mms")
        Robolectric.setupContentProvider(FakeTelephony::class.java, "mms-sms")
        shadowOf(app).grantPermissions(android.Manifest.permission.READ_SMS, android.Manifest.permission.RECEIVE_SMS, android.Manifest.permission.SEND_SMS, android.Manifest.permission.READ_CONTACTS)
        org.robolectric.shadows.ShadowTelephony.ShadowSms.setDefaultSmsPackage(app.packageName)
        val now = System.currentTimeMillis()
        fun put(addr: String, body: String, ago: Long, type: Int = 1, read: Int = 1) {
            app.contentResolver.insert(android.provider.Telephony.Sms.CONTENT_URI, android.content.ContentValues().apply {
                put("address", addr); put("body", body); put("date", now - ago); put("date_sent", now - ago); put("type", type); put("read", read)
            })
        }
        put("AX-HDFCBK", "Rs 2,499.00 debited from a/c XX1234 on 17-12-26 to AMAZON. Avl bal Rs 10,000.", 3_600_000)
        put("VM-HDFCBK", "INR 15,000.00 credited to a/c XX1234 on 18-12-26 by NEFT. Avl bal Rs 22,501.00", 1_800_000, read = 0)
        put("AX-HDFCBK", "Your HDFC Bank Credit Card XX9876 statement: Total due Rs 18,240.00, min due Rs 920.00, due on 05-Jan-27.", 90_000_000)
        put("JD-HDFCBK", "482913 is your OTP for txn of Rs 1,250.00 at SWIGGY. Valid 5 mins. Do not share.", 95_000_000)
        put("+919876543210", "Reaching in 10 minutes, see you at the gate", 600_000, read = 0)
        put("BZ-JIOINF", "Your Jio bill of Rs 399 is due on 28-Dec-2026. Pay now to avoid late fee.", 86_400_000)
        put("AD-IRCTCI", "PNR:4521236789,TRN:12951,DOJ:28-12-26,SL,MMCT-NDLS,Dep:17:00, S5 32, Booked", 7_200_000)
        put("JD-DELHVY", "Your order OD1234567 from Myntra is out for delivery today.", 5_000_000)
        put("VM-BMSHOW", "Booking confirmed! Your tickets for Avatar on 27-Dec-26 at PVR, Booking ID WXYZ12345", 4_000_000)
        put("VM-SBIINB", "Dear Customer, the available balance in your A/c XX5678 is Rs.5,43,210.00 as on 22-12-2026.", 2 * 86_400_000L)
        put("AD-ICICIT", "Acct XX901 debited with INR 1,200.00 on 03-Dec-26 for BESCOM. AvlBal:INR 8,450.75", 21 * 86_400_000L)
        put("+919812345678", "Your HDFC account will be blocked today. Update KYC now: http://hdfc-kyc-update.xyz/login", 300_000, read = 0)
        // 0.8: spends for the Spending chart and Top payees.
        put("AX-HDFCBK", "Sent Rs.450.00\nFrom HDFC Bank A/C *1234\nTo SWIGGY\nOn 27/12/26\nRef 634512345678", 4_000_000)
        put("AX-HDFCBK", "Rs 1,860.00 spent on HDFC Bank Credit Card xx1111 at ZOMATO on 2026-12-26:20:11:05. Avl Lmt: Rs 88,800.", 30_000_000)
        put("AD-ICICIT", "INR 2,000.00 spent using ICICI Bank Card XX4321 on 24-Dec-26 on INDIAN OIL PETROL PUMP. Avl Limit: INR 98,000.00", 80_000_000)
        put("VM-SBIINB", "Dear UPI user A/C X5678 debited by 780.0 on date 23Dec26 trf to UBER INDIA Refno 634512345671. If not u? call 1800111109. -SBI", 100_000_000)
        put("VM-SBIINB", "Rs 3,000.00 debited from A/c XX5678 by IMPS to RAJESH SHARMA. Ref 634512345670.", 120_000_000)
        put("AX-HDFCBK", "Rs.18,450.00 debited from a/c **1234 on 20-12-26 to VPA cred.club@axisb (UPI Ref No 634512345679).", 150_000_000)
        val pr = `in`.acmpro.smsmaster.data.Prefs(app)
        pr.setupDone = true; pr.groupBySender = true
        `in`.acmpro.smsmaster.data.Indexer(app).run { }
        `in`.acmpro.smsmaster.data.Derive.all(app)
        pr.indexedOnce = true
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", java.lang.Float.TYPE).invoke(null, 0f)
        val dm = app.resources.displayMetrics
        for (mode in listOf("light", "dark")) {
            pr.theme = mode
            val c = Robolectric.buildActivity(`in`.acmpro.smsmaster.MainActivity::class.java).setup()
            val a = c.get()
            fun idle() = repeat(30) { Thread.sleep(30); shadowOf(Looper.getMainLooper()).idle() }
            idle()
            snap(a.window.decorView, dm.widthPixels, dm.heightPixels, "v05-inbox-$mode")
            val row = `in`.acmpro.smsmaster.screens.Inbox.group(`in`.acmpro.smsmaster.screens.Inbox.load(a)).first { it.name.contains("HDFC") }
            a.push(`in`.acmpro.smsmaster.screens.SenderScreen(a, row.name, row.threads.map { it.conv.threadId }, row.person, row.kind, row.key)); idle()
            snap(a.window.decorView, dm.widthPixels, dm.heightPixels, "v05-sender-$mode")
            a.pop(); idle()
            a.showTab(1); idle(); snap(a.window.decorView, dm.widthPixels, dm.heightPixels, "v06-money-hidden-$mode")
            fun desc(v: View, d: String): View? { if (v.contentDescription?.toString() == d) return v; if (v is ViewGroup) for (i in 0 until v.childCount) desc(v.getChildAt(i), d)?.let { return it }; return null }
            desc(a.window.decorView, "Show amounts")?.performClick(); idle()
            snap(a.window.decorView, dm.widthPixels, dm.heightPixels, "v06-money-shown-$mode")
            fun full(name: String) {
                fun sv(v: View): android.widget.ScrollView? { if (v is android.widget.ScrollView) return v; if (v is ViewGroup) for (i in 0 until v.childCount) sv(v.getChildAt(i))?.let { return it }; return null }
                val content = sv(a.window.decorView)!!.getChildAt(0)
                content.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                content.layout(0, 0, content.measuredWidth, content.measuredHeight)
                val bg = android.graphics.Bitmap.createBitmap(content.measuredWidth, content.measuredHeight, android.graphics.Bitmap.Config.ARGB_8888)
                val cv = android.graphics.Canvas(bg); a.window.decorView.background?.let { it.setBounds(0, 0, bg.width, bg.height); it.draw(cv) }
                content.draw(cv)
                File(out, "$name.png").outputStream().use { bg.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            }
            full("v08-money-full-$mode")
            a.showTab(0); idle()
            val scam = `in`.acmpro.smsmaster.data.SmsStore(a).conversations().first { it.addresses.any { ad -> ad.contains("9812345678") } }.threadId
            a.push(`in`.acmpro.smsmaster.screens.ThreadScreen(a, scam)); idle()
            snap(a.window.decorView, dm.widthPixels, dm.heightPixels, "v06-scam-thread-$mode")
            val r = `in`.acmpro.smsmaster.core.LinkCheck.check("http://hdfc-kyc-update.xyz/login", "Your HDFC account will be blocked today. Update KYC now", `in`.acmpro.smsmaster.core.LinkCheck.From("+919812345678", false))
            `in`.acmpro.smsmaster.screens.LinkGuard.sheet(a, r, r.link); idle()
            val dlg = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()!!
            val dv = dlg.window!!.decorView
            val w = (dm.widthPixels * 0.92).toInt()
            dv.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            snap(dv, w, dv.measuredHeight, "v06-link-warning-$mode")
            dlg.dismiss(); a.pop(); idle()
            a.push(`in`.acmpro.smsmaster.screens.SettingsScreen(a)); idle()
            val sv = (a.window.decorView as ViewGroup)
            fun scroll(v: View) { if (v is android.widget.ScrollView) v.scrollTo(0, 100000) else if (v is ViewGroup) for (i in 0 until v.childCount) scroll(v.getChildAt(i)) }
            scroll(sv); idle()
            snap(a.window.decorView, dm.widthPixels, dm.heightPixels, "v06-settings-end-$mode")
            full("v08-settings-full-$mode")
            a.pop(); idle()
            c.pause().stop().destroy()
        }
    }
}
