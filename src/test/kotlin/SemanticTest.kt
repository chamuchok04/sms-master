import `in`.acmpro.smsmaster.core.Semantic
import `in`.acmpro.smsmaster.core.Tag
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

class SemanticTest {
    private fun tag(body: String, from: String = "VM-HDFCBK-S") = Semantic.of(from, body)?.tag

    @Test fun debitAndCredit() {
        assertEquals(Tag.DEBIT, tag("Rs. 2,450 debited from A/c XX4821 via UPI to Reliance Retail."))
        assertEquals(245000L, Semantic.of("VM-HDFCBK-S", "Rs. 2,450 debited from A/c XX4821 via UPI to Reliance Retail.")?.amount)
        assertEquals(Tag.CREDIT, tag("INR 25,000 credited to A/c XX6729 via NEFT."))
    }

    @Test fun cardPurchaseIsDebit() {
        assertEquals(Tag.DEBIT, tag("Rs 680 spent on your HDFC Bank Credit Card XX4100 at STARBUCKS on 29-12-26."))
    }

    @Test fun billDue() {
        assertEquals(Tag.BILL, tag("Your electricity bill of INR 1,840 is due on 01-01-2027. Pay now to avoid late fee.", "AD-MSEDCL-S"))
    }

    @Test fun otpIsNotMoney() {
        assertEquals(Tag.OTP, tag("842691 is your verification code, valid for 5 minutes. Do not share this code."))
    }

    @Test fun refundFailedReversal() {
        assertEquals(Tag.REFUND, tag("Refund of INR 299 has been credited to your card XX4100."))
        assertEquals(Tag.FAILED, tag("Your UPI transaction of Rs 500 to SWIGGY has failed. Any amount debited will be reversed."))
        assertEquals(Tag.REVERSAL, tag("Rs 500 reversed to your A/c XX4821 for failed txn ref 123456."))
    }

    @Test fun balanceAndLimitAreNotIncome() {
        assertNull(tag("Available credit limit on your card is Rs 1,20,000."))
        assertNull(tag("Reached home. Will call you later.", "+919800000000"))
    }

    @Test fun promotionalHeaderIsOffer() {
        assertEquals(Tag.OFFER, tag("Explore year-end offers and save on your favourite brands.", "VM-MYNTRA-P"))
    }
}
