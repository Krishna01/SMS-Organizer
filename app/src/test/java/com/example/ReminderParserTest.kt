package com.example

import com.example.domain.ReminderParser
import com.example.domain.ReminderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ReminderParserTest {

    private val refTimestamp: Long = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, 11, 10, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test
    fun parsesIrctcTrainTicketWithPnrRouteDateAndTime() {
        val sms = "IRCTC: PNR: 4521897634, Train No. 12952, NDLS to BCT, DOJ: 18-Dec-2026, Dep: 16:55 hrs, Coach B2, Fare Rs. 2,140."
        val parsed = ReminderParser.parse(
            address = "AD-IRCTCi",
            displayName = "AD-IRCTCi",
            body = sms,
            referenceTimestamp = refTimestamp
        )

        assertNotNull(parsed)
        assertEquals(ReminderType.TRAVEL_TRAIN, parsed!!.type)
        assertEquals("4521897634", parsed.pnr)
        assertEquals("NDLS", parsed.fromLocation)
        assertEquals("BCT", parsed.toLocation)
        assertEquals("16:55", parsed.journeyTimeDisplay)
        assertEquals("₹2,140", parsed.amountDisplay)

        val cal = Calendar.getInstance().apply { timeInMillis = parsed.dueTimestamp }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, cal.get(Calendar.MONTH))
        assertEquals(18, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(16, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(55, cal.get(Calendar.MINUTE))
    }

    @Test
    fun parsesRedBusTicketWithFromToAnd12hTime() {
        val sms = "redBus Ticket Confirmed! Booking ID RB889912. Bus from Bengaluru to Hyderabad on 20/12/26 at 9:30 PM. Seat L4. Fare INR 1,250."
        val parsed = ReminderParser.parse(
            address = "VM-REDBUS",
            displayName = "redBus",
            body = sms,
            referenceTimestamp = refTimestamp
        )

        assertNotNull(parsed)
        assertEquals(ReminderType.TRAVEL_BUS, parsed!!.type)
        assertEquals("RB889912", parsed.pnr)
        assertEquals("Bengaluru", parsed.fromLocation)
        assertEquals("Hyderabad", parsed.toLocation)
        assertEquals("9:30 PM", parsed.journeyTimeDisplay)
        assertEquals("₹1,250", parsed.amountDisplay)

        val cal = Calendar.getInstance().apply { timeInMillis = parsed.dueTimestamp }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, cal.get(Calendar.MONTH))
        assertEquals(20, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(21, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, cal.get(Calendar.MINUTE))
    }

    @Test
    fun parsesCreditCardTotalAndMinDue() {
        val sms = "HDFC Bank Credit Card ending XX4598 statement generated. Total Amt Due: Rs. 24,560.50. Min Amt Due: Rs. 1,230.00. Due Date: 28-Dec-2026."
        val parsed = ReminderParser.parse(
            address = "AD-HDFCBK",
            displayName = "HDFC Bank",
            body = sms,
            referenceTimestamp = refTimestamp
        )

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_CREDIT_CARD, parsed!!.type)
        assertTrue(parsed.type.isBill)
        assertEquals("₹24,560.50", parsed.amountDisplay)
        assertEquals("₹1,230.00", parsed.minDueDisplay)
        assertTrue(parsed.title.contains("HDFC"))

        val cal = Calendar.getInstance().apply { timeInMillis = parsed.dueTimestamp }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, cal.get(Calendar.MONTH))
        assertEquals(28, cal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun parsesElectricityWaterGasBroadbandMobileAndDthBills() {
        val electricity = ReminderParser.parse(
            address = "VK-BESCOM",
            displayName = "BESCOM",
            body = "Your BESCOM electricity bill of ₹1,845 is generated. Pay on or before 22/12/26 to avoid late fee.",
            referenceTimestamp = refTimestamp
        )
        assertEquals(ReminderType.BILL_ELECTRICITY, electricity?.type)
        assertEquals("₹1,845", electricity?.amountDisplay)

        val water = ReminderParser.parse(
            address = "VM-BWSSB",
            displayName = "BWSSB",
            body = "BWSSB Water bill of Rs. 420 is due on 24-Dec-2026.",
            referenceTimestamp = refTimestamp
        )
        assertEquals(ReminderType.BILL_WATER, water?.type)
        assertEquals("₹420", water?.amountDisplay)

        val gas = ReminderParser.parse(
            address = "AD-IGLGAS",
            displayName = "IGL",
            body = "Your IGL piped gas bill of INR 980.00 has due date 27/12/2026.",
            referenceTimestamp = refTimestamp
        )
        assertEquals(ReminderType.BILL_GAS, gas?.type)
        assertEquals("₹980.00", gas?.amountDisplay)

        val broadband = ReminderParser.parse(
            address = "AX-JIOFIB",
            displayName = "JioFiber",
            body = "JioFiber Broadband bill of ₹1,178.82 is ready. Last date to pay: 30-Dec-2026.",
            referenceTimestamp = refTimestamp
        )
        assertEquals(ReminderType.BILL_BROADBAND, broadband?.type)
        assertEquals("₹1,178.82", broadband?.amountDisplay)

        val mobile = ReminderParser.parse(
            address = "AD-AIRTEL",
            displayName = "Airtel",
            body = "Airtel postpaid bill of Rs. 599 is due by 19/12/26.",
            referenceTimestamp = refTimestamp
        )
        assertEquals(ReminderType.BILL_MOBILE, mobile?.type)
        assertEquals("₹599", mobile?.amountDisplay)

        val dth = ReminderParser.parse(
            address = "VM-TATPLY",
            displayName = "Tata Play",
            body = "Your Tata Play DTH account recharge of ₹350 expires on 21-Dec-2026.",
            referenceTimestamp = refTimestamp
        )
        assertEquals(ReminderType.BILL_DTH, dth?.type)
        assertEquals("₹350", dth?.amountDisplay)
    }

    @Test
    fun ignoresOtpAndPaymentConfirmationAndPromoSpam() {
        val otpSms = ReminderParser.parse(
            address = "AD-HDFCBK",
            displayName = "HDFC",
            body = "834921 is your OTP for HDFC Credit Card bill payment of Rs. 5,000 on 15-Dec-2026. Do not share.",
            referenceTimestamp = refTimestamp
        )
        assertNull(otpSms)

        val paidSms = ReminderParser.parse(
            address = "AD-HDFCBK",
            displayName = "HDFC",
            body = "Thank you for your payment of Rs. 12,000 received on 15-Dec-2026 towards your HDFC Credit Card.",
            referenceTimestamp = refTimestamp
        )
        assertNull(paidSms)

        val promoSms = ReminderParser.parse(
            address = "VM-PROMO-P",
            displayName = "CardOffer",
            body = "Pre-approved Credit Card with Rs. 2,00,000 limit! Apply now before 31-Dec-2026.",
            referenceTimestamp = refTimestamp
        )
        assertNull(promoSms)
    }
}
