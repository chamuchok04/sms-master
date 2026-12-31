import `in`.acmpro.smsmaster.core.Spend
import `in`.acmpro.smsmaster.core.Spend.Category
import `in`.acmpro.smsmaster.core.SpendView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 0.8: payee reading and categories, from the ways Indian banks word a debit. Names and numbers are made up. */
class SpendTest {
    private fun payee(body: String) = Spend.payee(body)
    private fun cat(body: String) = Spend.read(body).category

    @Test fun payeeFromUpiWordings() {
        // HDFC UPI
        assertEquals("SWIGGY", payee("Sent Rs.250.00\nFrom HDFC Bank A/C *1234\nTo SWIGGY\nOn 17/12/26\nRef 634512345678\nNot You?\nCall 18002586161/SMS BLOCK UPI to 7308080808"))
        // HDFC older wording with a UPI ID
        assertEquals("swiggy@icici", payee("Rs.250.00 debited from a/c **1234 on 17-12-26 to VPA swiggy@icici (UPI Ref No 634512345678). Not you? Call on 18002586161 to report"))
        // SBI
        assertEquals("ZOMATO", payee("Dear UPI user A/C X1234 debited by 450.0 on date 17Dec26 trf to ZOMATO Refno 634512345678. If not u? call 1800111109. -SBI"))
        // ICICI
        assertEquals("BLINKIT", payee("ICICI Bank Acct XX123 debited for Rs 799.00 on 17-Dec-26; BLINKIT credited. UPI:634512345678. Call 18002662 for dispute. SMS BLOCK 123 to 9215676766."))
        // Axis
        assertEquals("UBER", payee("INR 312.00 debited\nA/c no. XX1234\n17-12-26, 10:11:12\nUPI/P2M/634512345678/UBER INDIA\nNot you? SMS BLOCKUPI Cust ID to 919951860002\nAxis Bank"))
        // Kotak
        assertEquals("ramesh.k@okaxis", payee("Sent Rs.500.00 from Kotak Bank AC X1234 to ramesh.k@okaxis on 17-12-26.UPI Ref 634512345678. Not you, kotak.com/fraud"))
    }

    @Test fun payeeFromCardWordings() {
        assertEquals("SWIGGY", payee("Rs 1,200 spent on HDFC Bank Credit Card xx1111 at SWIGGY on 2026-12-17:20:11:05. Avl Lmt: Rs 88,800. Not you? Call 18002586161"))
        assertEquals("AMAZON PAY", payee("INR 1,250.00 spent using ICICI Bank Card XX1234 on 17-Dec-26 on AMAZON PAY IN. Avl Limit: INR 98,750.00. If not you, call 1800 2662/SMS BLOCK 1234 to 9215676766"))
        assertEquals("INDIAN OIL PETROL PUMP", payee("Rs.2000.00 spent on your SBI Credit Card ending 1234 at INDIAN OIL PETROL PUMP on 17/12/26. Trxn. not done by you? Report at https://sbicard.com/Dispute"))
        assertEquals("DMART", payee("Rs.1,540.00 was spent on your Kotak Debit Card XX1234 at DMART THANE on 17-12-2026. Avl bal Rs 12,000.00"))
    }

    @Test fun payeeFromInfoAndTransfers() {
        assertEquals("BAJAJ FIN", payee("Rs.3,250.00 debited from A/c XX1234 on 05-DEC-26. Info: ACH*BAJAJ FIN. Avl Bal: Rs.20,110.00"))
        assertEquals("ADANI ELECTRICITY", payee("Your A/c XX1234 is debited for Rs.1,870.00 on 10-12-26. Info: BIL*ADANI ELECTRICITY. Avl Bal Rs.8,000"))
        assertEquals("RAJESH SHARMA", payee("Rs 10,000.00 debited from A/c XX1234 on 12-12-26 by IMPS to RAJESH SHARMA. Ref 634512345678. Avl Bal Rs 50,000.00"))
        assertEquals("ATM cash", payee("Rs.2,000 withdrawn at ATM S1AN0001 from A/c XX1234 on 17-12-26. Avl Bal Rs 5,000"))
        assertNull(payee("Rs.500 debited from your A/c XX1234 on 17-12-26. Avl Bal Rs 9,500"))
    }

