import `in`.acmpro.smsmaster.core.Extract
import `in`.acmpro.smsmaster.core.KeyTerms
import `in`.acmpro.smsmaster.core.KeyTerms.Kind
import `in`.acmpro.smsmaster.core.PlanEvent
import `in`.acmpro.smsmaster.core.PlanFilter
import `in`.acmpro.smsmaster.core.Rupees
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class KeyTermsTest {
    private val ref = Calendar.getInstance(TimeZone.getDefault()).apply { clear(); set(2026, 11, 18, 10, 0) }.timeInMillis
    private fun picks(s: String): List<Pair<String, Kind>> = KeyTerms.find(s, ref).map { s.substring(it.range) to it.kind }

    @Test fun bankDebit() {
        val p = picks("Rs 2,499.00 debited from a/c XX1234 on 17-12-26 to AMAZON. Avl bal Rs 10,000.")
        assertTrue(p.toString(), p.contains("Rs 2,499.00" to Kind.AMOUNT))
        assertTrue(p.toString(), p.contains("Rs 10,000" to Kind.AMOUNT))
        assertTrue(p.toString(), p.contains("debited" to Kind.BAD))
        assertTrue(p.toString(), p.contains("XX1234" to Kind.ACCOUNT))
        assertTrue(p.toString(), p.contains("17-12-26" to Kind.DATE))
    }

    @Test fun otpPickedOutOnce() {
        val p = picks("482913 is your OTP for login. Valid for 10 minutes. Do not share.")
        assertEquals(p.toString(), listOf("482913" to Kind.CODE), p.filter { it.second == Kind.CODE })
    }

    @Test fun creditAndDueDate() {
        val p = picks("INR 15,000.00 credited to your account. Your card bill of Rs 3,200 is due on 05-Jan-27.")
        assertTrue(p.toString(), p.contains("credited" to Kind.GOOD))
        assertTrue(p.toString(), p.any { it.second == Kind.DATE && it.first.startsWith("05-Jan") })
        assertTrue(p.toString(), p.contains("INR 15,000.00" to Kind.AMOUNT))
    }

    @Test fun pnrAndOrder() {
        val p = picks("PNR 4521236789 confirmed. Train 12951. Order ID OD12345678 shipped.")
        assertTrue(p.toString(), p.contains("4521236789" to Kind.REF))
        assertTrue(p.toString(), p.contains("OD12345678" to Kind.REF))
        assertTrue(p.toString(), p.contains("confirmed" to Kind.GOOD))
    }

    @Test fun wordsAreNotReferenceNumbers() {
        val s = "Booking confirmed! Your tickets for Avatar on 27-Dec-26 at PVR, Booking ID WXYZ12345"
        val p = picks(s)
        assertTrue(p.toString(), p.contains("confirmed" to Kind.GOOD))
        assertTrue(p.toString(), p.contains("WXYZ12345" to Kind.REF))
        assertEquals("WXYZ12345", Extract.plan("VM-BMSHOW", s, ref)?.ref)
    }

    @Test fun noOverlaps() {
        val s = "Rs 1,240.00 debited on 05/01/2027, ref no 123456789012. OTP 556677 for txn."
        val hits = KeyTerms.find(s, ref)
        for (i in hits.indices) for (j in hits.indices) if (i != j)
            assertFalse("$i/$j overlap", hits[i].range.first <= hits[j].range.last && hits[j].range.first <= hits[i].range.last)
    }

    @Test fun plainChatHasNothing() {
        assertTrue(KeyTerms.find("Reaching in 10 minutes, see you at the gate", ref).isEmpty())
    }

    @Test fun maskedAmountHidesSize() {
        assertFalse(Rupees.MASKED.any { it.isDigit() })
    }

    @Test fun planFilters() {
        assertEquals("travel", PlanFilter.of(PlanEvent.Kind.TRAVEL, "Train 12951"))
        assertEquals("courier", PlanFilter.of(PlanEvent.Kind.PARCEL, "Delhivery"))
        assertEquals("travel", PlanFilter.of(PlanEvent.Kind.BOOKING, "Hotel stay · OYO"))
        assertEquals("others", PlanFilter.of(PlanEvent.Kind.BOOKING, "Show tickets · BookMyShow"))
        assertEquals("others", PlanFilter.of(PlanEvent.Kind.BOOKING, "Appointment · Apollo"))
        val parcel = Extract.plan("JD-DLHVRY", "Your order OD1234567 is out for delivery today.", ref)
        if (parcel != null) assertEquals("courier", PlanFilter.of(parcel.kind, parcel.title))
    }
}
