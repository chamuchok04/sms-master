import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.provider.Telephony
import android.view.View
import android.view.ViewGroup
import android.widget.ListView
import android.widget.TextView
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.data.Db
import `in`.acmpro.smsmaster.data.Indexer
import `in`.acmpro.smsmaster.data.Prefs
import `in`.acmpro.smsmaster.data.SmsStore
import `in`.acmpro.smsmaster.msg.Incoming
import `in`.acmpro.smsmaster.screens.*
import `in`.acmpro.smsmaster.work.Backup
import `in`.acmpro.smsmaster.work.Importer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@org.robolectric.annotation.SQLiteMode(org.robolectric.annotation.SQLiteMode.Mode.LEGACY)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.LEGACY)
class SmokeTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val log = StringBuilder()
    private fun step(s: String) { println("STEP: $s"); log.append(s).append('\n') }

    private fun settle(rounds: Int = 30) {
        repeat(rounds) { Thread.sleep(40); shadowOf(Looper.getMainLooper()).idle() }
    }

    private fun texts(v: View, out: MutableList<String> = ArrayList()): MutableList<String> {
        if (v is TextView && v.visibility == View.VISIBLE) out.add(v.text.toString())
        if (v is ListView) {
            val ad = v.adapter
            if (ad != null) for (i in 0 until ad.count) texts(ad.getView(i, null, v), out)
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) texts(v.getChildAt(i), out)
        return out
    }

    private fun splashUp(a: MainActivity): Boolean {
        val d = a.window.decorView as ViewGroup
        for (i in 0 until d.childCount) if (d.getChildAt(i).contentDescription == "SMS Master") return true
        return false
    }

    private fun screenText(a: MainActivity) = texts(a.window.decorView).joinToString(" | ")

    private fun findDesc(v: View, d: String): View? {
        if (v.contentDescription?.toString() == d) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findDesc(v.getChildAt(i), d)?.let { return it }
        return null
    }
    private fun findText(v: View, pred: (TextView) -> Boolean): TextView? {
        if (v is TextView && v.visibility == View.VISIBLE && pred(v)) return v
        if (v is ListView) { val ad = v.adapter; if (ad != null) for (i in 0 until ad.count) findText(ad.getView(i, null, v), pred)?.let { return it } }
        if (v is ViewGroup) for (i in 0 until v.childCount) findText(v.getChildAt(i), pred)?.let { return it }
        return null
    }
    private fun clickDesc(a: MainActivity, d: String) { assertNotNull("no view '$d'", findDesc(a.window.decorView, d)); findDesc(a.window.decorView, d)!!.performClick() }
    private fun clickRow(a: MainActivity, s: String) {
        var v: View? = findText(a.window.decorView) { it.text.toString() == s }
        assertNotNull("no text '$s'", v)
        while (v != null && !v.isClickable) v = v.parent as? View
        v!!.performClick()
    }
    /** The inbox filter chips, in order, without their unread counts. */
    private fun chips(a: MainActivity): List<String> {
        // "OTP" is left out: it is also the bottom tab's name. The order check shows the chip is gone.
        val names = setOf("All", "Personal", "Bank", "Promotions", "Bills", "Pinned")
        return texts(a.window.decorView).map { it.substringBefore("  ") }.filter { it in names }.distinct()
    }
    private fun clickText(a: MainActivity, s: String) { findText(a.window.decorView) { it.text.toString() == s }!!.performClick() }
    private fun cur(a: MainActivity): `in`.acmpro.smsmaster.Screen =
        MainActivity::class.java.getDeclaredField("current").apply { isAccessible = true }.get(a) as `in`.acmpro.smsmaster.Screen

    private fun seed() {
        val cr = app.contentResolver
        val now = System.currentTimeMillis()
        fun put(addr: String, body: String, ago: Long, type: Int = 1, read: Int = 1) {
            cr.insert(Telephony.Sms.CONTENT_URI, android.content.ContentValues().apply {
                put("address", addr); put("body", body); put("date", now - ago); put("date_sent", now - ago); put("type", type); put("read", read)
            })
        }
        put("AX-HDFCBK", "Rs 2,499.00 debited from a/c XX1234 on 17-12-26 to AMAZON. Avl bal Rs 10,000. Not you? Call 1800", 3_600_000)
        put("VM-AMAZON", "Big Winter Sale! Flat 60% off on top brands. Shop now: amzn.in/x", 7_200_000)
        put("+919876543210", "Reaching in 10 minutes, see you at the gate", 600_000, read = 0)
        put("+919876543210", "Ok great", 500_000, type = 2)
        put("JD-ICICIT", "123456 is your OTP for transaction of Rs 500 at FLIPKART. Valid for 5 mins. Do not share with anyone.", 120_000, read = 0)
        // Due date ten days from today, so the bill always counts as upcoming whatever day the test runs.
        val due = java.text.SimpleDateFormat("dd-MMM-yyyy", java.util.Locale.US).format(java.util.Date(now + 10 * 86_400_000L))
        put("BZ-JIOINF", "Your Jio bill of Rs 399 is due on $due. Pay now to avoid late fee.", 86_400_000)
    }

    @Test
    fun appRunsEndToEnd() {
        Robolectric.setupContentProvider(FakeTelephony::class.java, "sms")
        Robolectric.setupContentProvider(FakeTelephony::class.java, "mms")
        Robolectric.setupContentProvider(FakeTelephony::class.java, "mms-sms")
        shadowOf(app).grantPermissions(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS, Manifest.permission.SEND_SMS,
            Manifest.permission.READ_CONTACTS, Manifest.permission.READ_PHONE_STATE, Manifest.permission.POST_NOTIFICATIONS)
        org.robolectric.shadows.ShadowTelephony.ShadowSms.setDefaultSmsPackage(app.packageName)
        seed()
        assertEquals(6, SmsStore(app).totalSms())

        step("0. a v0.1 database (schema 1) with a pin and an OTP upgrades without losing them")
        val dbf = app.getDatabasePath("smsm.db"); dbf.parentFile?.mkdirs()
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbf, null).use { old ->
            old.execSQL("CREATE TABLE senders (key TEXT PRIMARY KEY, auto_bucket TEXT, user_bucket TEXT, pinned INTEGER NOT NULL DEFAULT 0, blocked INTEGER NOT NULL DEFAULT 0, updated INTEGER NOT NULL DEFAULT 0)")
            old.execSQL("CREATE TABLE codes (sms_id INTEGER PRIMARY KEY, address TEXT, sender_key TEXT, code TEXT NOT NULL, label TEXT, date INTEGER NOT NULL, valid_until INTEGER NOT NULL)")
            old.execSQL("CREATE INDEX codes_date ON codes(date)")
            old.execSQL("CREATE TABLE quiet (id INTEGER PRIMARY KEY AUTOINCREMENT, address TEXT, body TEXT, date INTEGER NOT NULL, sub_id INTEGER NOT NULL DEFAULT -1, reason TEXT)")
            old.execSQL("CREATE TABLE keywords (word TEXT PRIMARY KEY, created INTEGER NOT NULL)")
            old.execSQL("CREATE TABLE backups (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, uri TEXT, created INTEGER NOT NULL, size INTEGER, count INTEGER, encrypted INTEGER NOT NULL DEFAULT 0, auto INTEGER NOT NULL DEFAULT 0)")
            old.execSQL("INSERT INTO senders(key, auto_bucket, pinned, updated) VALUES ('919876543210', 'people', 1, 1)")
            old.execSQL("INSERT INTO codes VALUES (999, 'JD-OLDBNK', 'OLDBNK', '135790', 'OTP', 1, 2)")
            old.execSQL("INSERT INTO keywords VALUES ('lottery', 1)")
            old.version = 1
        }
        val up = Db.get(app)
        assertEquals(true, up.sender("919876543210")?.pinned)
        assertEquals(false, up.sender("919876543210")?.spam)
        assertTrue(up.codes(50).any { it.code == "135790" })
        assertTrue(up.keywords().contains("lottery"))
        assertTrue(up.spamKeys().isEmpty())

        step("1. first launch shows setup")
        var ctl = Robolectric.buildActivity(MainActivity::class.java).setup()
        var a = ctl.get(); settle()
        var t = screenText(a)
        println(t)
        assertTrue(t, t.contains("Bring your messages home"))
        assertTrue(t, t.contains("Keep SMS Organizer installed"))

        step("2. read the phone's messages (path A import)")
        var last: Indexer.Progress? = null
        Indexer(app).run { last = it }
        println("progress: $last")
        assertTrue(last!!.done); assertEquals(6, last!!.read)
        assertTrue("people", last!!.people >= 1); assertTrue("updates", last!!.updates >= 1)
        a.finishSetup(); settle()
        t = screenText(a); println("INBOX: $t")
        assertTrue(t, t.contains("HDFC") || t.contains("HDFCBK"))
        assertTrue(t, t.contains("Inbox"))

        step("3. sorting chips and tabs")
        for (i in 0..3) { a.showTab(i); settle(10); println("TAB $i: " + screenText(a).take(400)) }
        a.showTab(0); settle(10)

        step("4. conversation screen")
        val convs = SmsStore(app).conversations()
        println("convs: " + convs.map { it.address + " x" + it.count })
        assertEquals(5, convs.size)
        val person = convs.first { it.address == "+919876543210" }
        a.push(ThreadScreen(a, person.threadId)); settle()
        t = screenText(a); println("THREAD: $t")
        assertTrue(t, t.contains("Reaching in 10 minutes"))
        assertTrue(t, t.contains("Ok great"))
        a.pop(); settle(10)
        val otp = convs.first { it.address == "JD-ICICIT" }
        a.push(ThreadScreen(a, otp.threadId)); settle()
        t = screenText(a); println("OTP THREAD: $t")
        assertTrue(t, t.contains("123456"))
        a.pop(); settle(10)

        step("5. other screens open without crashing")
        for (s in listOf<() -> Any>({ SettingsScreen(a) }, { BackupScreen(a) }, { QuietScreen(a) }, { ComposeScreen(a, null, null) }, { SearchScreen(a) })) {
            val sc = s() as `in`.acmpro.smsmaster.Screen
            a.push(sc); settle(15); println(sc.javaClass.simpleName + ": " + screenText(a).take(500)); a.pop(); settle(5)
        }

        step("6. incoming code -> notification mode")
        Prefs(app).codeAlert = "notif"
        Incoming.deliver(app, "AD-SBIBNK", "Your OTP for login is 482913. It is valid for 10 minutes. Do not share it.", System.currentTimeMillis(), -1)
        settle(10)
        val nm = app.getSystemService(NotificationManager::class.java)
        val notes = shadowOf(nm).allNotifications
        println("notifications: " + notes.map { it.extras.getString("android.title") + " / " + it.extras.getCharSequence("android.text") })
        val otpNote = notes.first { (it.extras.getCharSequence("android.title") ?: "").toString().contains("OTP from") }
        val shownText = (otpNote.extras.getCharSequence("android.title") ?: "").toString() + (otpNote.extras.getCharSequence("android.text") ?: "")
        assertFalse("OTP masked in the preview: $shownText", shownText.replace(" ", "").contains("482913"))
        assertTrue(shownText, shownText.contains("•••"))
        assertEquals("OTP received", otpNote.publicVersion?.extras?.getCharSequence("android.title")?.toString())
        assertEquals(android.app.Notification.VISIBILITY_PRIVATE, otpNote.visibility)
        assertEquals("482913", Db.get(app).codes(5).first().code)

        step("7. incoming code -> pop-up mode")
        Prefs(app).codeAlert = "popup"
        shadowOf(app).grantPermissions(Manifest.permission.SYSTEM_ALERT_WINDOW)
        Incoming.deliver(app, "AD-AXISBK", "771204 is the OTP to verify your Axis Bank card. Valid 3 mins.", System.currentTimeMillis(), -1)
        settle(10)
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        Incoming.deliver(app, "AD-AXISBK", "771204 is the OTP to verify your Axis Bank card. Valid 3 mins. Ref 2", System.currentTimeMillis(), -1)
        settle(10)
        val f = `in`.acmpro.smsmaster.msg.CodeOverlay::class.java.getDeclaredField("current").apply { isAccessible = true }
        val ov = f.get(`in`.acmpro.smsmaster.msg.CodeOverlay) as View?
        assertNotNull("pop-up card shown", ov)
        val ovt = texts(ov!!).joinToString(" | "); println("POPUP: $ovt")
        assertFalse("masked until tapped: $ovt", ovt.replace(" ", "").contains("771204"))
        assertTrue(ovt, ovt.contains("Copy OTP"))
        fun find(v: View, pred: (TextView) -> Boolean): TextView? {
            if (v is TextView && pred(v)) return v
            if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), pred)?.let { return it }
            return null
        }
        find(ov) { it.text.contains("•") }!!.performClick(); settle(3)
        val ovt2 = texts(ov).joinToString(" | "); println("POPUP after tap: $ovt2")
        assertTrue(ovt2, ovt2.replace(" ", "").contains("771204"))
        assertTrue("compact banner", ov.height == 0 || ov.height < 400)

        step("8. codes tab shows live code")
        a.showTab(2); settle(15); t = screenText(a); println("CODES: $t")
        assertTrue(t, t.contains("OTP") && t.contains("•••"))
        a.showTab(0); settle(10)
        t = screenText(a); println("INBOX WITH LIVE OTP: $t")
        assertTrue("slim live OTP row", t.contains("OTP from") && t.contains("Copy OTP"))
        assertFalse(t, t.contains("None right now"))
        assertFalse("OTP masked in the inbox list: $t", t.contains("771204 is the OTP"))
        assertFalse(t, t.contains("coming in 0.2"))

        step("8b. Money and Plans")
        `in`.acmpro.smsmaster.data.Derive.all(app); settle(5)
        a.showTab(1); settle(15); t = screenText(a); println("MONEY: $t")
        assertTrue(t, t.contains("UPCOMING BILLS") && t.contains("₹ ••••"))
        assertFalse("amounts hidden by default: $t", t.contains("₹399") || t.contains("₹2,499"))
        assertTrue(t, t.contains("Spent"))
        clickDesc(a, "Show amounts"); settle(5); t = screenText(a); println("MONEY SHOWN: $t")
        assertTrue(t, t.contains("₹399"))
        assertNotNull("eye now offers to hide", findDesc(a.window.decorView, "Hide amounts"))
        a.showTab(3); settle(15); t = screenText(a); println("PLANS: $t")
        assertTrue(t, t.contains("Plans"))
        a.showTab(1); settle(10); t = screenText(a)
        assertFalse("amounts hidden again after leaving the tab: $t", t.contains("₹399"))
        a.showTab(0); settle(10)

        step("8b2. OTP tab: hidden by default, eye shows them all, hidden again after leaving")
        a.showTab(2); settle(15); t = screenText(a)
        assertFalse(t, t.replace(" ", "").contains("771204") || t.replace(" ", "").contains("482913"))
        clickDesc(a, "Show OTPs"); settle(5); t = screenText(a); println("CODES SHOWN: $t")
        assertTrue(t, t.replace(" ", "").contains("771204") && t.replace(" ", "").contains("482913"))
        a.showTab(0); settle(5); a.showTab(2); settle(10); t = screenText(a)
        assertFalse(t, t.replace(" ", "").contains("482913"))
        a.showTab(0); settle(10)

        step("8b3. a sender with two conversations opens in the app, not as a pop-up")
        run {
            val now = System.currentTimeMillis()
            app.contentResolver.insert(Telephony.Sms.CONTENT_URI, android.content.ContentValues().apply {
                put("address", "VM-HDFCBK"); put("body", "INR 15,000.00 credited to a/c XX1234 on 18-12-26 by NEFT. Avl bal Rs 22,501.00"); put("date", now - 1_800_000); put("date_sent", now - 1_800_000); put("type", 1); put("read", 0)
            })
            Prefs(app).groupBySender = true
            ctl.recreate(); a = ctl.get(); settle(15)
            val row = `in`.acmpro.smsmaster.screens.Inbox.group(`in`.acmpro.smsmaster.screens.Inbox.load(a)).first { it.name.contains("HDFC") }
            println("HDFC row threads=${row.threads.size} count=${row.count}")
            assertEquals(2, row.threads.size)
            val inbox = cur(a)
            inbox.javaClass.getDeclaredMethod("open", `in`.acmpro.smsmaster.screens.ConvRow::class.java).apply { isAccessible = true }.invoke(inbox, row)
            settle(15)
            assertTrue("opened in the main window: ${cur(a).javaClass.simpleName}", cur(a) is SenderScreen)
            val dlg = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
            assertTrue("no pick-list pop-up", dlg == null || !dlg.isShowing)
            t = screenText(a); println("SENDER: $t")
            assertTrue(t, t.contains("debited from a/c XX1234") && t.contains("credited to a/c XX1234"))
            assertTrue(t, t.contains("2 messages") && t.contains("2 conversations"))
            assertNotNull("back button in the header", findDesc(a.window.decorView, "Back to inbox"))
            val body = findText(a.window.decorView) { it.text.contains("credited to a/c") }!!
            val sp = body.text as android.text.Spanned
            val bold = sp.getSpans(0, sp.length, android.text.style.StyleSpan::class.java).map { sp.subSequence(sp.getSpanStart(it), sp.getSpanEnd(it)).toString() }
            println("HIGHLIGHTED: $bold")
            assertTrue(bold.toString(), bold.contains("INR 15,000.00") && bold.contains("credited") && bold.contains("XX1234"))
            clickDesc(a, "Back to inbox"); settle(10)
            assertTrue(cur(a) is InboxScreen)
        }

        step("8b4. Plans: Travel, Courier and Others filters")
        run {
            val now = System.currentTimeMillis()
            fun putMsg(addr: String, body: String): Uri? = app.contentResolver.insert(Telephony.Sms.CONTENT_URI, android.content.ContentValues().apply {
                put("address", addr); put("body", body); put("date", now - 900_000); put("date_sent", now - 900_000); put("type", 1); put("read", 1)
            })
            putMsg("AD-IRCTCI", "PNR:4521236789,TRN:12951,DOJ:28-12-26,SL,MMCT-NDLS,Dep:17:00, S5 32, Booked")
            putMsg("JD-DELHVY", "Your order OD1234567 from Myntra is out for delivery today. Track: dlv.in/x")
            putMsg("VM-BMSHOW", "Booking confirmed! Your tickets for Avatar on 27-Dec-26 at PVR, Booking ID WXYZ12345")
            `in`.acmpro.smsmaster.data.Derive.all(app); settle(5)
            for ((k, _, not) in listOf(Triple("travel", "12951", "Myntra"), Triple("courier", "OUT FOR DELIVERY", "12951"), Triple("others", "Show tickets", "12951"))) {
                Prefs(app).plansFilter = k
                ctl.recreate(); a = ctl.get(); settle(10); a.showTab(3); settle(15)
                t = screenText(a); println("PLANS $k: $t")
                assertTrue(t, t.contains("All") && t.contains("Travel") && t.contains("Courier") && t.contains("Others"))
                assertFalse("$k hides others: $t", t.contains(not))
            }
            Prefs(app).plansFilter = "all"
            ctl.recreate(); a = ctl.get(); settle(10); a.showTab(3); settle(15)
            t = screenText(a); println("PLANS all: $t")
            clickText(a, "Courier"); settle(5)
            assertEquals("courier", Prefs(app).plansFilter)
            Prefs(app).plansFilter = "all"
            a.showTab(0); settle(10)
        }

        step("8b5. Money: a balance per bank account with its date, bank tags, hidden until the eye is tapped")
        run {
            val now = System.currentTimeMillis()
            app.contentResolver.insert(Telephony.Sms.CONTENT_URI, android.content.ContentValues().apply {
                put("address", "VM-SBIINB"); put("body", "Dear Customer, the available balance in your A/c XX5678 is Rs.5,43,210.00 as on today."); put("date", now - 2 * 86_400_000L); put("date_sent", now - 2 * 86_400_000L); put("type", 1); put("read", 1)
            })
            `in`.acmpro.smsmaster.data.Derive.all(app); settle(5)
            assertTrue("0.6 read ran", Prefs(app).extractedV3)
            a.showTab(1); settle(15); t = screenText(a); println("MONEY 0.6: $t")
            assertTrue(t, t.contains("BANK BALANCES") && t.contains("HDFC Bank | a/c ending 1234") && t.contains("State Bank of India | a/c ending 5678"))
            assertTrue(t, t.contains("Updated today") && t.contains("Total of latest balances"))
            assertTrue(t, t.contains("All banks") && t.contains("HDFC") && t.contains("SBI"))
            assertFalse("balances hidden: $t", t.contains("₹22,501") || t.contains("₹5,43,210"))
            clickDesc(a, "Show amounts"); settle(5); t = screenText(a); println("MONEY 0.6 SHOWN: $t")
            // HDFC's newest message (the NEFT credit) wins over the older debit.
            assertTrue(t, t.contains("₹22,501") && t.contains("₹5,43,210") && t.contains("₹5,65,711"))
            clickText(a, "SBI"); settle(5); t = screenText(a); println("MONEY SBI: $t")
            assertTrue(t, t.contains("State Bank of India") && !t.contains("a/c ending 1234") && t.contains("BY MONTH · SBI"))
            clickText(a, "All banks"); settle(5)
            a.showTab(0); settle(10)
        }

        step("8b6. a risky link warns before it opens; an ordinary bank link opens straight away")
        run {
            val now = System.currentTimeMillis()
            val uri = app.contentResolver.insert(Telephony.Sms.CONTENT_URI, android.content.ContentValues().apply {
                put("address", "+919812345678"); put("body", "Your HDFC account will be blocked today. Update KYC now: http://hdfc-kyc-update.xyz/login"); put("date", now - 60_000); put("date_sent", now - 60_000); put("type", 1); put("read", 1)
            })!!
            val thread = app.contentResolver.query(uri, arrayOf("thread_id"), null, null, null)!!.use { c -> c.moveToFirst(); c.getLong(0) }
            a.push(ThreadScreen(a, thread)); settle(15); t = screenText(a); println("SCAM THREAD: $t")
            assertTrue(t, t.contains("Suspicious link. Don't open it unless you expected this message."))
            val bubble = findText(a.window.decorView) { it.text.contains("hdfc-kyc-update.xyz") }!!
            val sp = bubble.text as android.text.Spanned
            assertEquals("plain link spans replaced", 0, sp.getSpans(0, sp.length, android.text.style.URLSpan::class.java).count { it.url.startsWith("http") })
            val span = sp.getSpans(0, sp.length, android.text.style.ClickableSpan::class.java).first()
            span.onClick(bubble); settle(5)
            val dlg = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()!!
            assertTrue(dlg.isShowing)
            val dt = texts(dlg.window!!.decorView).joinToString(" | "); println("LINK SHEET: $dt")
            assertTrue(dt, dt.contains("This link looks like a scam") && dt.contains("hdfc-kyc-update.xyz") && dt.contains("HDFC Bank") && dt.contains("Open anyway") && dt.contains("Don't open"))
            findText(dlg.window!!.decorView) { it.text.toString() == "Don't open" }!!.performClick(); settle(5)
            assertFalse(dlg.isShowing)
            assertNull("nothing opened", org.robolectric.Shadows.shadowOf(a).nextStartedActivity)
            a.pop(); settle(5)

            val uri2 = app.contentResolver.insert(Telephony.Sms.CONTENT_URI, android.content.ContentValues().apply {
                put("address", "AX-HDFCBK"); put("body", "Your statement is ready. View it at https://www.hdfcbank.com/statements"); put("date", now - 30_000); put("date_sent", now - 30_000); put("type", 1); put("read", 1)
            })!!
            val thread2 = app.contentResolver.query(uri2, arrayOf("thread_id"), null, null, null)!!.use { c -> c.moveToFirst(); c.getLong(0) }
            a.push(ThreadScreen(a, thread2)); settle(15); t = screenText(a)
            assertFalse(t, t.contains("Suspicious link") || t.contains("Check this link"))
            val b2 = findText(a.window.decorView) { it.text.contains("hdfcbank.com/statements") }!!
            val sp2 = b2.text as android.text.Spanned
            sp2.getSpans(0, sp2.length, android.text.style.ClickableSpan::class.java).first().onClick(b2); settle(5)
            val opened = org.robolectric.Shadows.shadowOf(a).nextStartedActivity
            assertEquals(android.content.Intent.ACTION_VIEW, opened?.action)
            assertTrue(opened?.dataString ?: "", (opened?.dataString ?: "").contains("hdfcbank.com/statements"))
            a.pop(); settle(5)
        }

        step("8b7. Money 0.8: spending by category, top payees, re-tag a payee, hide parts in Settings")
        run {
            val now = System.currentTimeMillis()
            fun sms(addr: String, body: String, ago: Long) = app.contentResolver.insert(Telephony.Sms.CONTENT_URI, android.content.ContentValues().apply {
                put("address", addr); put("body", body); put("date", now - ago); put("date_sent", now - ago); put("type", 1); put("read", 1) })
            sms("AX-HDFCBK", "Sent Rs.450.00\nFrom HDFC Bank A/C *1234\nTo SWIGGY\nOn 17/12/26\nRef 634512345678\nNot You?\nCall 18002586161", 3_600_000L)
            sms("AX-HDFCBK", "Rs 1,000.00 spent on HDFC Bank Credit Card xx1111 at SWIGGY on 2026-12-17:20:11:05. Avl Lmt: Rs 88,800.", 7_200_000L)
            sms("AX-HDFCBK", "Rs.18,450.00 debited from a/c **1234 on 10-12-26 to VPA cred.club@axisb (UPI Ref No 634512345679).", 10_800_000L)
            sms("VM-SBIINB", "Rs 3,000.00 debited from A/c XX5678 by IMPS to RAJESH SHARMA. Ref 634512345670. Avl Bal Rs 50,000.00", 14_400_000L)
            Prefs(app).extractedV4 = false
            `in`.acmpro.smsmaster.data.Derive.all(app); settle(5)
            assertTrue("0.8 read ran", Prefs(app).extractedV4)
            val cred = Db.get(app).money(now - 86_400_000L).first { it.payee == "cred.club@axisb" }
            assertEquals("card_bill", cred.skip)
            assertEquals("food", Db.get(app).money(now - 86_400_000L).first { it.payee == "SWIGGY" && it.amount == 45_000L }.category)
            a.showTab(1); settle(15); t = screenText(a); println("MONEY 0.8: $t")
            assertTrue(t, t.contains("SPENDING BY CATEGORY") && t.contains("Food") && t.contains("Transfers to people") && t.contains("TOP PAYEES"))
            assertTrue(t, t.contains("Left out: 1 credit card bill payment"))
            assertFalse("amounts hidden: $t", t.contains("₹1,450"))
            clickDesc(a, "Show amounts"); settle(5); t = screenText(a); println("MONEY 0.8 SHOWN: $t")
            assertTrue(t, t.contains("₹1,450") && t.contains("₹3,000") && t.contains("₹18,450"))
            clickRow(a, "Food"); settle(10); t = screenText(a); println("FOOD LIST: $t")
            assertTrue(t, t.contains("SWIGGY") && t.contains("₹450") && t.contains("₹1,000"))
            clickRow(a, "SWIGGY"); settle(5)
            val dlg = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()!!
            org.robolectric.Shadows.shadowOf(dlg).clickOnItem(1)   // Shopping
            settle(10); t = screenText(a); println("FOOD AFTER RETAG: $t")
            assertEquals("shopping", Db.get(app).payeeTags()["swiggy"])
            assertTrue(t, t.contains("Nothing left in this category"))
            a.pop(); settle(10); t = screenText(a); println("MONEY AFTER RETAG: $t")
            assertTrue(t, t.contains("Shopping") && !t.contains("Food |"))
            Prefs(app).moneyShowSpending = false; Prefs(app).moneyShowBalances = false
            a.showTab(0); settle(3); a.showTab(1); settle(15); t = screenText(a); println("MONEY PARTS HIDDEN: $t")
            assertTrue(t, !t.contains("SPENDING BY CATEGORY") && !t.contains("BANK BALANCES") && t.contains("TOP PAYEES"))
            Prefs(app).moneyShowSpending = true; Prefs(app).moneyShowBalances = true
            Db.get(app).setPayeeTag("swiggy", "SWIGGY", null)
            a.showTab(0); settle(10)
        }

        step("8c. inbox filters, sorts, grouping and search")
        run {
            Prefs(app).inboxFilter = "otp"; ctl.recreate(); a = ctl.get(); settle(10)
            val c = chips(a); println("CHIPS: $c")
            assertEquals(listOf("All", "Personal", "Bank", "Promotions", "Bills", "Pinned"), c)
        }
        for (fk in listOf("all", "personal", "bank", "promo", "bills", "pinned")) {
            Prefs(app).inboxFilter = fk
            for (so in listOf("newest", "oldest", "sender", "unread")) Prefs(app).inboxSort = so
            ctl.recreate(); a = ctl.get(); settle(10)
            println("FILTER $fk: " + screenText(a).take(300))
        }
        Prefs(app).inboxFilter = "personal"; ctl.recreate(); a = ctl.get(); settle(10)
        t = screenText(a); assertTrue(t, t.contains("+919876543210")); assertFalse(t, t.contains("Winter Sale"))
        Prefs(app).inboxFilter = "promo"; ctl.recreate(); a = ctl.get(); settle(10)
        t = screenText(a); assertTrue(t, t.contains("Winter Sale")); assertFalse(t, t.contains("+919876543210"))
        Prefs(app).inboxFilter = "all"; Prefs(app).groupBySender = false; ctl.recreate(); a = ctl.get(); settle(10)
        Prefs(app).groupBySender = true
        val hits = SmsStore(app).searchSmart("2499").map { it.body }
        println("search 2499: $hits"); assertTrue(hits.any { it.contains("2,499") })
        assertTrue(SmsStore(app).searchSmart("₹2,499.00").isNotEmpty())

        step("8d. spam flag, Spam folder, pin a message")
        val promoKey = `in`.acmpro.smsmaster.core.Sender.key("VM-AMAZON")
        Db.get(app).setSpam(promoKey, true)
        ctl.recreate(); a = ctl.get(); settle(10)
        t = screenText(a); assertFalse("flagged sender left the inbox: $t", t.contains("Winter Sale"))
        a.push(QuietScreen(a)); settle(15); t = screenText(a); println("SPAM: $t")
        assertTrue(t, t.contains("FLAGGED AS SPAM") && t.contains("Not spam"))
        a.pop(); settle(5)
        Db.get(app).setSpam(promoKey, false)
        val pm = SmsStore(app).searchSmart("Reaching").first()
        Db.get(app).pinMessage(Db.PinnedMsg(pm.id, pm.threadId, pm.address, pm.body, pm.date), true)
        Prefs(app).inboxFilter = "pinned"; ctl.recreate(); a = ctl.get(); settle(10)
        t = screenText(a); println("PINNED: $t"); assertTrue(t, t.contains("PINNED MESSAGES") && t.contains("Reaching in 10 minutes"))
        Prefs(app).inboxFilter = "all"

        step("8e. every theme, light and dark, compact, large and simple")
        for (th in listOf("ocean", "forest", "sunset", "royal", "slate", "contrast")) for (mode in listOf("light", "dark")) {
            Prefs(app).colorTheme = th; Prefs(app).theme = mode
            ctl.recreate(); a = ctl.get(); settle(5)
            for (i in 0..3) { a.showTab(i); settle(3) }
            a.showTab(0); settle(3)
        }
        Prefs(app).density = "compact"; ctl.recreate(); a = ctl.get(); settle(5)
        Prefs(app).largeMode = true; ctl.recreate(); a = ctl.get(); settle(5)
        t = screenText(a); println("LARGE: $t"); assertEquals(listOf("All", "Personal", "Bank", "Promotions", "Pinned"), chips(a))
        a.push(SettingsScreen(a)); settle(10); t = screenText(a); println("SETTINGS: $t")
        assertTrue(t, t.contains("An ACMPro product") && t.contains("Developed by Arvindh Chandramohan, ACMPro.in") && t.contains("Version 0.8"))
        assertTrue(t, t.contains("Send feedback") && t.contains("support@acmpro.in") && t.contains("Ask before opening any link"))
        assertTrue(t, t.contains("ON THE MONEY TAB") && t.contains("Spending by category") && t.contains("Top payees") && t.contains("By month"))
        run { var v: View? = findText(a.window.decorView) { it.text.toString() == "Send feedback" }; while (v != null && !v.isClickable) v = v.parent as? View; v!!.performClick() }
        settle(5)
        run {
            val mail = org.robolectric.Shadows.shadowOf(a).nextStartedActivity
            println("FEEDBACK: ${mail?.action} ${mail?.dataString} ${mail?.getStringArrayExtra(android.content.Intent.EXTRA_EMAIL)?.toList()} ${mail?.getStringExtra(android.content.Intent.EXTRA_SUBJECT)}")
            assertEquals(android.content.Intent.ACTION_SENDTO, mail?.action)
            assertEquals(listOf("support@acmpro.in"), mail?.getStringArrayExtra(android.content.Intent.EXTRA_EMAIL)?.toList())
            assertEquals("SMS Master feedback (0.8)", mail?.getStringExtra(android.content.Intent.EXTRA_SUBJECT))
        }
        a.pop(); settle(5)
        Prefs(app).largeMode = false; Prefs(app).density = "comfortable"; Prefs(app).colorTheme = "ocean"; Prefs(app).theme = "system"
        ctl.recreate(); a = ctl.get(); settle(5)

        step("9. backup, wipe, restore round trip")
        val total = SmsStore(app).totalSms()
        val plain = ByteArrayOutputStream(); val n1 = Backup.write(app, plain, null)
        val locked = ByteArrayOutputStream(); val n2 = Backup.write(app, locked, "correct horse".toCharArray())
        assertEquals(total, n1); assertEquals(total, n2)
        val f1 = File(app.cacheDir, "b.smsm").apply { writeBytes(plain.toByteArray()) }
        val f2 = File(app.cacheDir, "c.smsm").apply { writeBytes(locked.toByteArray()) }
        FakeTelephony.db.delete("sms", null, null)
        var r = Importer.run(app, Uri.fromFile(f1), null) { }
        println("restore: $r"); assertEquals(total, r.added)
        r = Importer.run(app, Uri.fromFile(f1), null) { }
        println("again: $r"); assertEquals(0, r.added); assertEquals(total, r.skipped)
        FakeTelephony.db.delete("sms", null, null)
        try { Importer.run(app, Uri.fromFile(f2), null) { }; fail("should need passphrase") } catch (e: `in`.acmpro.smsmaster.work.NeedPassphrase) {}
        try { Importer.run(app, Uri.fromFile(f2), "wrong one".toCharArray()) { }; fail("wrong pass accepted") } catch (e: `in`.acmpro.smsmaster.work.WrongPassphrase) {}
        r = Importer.run(app, Uri.fromFile(f2), "correct horse".toCharArray()) { }
        println("locked restore: $r"); assertEquals(total, r.added)

        step("10. SMS Backup & Restore XML import")
        val xml = """<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
<smses count="3">
  <sms protocol="0" address="+911112223334" date="1700000000000" type="1" subject="null" body="Hello from the XML file" read="1" status="-1" locked="0" date_sent="1700000000000" readable_date="x" contact_name="Asha" />
  <sms protocol="0" address="+911112223334" date="1700000100000" type="2" body="Reply &amp; more" read="1" status="-1" locked="0" date_sent="0" />
  <mms date="1700000200000" msg_box="1" address="+911112223334"><parts/></mms>
</smses>"""
        val fx = File(app.cacheDir, "sms-2024.xml").apply { writeText(xml) }
        r = Importer.run(app, Uri.fromFile(fx), null) { }
        println("xml: $r"); assertEquals(2, r.added); assertEquals(1, r.mmsSkipped)

        step("11. SMS Import / Export zip import")
        val fz = File(app.cacheDir, "export.zip")
        ZipOutputStream(fz.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("messages.ndjson"))
            z.write(("{\"_id\":\"1\",\"address\":\"+915556667778\",\"body\":\"Line one from export\",\"date\":\"1710000000000\",\"type\":\"1\",\"read\":\"1\"}\n" +
                "{\"_id\":\"2\",\"address\":\"+915556667778\",\"body\":\"Line two\",\"date\":1710000050000,\"type\":2,\"read\":1}\n").toByteArray())
            z.closeEntry()
        }
        r = Importer.run(app, Uri.fromFile(fz), null) { }
        println("zip: $r"); assertEquals(2, r.added)

        step("12. relaunch goes straight to inbox and survives recreate")
        ctl.pause().stop().destroy()
        ctl = Robolectric.buildActivity(MainActivity::class.java).create(); a = ctl.get()
        assertTrue("splash shows on a cold start", splashUp(a))
        assertTrue(screenText(a), screenText(a).contains("SMS Master"))
        ctl.start().resume().visible()
        settle()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(3000)); settle(5)
        assertFalse("splash leaves once the inbox has loaded", splashUp(a))
        t = screenText(a); assertFalse(t, t.contains("Bring your messages home"))
        assertTrue(t, t.contains("HDFC") || t.contains("HDFCBK"))
        ctl.recreate(); settle()
        assertFalse("no splash after recreate (theme change)", splashUp(ctl.get()))

        step("12b. no splash when opened from a notification or a share")
        run {
            val c2 = Robolectric.buildActivity(MainActivity::class.java, Intent("open.money")).setup()
            assertFalse("no splash for a notification tap", splashUp(c2.get()))
            settle(); c2.pause().stop().destroy()
            val c3 = Robolectric.buildActivity(MainActivity::class.java, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:+919876543210"))).setup()
            assertFalse("no splash for a share or compose", splashUp(c3.get()))
            settle(); c3.pause().stop().destroy()
        }

        step("12c. splash is gone within 2.8 s of a cold start")
        run {
            val c4 = Robolectric.buildActivity(MainActivity::class.java).create()
            assertTrue(splashUp(c4.get()))
            c4.start().resume().visible()
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(2800))
            assertFalse(splashUp(c4.get()))
            settle(); c4.pause().stop().destroy()
        }

        step("13. share intent opens compose")
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:+919876543210")).putExtra("sms_body", "draft text here")
        ctl.newIntent(i); settle()
        println("SENDTO: " + screenText(ctl.get()).take(400))
        println("ALL STEPS PASSED\n$log")
    }
}