    @Test fun categories() {
        assertEquals(Category.FOOD, cat("Sent Rs.250.00\nFrom HDFC Bank A/C *1234\nTo SWIGGY\nOn 17/12/26\nRef 634512345678"))
        assertEquals(Category.FOOD, cat("Rs.250.00 debited from a/c **1234 on 17-12-26 to VPA zomato-order@ptybl (UPI Ref No 634512345678)."))
        assertEquals(Category.SHOPPING, cat("Rs 2,499 spent on HDFC Bank Credit Card xx1111 at AMAZON on 2026-12-17:10:11:12."))
        assertEquals(Category.TRAVEL, cat("INR 312.00 debited\nA/c no. XX1234\n17-12-26, 10:11:12\nUPI/P2M/634512345678/UBER INDIA\nAxis Bank"))
        assertEquals(Category.TRAVEL, cat("Rs.1,245.00 debited from A/c XX1234 on 15-12-26. Info: IRCTC. Avl Bal Rs 4,000"))
        assertEquals(Category.FUEL, cat("Rs.2000.00 spent on your SBI Credit Card ending 1234 at INDIAN OIL PETROL PUMP on 17/12/26."))
        assertEquals(Category.FUEL, cat("Rs 1,500.00 spent on Axis Bank Card XX12 at HPCL SAI SERVICE STATION on 16-12-26."))
        assertEquals(Category.BILLS, cat("Your A/c XX1234 is debited for Rs.1,870.00 on 10-12-26. Info: BIL*ADANI ELECTRICITY. Avl Bal Rs.8,000"))
        assertEquals(Category.BILLS, cat("Rs.3,250.00 debited from A/c XX1234 on 05-DEC-26. Info: ACH*BAJAJ FIN. Avl Bal: Rs.20,110.00"))
        assertEquals(Category.BILLS, cat("Sent Rs.299.00 From HDFC Bank A/C *1234 To Airtel Prepaid On 17/12/26 Ref 634512345678"))
        assertEquals(Category.PEOPLE, cat("Rs 10,000.00 debited from A/c XX1234 on 12-12-26 by IMPS to RAJESH SHARMA. Ref 634512345678."))
        assertEquals(Category.PEOPLE, cat("Sent Rs.500.00 from Kotak Bank AC X1234 to 9876543210@ybl on 17-12-26.UPI Ref 634512345678."))
        assertEquals(Category.PEOPLE, cat("INR 800.00 debited\nA/c no. XX1234\n17-12-26\nUPI/P2A/634512345678/SUNITA DEVI\nAxis Bank"))
        assertEquals(Category.OTHERS, cat("Rs.2,000 withdrawn at ATM S1AN0001 from A/c XX1234 on 17-12-26."))
        assertEquals(Category.OTHERS, cat("Rs.500 debited from your A/c XX1234 on 17-12-26. Avl Bal Rs 9,500"))
        assertEquals(Category.OTHERS, cat("Sent Rs.640.00 From HDFC Bank A/C *1234 To SHREE KRISHNA PHARMA On 17/12/26 Ref 634512345678"))
    }

    @Test fun cardBillsAndSelfTransfersAreLeftOut() {
        assertEquals(Spend.Skip.CARD_BILL, Spend.read("Rs.25,000.00 debited from A/c XX1234 on 10-12-26 towards your HDFC Bank Credit Card XX1111 payment. Avl Bal Rs 40,000").skip)
        assertEquals(Spend.Skip.CARD_BILL, Spend.read("Sent Rs.18,450.00 From HDFC Bank A/C *1234 To CRED On 10/12/26 Ref 634512345678").skip)
        assertEquals(Spend.Skip.CARD_BILL, Spend.read("Rs.18,450.00 debited from a/c **1234 on 10-12-26 to VPA cred.club@axisb (UPI Ref No 634512345678).").skip)
        assertEquals(Spend.Skip.SELF, Spend.read("Rs 20,000 debited from A/c XX1234 on 11-12-26. Transferred to your own account XX5678 by IMPS. Ref 634512345678").skip)
        assertEquals(Spend.Skip.SELF, Spend.read("Rs.50,000.00 debited from A/c XX1234 for Fixed Deposit booked on 11-12-26.").skip)
        // The card spend itself counts, even though it names a credit card.
        assertNull(Spend.read("Rs 1,200 spent on HDFC Bank Credit Card xx1111 at SWIGGY on 2026-12-17:20:11:05.", isCardSpend = true).skip)
        assertNull(Spend.read("Sent Rs.250.00 From HDFC Bank A/C *1234 To SWIGGY On 17/12/26 Ref 634512345678").skip)
    }

