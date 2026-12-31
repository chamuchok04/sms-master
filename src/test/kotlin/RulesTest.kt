import `in`.acmpro.smsmaster.core.Bucket
import `in`.acmpro.smsmaster.core.CodeDetector
import `in`.acmpro.smsmaster.core.Money
import `in`.acmpro.smsmaster.core.Sender
import `in`.acmpro.smsmaster.core.Sorter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeDetectorTest {
    private fun code(s: String) = CodeDetector.detect(s)?.code

    @Test fun plainOtp() = assertEquals("482913", code("482913 is your one-time code for NetBanking login. Valid for 10 min. Never share it."))
    @Test fun otpAfterCue() = assertEquals("5521", code("Parcel QS88213 is out for delivery today. OTP for handover: 5521."))
    @Test fun googleStyle() = assertEquals("123456", code("G-123456 is your Google verification code."))
    @Test fun hinglish() = assertEquals("839201", code("Aapka OTP 839201 hai. Kisi ke saath share na karein."))
    @Test fun spacedCode() = assertEquals("482913", code("Your verification code is 482 913"))
    @Test fun alnumCode() = assertEquals("AB12CD", code("Use code AB12CD to verify your email"))
    @Test fun dashedOtp() = assertEquals("731204", code("Your ShopEase sign-in OTP is 731204. It expires in 5 minutes."))
    @Test fun ignoresAmountAndMask() = assertNull(code("Rs 1,240.00 debited from A/c XX4417 to POWERCO on 18-Dec. Avl bal Rs 42,316.50"))
    @Test fun ignoresPromo() = assertNull(code("Year-end sale: flat 40% off on winter wear till Sunday. T&C apply."))
    @Test fun ignoresPersonal() = assertNull(code("Reaching by 7. Should I pick up the cake on the way?"))
    @Test fun amountNotCode() = assertEquals("918273", code("OTP 918273 for txn of Rs 2500 at AMAZON. Valid 5 mins."))
    @Test fun pinWord() = assertEquals("4071", code("Your PIN for the locker is 4071"))
    @Test fun validity() {
        assertEquals(10, CodeDetector.validity("482913 is your code. Valid for 10 min."))
        assertEquals(5, CodeDetector.validity("expires in 5 minutes"))
        assertEquals(60, CodeDetector.validity("valid for 1 hour"))
        assertEquals(10, CodeDetector.validity("no validity stated"))
    }
    @Test fun purpose() = assertEquals("NetBanking login", CodeDetector.purpose("482913 is your one-time code for NetBanking login. Valid for 10 min."))
    @Test fun pretty() = assertEquals("482 913", CodeDetector.pretty("482913"))
}

class SorterTest {
    @Test fun suffixPromotional() = assertEquals(Bucket.DEALS, Sorter.classify("AD-TRNDKT-P", "Anything at all", false))
    @Test fun suffixTransactional() = assertEquals(Bucket.UPDATES, Sorter.classify("VM-NOVABK-T", "Hello", false))
    @Test fun suffixService() = assertEquals(Bucket.UPDATES, Sorter.classify("BZ-QKSHIP-S", "Get 50% off", false))
    @Test fun suffixGovernment() = assertEquals(Bucket.UPDATES, Sorter.classify("DL-UIDAI-G", "Update your details", false))
    @Test fun contactIsPeople() = assertEquals(Bucket.PEOPLE, Sorter.classify("+919820041000", "Debited Rs 500 from your account", true))
    @Test fun noSuffixBank() = assertEquals(Bucket.UPDATES, Sorter.classify("AX-NOVABK", "Rs 1,240.00 debited from A/c XX4417", false))
    @Test fun noSuffixPromo() = assertEquals(Bucket.DEALS, Sorter.classify("AD-TRNDKT", "Year-end sale: flat 40% off on winter wear. T&C apply.", false))
    @Test fun unknownNumberPersonal() = assertEquals(Bucket.PEOPLE, Sorter.classify("+919444012000", "Call me when you are free. Nothing urgent.", false))
    @Test fun unknownNumberBank() = assertEquals(Bucket.UPDATES, Sorter.classify("+919444012000", "Your a/c is debited with Rs 400. Avl bal Rs 1000", false))
    @Test fun headerFallback() = assertEquals(Bucket.UPDATES, Sorter.classify("JIOINF", "Hello there", false))
    @Test fun userRuleWins() = assertEquals(Bucket.PEOPLE, Sorter.classify("AD-TRNDKT-P", "sale", false, Bucket.PEOPLE))
    @Test fun codeFromNumberIsUpdate() = assertEquals(Bucket.UPDATES, Sorter.classify("+918000000000", "Your OTP is 123456", false))
}

class SenderTest {
    @Test fun keyMergesHeaders() {
        assertEquals("NOVABK", Sender.key("AX-NOVABK"))
        assertEquals("NOVABK", Sender.key("VM-NOVABK-T"))
        assertEquals("9820041000", Sender.key("+91 98200 41000"))
        assertEquals("9820041000", Sender.key("09820041000"))
    }
    @Test fun business() {
        assertTrue(Sender.isBusiness("AX-NOVABK-T"))
        assertTrue(Sender.isBusiness("56767"))
        assertFalse(Sender.isBusiness("+919820041000"))
        assertFalse(Sender.isBusiness("9820041000"))
    }
}

class MoneyTest {
    @Test fun debit() = assertEquals("Debit ₹1,240", Money.tag("Rs 1,240.00 debited from A/c XX4417 to POWERCO on 18-Dec."))
    @Test fun credit() = assertEquals("Credit ₹1,12,000", Money.tag("INR 1,12,000.00 credited to A/c XX4417 by NEFT"))
    @Test fun none() = assertNull(Money.tag("Hello"))
}
