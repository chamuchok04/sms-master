import `in`.acmpro.smsmaster.core.Banks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BanksTest {
    @Test fun bankFromHeader() {
        assertEquals("HDFC Bank", Banks.of("AX-HDFCBK")?.name)
        assertEquals("State Bank of India", Banks.of("VM-SBIINB-S")?.name)
        assertEquals("ICICI Bank", Banks.of("JD-ICICIT")?.name)
        assertEquals("SBI Card", Banks.of("AD-SBICRD")?.name)
        assertEquals("MYCOOPBK", Banks.of("AD-MYCOOPBK")?.name)   // not on the list, but ends in BK
        assertNull(Banks.of("JM-JIOINF"))
        assertNull(Banks.of("+919876543210"))
    }

    @Test fun balanceAfterDebit() {
        val b = Banks.balance("AX-HDFCBK", "Rs 2,499.00 debited from a/c XX1234 on 17-12-26 to AMAZON. Avl bal Rs 10,000.50")!!
        assertEquals("hdfc", b.bank.key); assertEquals("1234", b.account); assertEquals(1_000_050L, b.amount)
    }

    @Test fun balanceWordings() {
        assertEquals(5_43_210_00L, Banks.balance("VM-SBIINB", "Dear Customer, the available balance in your A/c XX5678 is Rs.5,43,210.00 as on 23-12-2026.")!!.amount)
        assertEquals(1_234_00L, Banks.balance("AD-ICICIB", "Acct XX901 credited with INR 500.00 on 22-Dec-26. AvlBal:INR 1,234.00")!!.amount)
        assertEquals(-250_00L, Banks.balance("AD-KOTAKB", "Your a/c x4321 balance is Rs 250 Dr. Please fund your account.")!!.amount)
        assertEquals("4321", Banks.balance("AD-KOTAKB", "Your a/c x4321 balance is Rs 250 Dr.")!!.account)
    }

    @Test fun notABalance() {
        // Card limits, minimum balance charges on their own, FASTag and promos are left out.
        assertNull(Banks.balance("AD-HDFCBK", "Rs 1,200 spent on HDFC Bank Credit Card xx1111 at SWIGGY. Avl Lmt Rs 88,800"))
        assertNull(Banks.balance("AD-SBIINB", "Rs 500 charged for non-maintenance of minimum balance in a/c XX12."))
        assertNull(Banks.balance("AD-ICICIB", "FASTag balance is Rs 120. Recharge now."))
        assertNull(Banks.balance("AD-HDFCBK-P", "Keep a balance of Rs 10,000 and win rewards!"))
        assertNull(Banks.balance("JM-JIOINF", "Your main balance is Rs 12.50"))
        assertNull(Banks.balance("+919876543210", "Avl bal Rs 10,00,000 in your a/c XX1234"))
    }

    @Test fun minimumBalanceChargeStillReadsRealBalance() {
        val b = Banks.balance("AD-SBIINB", "Rs 500 debited from A/c XX12 for minimum balance charges. Avl Bal Rs 3,210.00")!!
        assertEquals(3_210_00L, b.amount)
    }
}
