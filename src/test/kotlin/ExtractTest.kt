import `in`.acmpro.smsmaster.core.CodeDetector
import `in`.acmpro.smsmaster.core.Dates
import `in`.acmpro.smsmaster.core.Extract
import `in`.acmpro.smsmaster.core.MoneyEvent
import `in`.acmpro.smsmaster.core.PlanEvent
import `in`.acmpro.smsmaster.core.Rupees
import `in`.acmpro.smsmaster.core.SpamCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ExtractTest {
    private val tz = TimeZone.getTimeZone("Asia/Kolkata")
    private fun day(y: Int, m: Int, d: Int): Long = Calendar.getInstance(tz).apply { clear(); set(y, m - 1, d, 0, 0, 0) }.timeInMillis
    private val ref = day(2026, 12, 18)

    @Test fun rupees() {
        assertEquals(1250050L, Rupees.parse("12,500.50"))
        assertEquals(listOf(124000L, 4231650L), Rupees.all("Rs 1,240.00 debited. Avl bal INR 42,316.50").map { it.second })
        assertEquals("₹1,25,000", Rupees.show(12500000L))
        assertEquals("₹12.05", Rupees.show(1205L))
    }

    @Test fun dates() {
        assertEquals(day(2027, 1, 5), Dates.all("Due on 05-Jan-27", ref, tz).first().second)
        assertEquals(day(2027, 1, 5), Dates.all("pay by 05/01/2027", ref, tz).first().second)
        assertEquals(day(2027, 1, 5), Dates.all("by 5th Jan", ref, tz).first().second)
        assertEquals(day(2027, 1, 5), Dates.all("Jan 5, 2027", ref, tz).first().second)
    }

    @Test fun debit() {
        val e = Extract.money("VM-NOVABK-S", "Rs 1,240.00 debited from A/c XX4417 to POWERCO on 18-Dec. Avl bal Rs 42,316.50", ref)
        assertNotNull(e); assertEquals(MoneyEvent.Kind.DEBIT, e!!.kind); assertEquals(124000L, e.amount); assertEquals("4417", e.account)
    }

    @Test fun credit() {
        val e = Extract.money("AX-NOVABK", "INR 25,000.00 credited to your A/c XX4417 by NEFT from ACME LTD. Avl bal INR 67,316.50", ref)
        assertEquals(MoneyEvent.Kind.CREDIT, e!!.kind); assertEquals(2500000L, e.amount)
    }

    @Test fun cardDue() {
        val e = Extract.money("VM-NOVACC-S", "Your Nova credit card XX9021 statement: Total amount due Rs 18,450.00, minimum due Rs 920.00. Due date 05-Jan-27.", ref)
        assertEquals(MoneyEvent.Kind.CARD_DUE, e!!.kind); assertEquals(1845000L, e.amount); assertEquals(92000L, e.minDue); assertEquals("9021", e.account)
        assertNotNull(e.due)
    }

    @Test fun cardPaid() {
        val e = Extract.money("VM-NOVACC-S", "Payment of Rs 18,450 received towards your credit card XX9021. Thank you.", ref)
        assertEquals(MoneyEvent.Kind.CARD_PAID, e!!.kind)
    }

    @Test fun billDue() {
        val e = Extract.money("JM-POWRCO-S", "Your electricity bill of Rs 2,310 for Dec is due on 28-Dec-26. Pay now to avoid late fee.", ref)
        assertEquals(MoneyEvent.Kind.BILL_DUE, e!!.kind); assertEquals("Electricity", e.account); assertEquals(231000L, e.amount)
    }

    @Test fun skipsOffersAndOtps() {
        assertNull(Extract.money("VM-NOVABK-P", "Get up to Rs 5,000 cashback on your next purchase!", ref))
        assertNull(Extract.money("VM-NOVABK-S", "482913 is your OTP for a txn of Rs 2,500 at AMAZON. Valid 5 mins.", ref))
    }

    @Test fun plans() {
        val t = Extract.plan("VM-IRCTCI-S", "PNR 4521873690 TRN 12951 DOJ 24-12-26 BCT to NDLS CNF Coach B2 Berth 34", ref)
        assertEquals(PlanEvent.Kind.TRAVEL, t!!.kind); assertEquals("4521873690", t.ref)
        val p = Extract.plan("AX-SHOPEZ-S", "Your order ID SE88123401 has been shipped and will be delivered by 21-Dec.", ref)
        assertEquals(PlanEvent.Kind.PARCEL, p!!.kind); assertEquals("Shipped", p.status)
    }

    @Test fun spamSuggestions() {
        assertNotNull(SpamCheck.reason("+919876500000", "Your KYC is pending, update now at bit.ly/xyz", false, false, false))
        assertNull(SpamCheck.reason("+919876500000", "Your KYC is pending, update now at bit.ly/xyz", true, false, false))
        assertNull(SpamCheck.reason("VM-NOVABK-S", "Your KYC is pending, update at bit.ly/xyz", false, true, false))
        assertNull(SpamCheck.reason("VM-NOVABK-S", "482913 is your OTP. Do not share.", false, false, true))
        assertNull(SpamCheck.reason("+919876500000", "Reaching by 7, see you", false, false, false))
    }

    @Test fun masking() {
        assertEquals("••• •••", CodeDetector.masked("482913"))
        assertTrue(CodeDetector.masked("5521").all { it == '•' })
    }
}
