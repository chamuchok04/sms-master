import `in`.acmpro.smsmaster.core.LinkCheck
import `in`.acmpro.smsmaster.core.LinkCheck.Level
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkCheckTest {
    private val bank = LinkCheck.From("AX-HDFCBK", false)
    private val stranger = LinkCheck.From("+919812345678", false)
    private val friend = LinkCheck.From("+919812345678", true)

    @Test fun findsLinks() {
        val f = LinkCheck.find("Pay Rs.500 at https://hdfcbank.com/pay. Or bit.ly/3xYz9. Ref a/c.No 12.").map { it.second }
        assertEquals(listOf("https://hdfcbank.com/pay", "bit.ly/3xYz9"), f)
    }

    @Test fun ownSitesAreFine() {
        assertEquals(Level.OK, LinkCheck.check("https://www.hdfcbank.com/personal/pay", "Pay your bill", bank).level)
        assertEquals(Level.OK, LinkCheck.check("https://sbi.bank.in/kyc", "Update KYC today", bank).level)
        assertEquals(Level.OK, LinkCheck.check("https://www.incometax.gov.in", "Refund pending", stranger).level)
        assertEquals(Level.OK, LinkCheck.check("amzn.in/d/abc", "Your order shipped", LinkCheck.From("AD-AMAZON", false)).level)
        assertEquals("hdfcbank.com", LinkCheck.check("https://netbanking.hdfcbank.com/x").site)
    }

    @Test fun lookalikes() {
        val r = LinkCheck.check("http://hdfc-kyc-update.xyz/login", "Your account will be blocked. Update KYC now", stranger)
        assertEquals(Level.DANGER, r.level)
        assertTrue(r.reasons.toString(), r.reasons.any { it.contains("HDFC Bank") })
        assertEquals(Level.DANGER, LinkCheck.check("https://sb1-yono.in/verify").level)
        assertEquals(Level.DANGER, LinkCheck.check("https://flipkrat.com/offer").level)
        assertEquals(Level.DANGER, LinkCheck.check("https://amaz0n-rewards.in/claim").level)
    }

    @Test fun strongSigns() {
        assertEquals(Level.DANGER, LinkCheck.check("http://103.21.44.9/pay").level)
        assertEquals(Level.DANGER, LinkCheck.check("https://hdfcbank.com@evil.ru/x").level)
        assertEquals("evil.ru", LinkCheck.check("https://hdfcbank.com@evil.ru/x").site)
        assertEquals(Level.DANGER, LinkCheck.check("https://xn--hdfcbnk-9za.com").level)
        assertEquals(Level.DANGER, LinkCheck.check("https://files.example.com/Bank-KYC.apk").level)
    }

    @Test fun weakSignsAddUp() {
        // A short link from a bank's own sender: worth a look, not a scam on its own.
        assertEquals(Level.CAUTION, LinkCheck.check("bit.ly/3xYz9", "Your statement is ready", bank).level)
        // A short link from an unknown number with a threat: two signs.
        assertEquals(Level.DANGER, LinkCheck.check("bit.ly/3xYz9", "Electricity will be disconnected tonight. Pay now", stranger).level)
        assertEquals(Level.CAUTION, LinkCheck.check("https://shop.example.top/", "New arrivals", LinkCheck.From("AD-SHOPPY", false)).level)
        // A friend sending an ordinary link: nothing to flag.
        assertEquals(Level.OK, LinkCheck.check("https://example.com/photos", "Pics from Sunday", friend).level)
        // A personal number with a link: one sign.
        assertEquals(Level.CAUTION, LinkCheck.check("https://example.com/photos", "Pics from Sunday", stranger).level)
    }

    @Test fun ordinaryWordsAreNotBrands() {
        assertEquals(Level.OK, LinkCheck.check("https://praxis.com/blog").level)
        assertEquals(Level.OK, LinkCheck.check("https://license.example.com").level)
        assertEquals(Level.OK, LinkCheck.check("https://bobsburgers.com").level)
    }

    @Test fun worstOfMessage() {
        val w = LinkCheck.worst("Track: https://www.bluedart.com/track or claim prize at http://bluedart-delivery.xyz", stranger)!!
        assertEquals(Level.DANGER, w.level)
        assertEquals("bluedart-delivery.xyz", w.site)
    }
}