    @Test fun sentUpiIsADebit() {
        // HDFC and Kotak word UPI debits as "Sent Rs…", with no "debited". Before 0.8 these were missed.
        val m = `in`.acmpro.smsmaster.core.Extract.money("AX-HDFCBK", "Sent Rs.450.00\nFrom HDFC Bank A/C *1234\nTo SWIGGY\nOn 17/12/26\nRef 634512345678\nNot You?\nCall 18002586161", 0L)!!
        assertEquals(`in`.acmpro.smsmaster.core.MoneyEvent.Kind.DEBIT, m.kind); assertEquals(45_000L, m.amount); assertEquals("1234", m.account)
        val k = `in`.acmpro.smsmaster.core.Extract.money("AD-KOTAKB", "Sent Rs.500.00 from Kotak Bank AC X1234 to ramesh.k@okaxis on 17-12-26.UPI Ref 634512345678. Not you, kotak.com/fraud", 0L)!!
        assertEquals(`in`.acmpro.smsmaster.core.MoneyEvent.Kind.DEBIT, k.kind); assertEquals(50_000L, k.amount)
    }

    @Test fun sbiUpiWithoutRupeeSign() {
        val m = `in`.acmpro.smsmaster.core.Extract.money("VM-SBIINB", "Dear UPI user A/C X5678 debited by 780.0 on date 23Dec26 trf to UBER INDIA Refno 634512345671. If not u? call 1800111109. -SBI", 0L)!!
        assertEquals(`in`.acmpro.smsmaster.core.MoneyEvent.Kind.DEBIT, m.kind); assertEquals(78_000L, m.amount)
        assertEquals(Category.TRAVEL, cat("Dear UPI user A/C X5678 debited by 780.0 on date 23Dec26 trf to UBER INDIA Refno 634512345671. -SBI"))
    }

    @Test fun payeeAfterFor() {
        assertEquals("BESCOM", payee("Acct XX901 debited with INR 1,200.00 on 03-Dec-26 for BESCOM. AvlBal:INR 8,450.75"))
        assertEquals(Category.BILLS, cat("Acct XX901 debited with INR 1,200.00 on 03-Dec-26 for BESCOM. AvlBal:INR 8,450.75"))
        assertEquals("BLINKIT", payee("ICICI Bank Acct XX123 debited for Rs 799.00 on 17-Dec-26; BLINKIT credited. UPI:634512345678."))
    }

    @Test fun keyMergesSpellings() {
        assertEquals(Spend.key("SWIGGY"), Spend.key("Swiggy"))
        assertEquals(Spend.key("UBER INDIA"), Spend.key("Uber India"))
        assertEquals("swiggy@icici", Spend.key("SWIGGY@ICICI"))
    }

    private fun item(id: Long, payee: String?, c: Category, amount: Long, date: Long, skip: Spend.Skip? = null) =
        SpendView.Item(id, payee, c, skip, amount, date)

    @Test fun monthSlicesAndPayees() {
        val dec = 1_000_000L; val jan = 2_000_000L; val feb = 3_000_000L
        val items = listOf(
            item(1, "SWIGGY", Category.FOOD, 500_00, dec + 1),
            item(2, "SWIGGY", Category.FOOD, 300_00, dec + 2),
            item(3, "AMAZON", Category.SHOPPING, 2_000_00, dec + 3),
            item(4, "CRED", Category.OTHERS, 18_000_00, dec + 4, Spend.Skip.CARD_BILL),
            item(5, "SWIGGY", Category.FOOD, 200_00, 500_000),          // the month before
            item(6, "UBER", Category.TRAVEL, 100_00, jan + 1))          // the month after
        val m = SpendView.month(items, dec, jan)
        assertEquals(2_800_00L, m.total)
        assertEquals(listOf(Category.SHOPPING, Category.FOOD), m.slices.map { it.category })
        assertEquals(1, m.leftOut.size)
        assertEquals(3, m.count)
        val top = SpendView.payees(items, 0, dec, jan)
        assertEquals(listOf("AMAZON", "SWIGGY"), top.map { it.name })
        assertEquals(800_00L, top[1].thisMonth); assertEquals(200_00L, top[1].lastMonth); assertEquals(2, top[1].count)
        assertTrue(SpendView.payees(items, jan, feb, feb + 1).isEmpty())
    }

    @Test fun reTagWins() {
        val tags = mapOf(Spend.key("SHREE KRISHNA PHARMA") to "bills")
        assertEquals(Category.BILLS, SpendView.category("Shree Krishna Pharma", "others", tags))
        assertEquals(Category.FOOD, SpendView.category("SWIGGY", "food", tags))
        assertEquals(Category.OTHERS, SpendView.category(null, null, tags))
    }

    @Test fun percentsAddUpTo100() {
        val s = listOf(SpendView.Slice(Category.FOOD, 1, emptyList()), SpendView.Slice(Category.TRAVEL, 1, emptyList()), SpendView.Slice(Category.FUEL, 1, emptyList()))
        assertEquals(100, SpendView.percents(s).sum())
    }
}
