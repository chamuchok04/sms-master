import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.core.Tag
import `in`.acmpro.smsmaster.data.Prefs
import `in`.acmpro.smsmaster.screens.FilterRun
import `in`.acmpro.smsmaster.screens.MsgFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * SMS Master 1.0 end-to-end run in a simulated Android 16, with fictional messages. Checks the spec's
 * acceptance points that can run without a phone, and draws every main screen to PNG for review.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.SQLiteMode(org.robolectric.annotation.SQLiteMode.Mode.LEGACY)
class V1Test {
    private val out = File(System.getProperty("render.dir") ?: "/tmp/render").apply { mkdirs() }

    private fun snap(v: View, name: String) {
        val dm = v.resources.displayMetrics
        val w = dm.widthPixels; val h = dm.heightPixels
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try { v.draw(Canvas(b)) } catch (e: Throwable) { println("DRAWFAIL $name: $e") }
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun texts(v: View, acc: MutableList<String> = ArrayList()): List<String> {
        if (v.visibility != View.VISIBLE) return acc
        if (v is TextView) acc.add(v.text.toString())
        if (v is ViewGroup) for (i in 0 until v.childCount) texts(v.getChildAt(i), acc)
        return acc
    }
    private fun byDesc(v: View, d: String): View? {
        if (v.contentDescription?.toString() == d && v.visibility == View.VISIBLE) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) byDesc(v.getChildAt(i), d)?.let { return it }
        return null
    }
    private fun byText(v: View, t: String): View? {
        if (v is TextView && (v.text.toString() == t || v.text.toString().startsWith("$t  ")) && v.visibility == View.VISIBLE) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) byText(v.getChildAt(i), t)?.let { return it }
        return null
    }
    private fun idle() = repeat(25) { Thread.sleep(25); shadowOf(Looper.getMainLooper()).idle() }

    @Test fun v1() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        Robolectric.setupContentProvider(FakeTelephony::class.java, "sms")
        Robolectric.setupContentProvider(FakeTelephony::class.java, "mms")
        Robolectric.setupContentProvider(FakeTelephony::class.java, "mms-sms")
        shadowOf(app).grantPermissions(android.Manifest.permission.READ_SMS, android.Manifest.permission.RECEIVE_SMS, android.Manifest.permission.SEND_SMS, android.Manifest.permission.READ_CONTACTS)
        org.robolectric.shadows.ShadowTelephony.ShadowSms.setDefaultSmsPackage(app.packageName)
        val now = System.currentTimeMillis()
        fun put(addr: String, body: String, ago: Long, read: Int = 1) {
            app.contentResolver.insert(android.provider.Telephony.Sms.CONTENT_URI, android.content.ContentValues().apply {
                put("address", addr); put("body", body); put("date", now - ago); put("date_sent", now - ago); put("type", 1); put("read", read)
            })
        }
        val H = 3_600_000L; val D = 24 * H
        put("VM-HDFCBK-S", "Rs. 2,450 debited from A/c XX4821 via UPI to Reliance Retail. Ref 634512345678.", 1 * H)
        put("+919800000001", "Reached home. Will call you later.", 90 * 60_000L, read = 0)
        put("AD-ICICIB-S", "INR 25,000.00 credited to A/c XX6729 via NEFT on 31-12-26.", 2 * H)
        put("JM-AMAZON-T", "Your order 405-1234567 is out for delivery today. Delivery code 4821.", 3 * H)
        put("VM-SBIINB-S", "A/c XX3412 debited by INR 1,200 on 30-12-26 towards electricity. Ref 634512345670.", 20 * H)
        put("BZ-HDFCBK-S", "Your HDFC Bank Credit Card XX4100 statement: Total due Rs 12,450.00, min due Rs 620.00, due on 05-Jan-27.", 22 * H)
        put("AD-INDIGO-T", "Your flight 6E 345 Mumbai to Bengaluru is confirmed for 08-Jan-27, 08:30. PNR X7K2P9.", 23 * H)
        put("VM-MYNTRA-P", "Explore year-end offers and save up to 70% on your favourite brands. T&C apply.", 24 * H)
        put("VM-HDFCBK-S", "Refund of INR 299 has been credited to your card XX4100.", 2 * D)
        put("AD-MSEDCL-S", "Your electricity bill of INR 1,840 is due on 01-01-2027. Pay now to avoid late fee.", 4 * D)
        put("VM-HDFCBK-S", "Your UPI transaction of Rs 500 to SWIGGY has failed. Any amount debited will be reversed.", 3 * D)
        // OTPs: one with a stated validity, one without (estimated).
        put("VM-HDFCBK-S", "842691 is your verification code, valid for 5 minutes. Do not share this code.", 60_000L, read = 0)
        put("AX-ICICIB-S", "Use 391728 as your login OTP for ICICI Bank. Do not share it with anyone.", 30_000L, read = 0)

        val pr = Prefs(app)
        pr.setupDone = true; pr.groupBySender = true
        `in`.acmpro.smsmaster.data.Indexer(app).run { }
        `in`.acmpro.smsmaster.data.Derive.all(app)
        pr.indexedOnce = true
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", java.lang.Float.TYPE).invoke(null, 0f)

        // AC-02: codes are saved with a deadline from receipt; no-validity code is marked estimated with the 5-minute fallback.
        val codes = `in`.acmpro.smsmaster.data.Db.get(app).codes(10)
        val hd = codes.first { it.code == "842691" }; val ic = codes.first { it.code == "391728" }
        assertEquals(5 * 60_000L, hd.validUntil - hd.date); assertFalse(hd.estimated)
        assertEquals(5 * 60_000L, ic.validUntil - ic.date); assertTrue(ic.estimated)
        println("CHECK otp deadlines from receipt: ok")

        for (mode in listOf("light", "dark", "amoled")) {
            pr.theme = mode
            val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
            idle()
            val root = a.window.decorView
            snap(root, "inbox-$mode")
            if (mode == "light") {
                val t = texts(root)
                // Header, OTP card, chips, tabs
                assertTrue(t.contains("Messages")); assertTrue(t.contains("Active OTP"))
                for (c in listOf("All", "Personal", "Transactions", "Bills", "Travel", "Deliveries", "OTP", "Offers", "Spam", "Starred", "Archived"))
                    assertTrue("chip $c", t.any { it == c || it.startsWith("$c  ") })
                for (tab in listOf("Inbox", "Finance", "Reminders", "Settings")) assertTrue("tab $tab", t.contains(tab))
                // Masked by default; two live codes, newest first (ICICI)
                assertNotNull(byDesc(root, "Code hidden")); assertTrue(t.any { it.startsWith("1 / 2") })
                assertTrue(t.any { it.contains("ICICI") && it.contains("\u2022") })
                assertTrue(t.contains("Estimated validity"))
                println("CHECK inbox header, chips, tabs, OTP card masked: ok")
                // Reveal with the eye; the code shows
                byDesc(root, "Show OTP")!!.performClick(); idle()
                assertNotNull(byDesc(root, "Code 3 9 1 7 2 8"))
                snap(root, "inbox-otp-revealed")
                // Switch to the second code: masked again, stated validity
                byDesc(root, "Next code, 1 of 2")!!.performClick(); idle()
                assertNotNull(byDesc(root, "Code hidden")); assertTrue(texts(root).contains("SMS-stated validity"))
                // Dismiss: card gone for that code, message stays
                byDesc(root, "Dismiss OTP card")!!.performClick(); idle()
                assertFalse(texts(root).contains("SMS-stated validity"))
                assertEquals(13, `in`.acmpro.smsmaster.data.SmsStore(app).totalSms())
                println("CHECK OTP reveal, switch, dismiss keeps SMS: ok")
                // Categories, and tags on rows
                byText(root, "Transactions")!!.performClick(); idle()
                snap(root, "inbox-transactions")
                val tx = texts(root)
                assertTrue(tx.any { it.contains("Debit") || it.contains("Credit") || it.contains("Refund") })
                assertTrue(tx.any { it.contains("HDFCBK") }); assertFalse(tx.any { it.contains("MYNTRA") })
                byText(root, "Offers")!!.performClick(); idle()
                assertTrue(texts(root).any { it.contains("MYNTRA") })
                byText(root, "All")!!.performClick(); idle()
                println("CHECK categories: ok")
            }
            // Thread with tags
            val hdfc = `in`.acmpro.smsmaster.screens.Inbox.load(a).first { it.conv.address.contains("HDFCBK") }
            a.push(`in`.acmpro.smsmaster.screens.ThreadScreen(a, hdfc.conv.threadId)); idle()
            snap(root, "thread-$mode")
            if (mode == "light") {
                val tt = texts(root)
                assertTrue(tt.any { it.contains("Debit") }); assertTrue(tt.any { it.contains("Refund") }); assertTrue(tt.any { it.contains("Failed") })
                assertTrue(tt.any { it.contains("\u2212\u20B92,450") })
                println("CHECK thread tags and signed amounts: ok")
            }
            a.pop(); idle()
            a.showTab(1); idle(); snap(root, "finance-$mode")
            a.showTab(2); idle(); snap(root, "reminders-$mode")
            if (mode == "light") {
                val rt = texts(root)
                assertTrue(rt.contains("Upcoming")); assertTrue(rt.any { it.contains("Credit card") }); assertTrue(rt.any { it.contains("Bengaluru") || it.contains("6E") || it.contains("Mumbai") })
                byText(root, "Complete")!!.performClick(); idle()
                assertTrue(texts(root).any { it.startsWith("Show completed") })
                println("CHECK reminders list and complete: ok")
            }
            a.showTab(3); idle(); snap(root, "settings-$mode")
            assertFalse("no email address in Settings", texts(root).any { it.contains("@") })
            a.push(`in`.acmpro.smsmaster.screens.AppearanceScreen(a)); idle(); snap(root, "appearance-$mode"); a.pop(); idle()
            if (mode == "light") {
                a.push(`in`.acmpro.smsmaster.screens.OtpPrivacyScreen(a)); idle(); snap(root, "otp-privacy"); a.pop(); idle()
                a.push(`in`.acmpro.smsmaster.screens.FilterScreen(a)); idle(); snap(root, "filter"); a.pop(); idle()
                a.push(`in`.acmpro.smsmaster.screens.ResultsScreen(a, MsgFilter(tag = "DEBIT"), "HDFC debits")); idle(); snap(root, "results"); a.pop(); idle()
            }
            a.push(`in`.acmpro.smsmaster.screens.AboutScreen(a)); idle(); snap(root, "about-$mode")
            if (mode == "light") {
                val at = texts(root)
                for (s in listOf("SMS Master", "Version 1.0.0", "An ACMPro Product", "Designed and developed by ACMPro Labs, India", "Free. Offline. Private.")) assertTrue("about: $s", at.contains(s))
                assertFalse("no email address in About", at.any { it.contains("@") })
                println("CHECK about copy, no email address: ok")
            }
            a.pop(); idle()
        }

        // AC-03: filters
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get(); idle()
        val debits = FilterRun.run(a, MsgFilter(tag = "DEBIT"))
        assertEquals(setOf("Rs. 2,450", "A/c XX3412"), debits.map { if (it.m.body.startsWith("Rs. 2,450")) "Rs. 2,450" else "A/c XX3412" }.toSet())
        assertTrue(FilterRun.run(a, MsgFilter(tag = "DEBIT", min = 200000)).all { it.amount!! >= 200000 })
        assertEquals(1, FilterRun.run(a, MsgFilter(tag = "DEBIT", min = 200000)).size)
        assertEquals(2, FilterRun.run(a, MsgFilter(keyword = "2450")).size) // "2,450" and the "12,450.00" card statement
        assertEquals(1, FilterRun.run(a, MsgFilter(keyword = "reliance")).size)
        assertTrue(FilterRun.run(a, MsgFilter(sender = "ICICIB")).isNotEmpty())
        assertTrue(FilterRun.run(a, MsgFilter(preset = "today", tag = "BILL")).isEmpty())
        assertEquals(1, FilterRun.run(a, MsgFilter(tag = "FAILED")).size)
        assertNull(FilterRun.run(a, MsgFilter(tag = "CREDIT")).firstOrNull { it.tag != Tag.CREDIT })
        println("CHECK filters by type, amount, keyword, sender, date: ok")

        // Density: compact / spacious inbox pictures
        for (d in listOf("compact", "spacious")) {
            pr.density = d; pr.theme = "light"
            val b = Robolectric.buildActivity(MainActivity::class.java).setup().get(); idle()
            snap(b.window.decorView, "inbox-$d")
        }
        pr.density = "comfortable"
        println("CHECK all done")
    }
}
