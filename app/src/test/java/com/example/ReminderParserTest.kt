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

    private fun assertDueDate(
        dueTimestamp: Long,
        expectedYear: Int,
        expectedMonthZeroBased: Int,
        expectedDay: Int,
        expectedHour: Int? = null,
        expectedMinute: Int? = null
    ) {
        val cal = Calendar.getInstance().apply { timeInMillis = dueTimestamp }
        assertEquals("year", expectedYear, cal.get(Calendar.YEAR))
        assertEquals("month", expectedMonthZeroBased, cal.get(Calendar.MONTH))
        assertEquals("day", expectedDay, cal.get(Calendar.DAY_OF_MONTH))
        if (expectedHour != null) {
            assertEquals("hour", expectedHour, cal.get(Calendar.HOUR_OF_DAY))
        }
        if (expectedMinute != null) {
            assertEquals("minute", expectedMinute, cal.get(Calendar.MINUTE))
        }
    }

    // -------------------------------------------------------------------------
    // 1. IRCTC Booking & Chart-Prepared SMS
    // -------------------------------------------------------------------------

    @Test
    fun irctc_bookingStandardFormat_parsesPnrRouteDateAndTime() {
        val sms = "IRCTC: PNR: 4521897634, Train No. 12952, NDLS to BCT, DOJ: 18-Dec-2026, Dep: 16:55 hrs, Coach B2, Fare Rs. 2,140."
        val parsed = ReminderParser.parse("AD-IRCTCi", "IRCTC", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.TRAVEL_TRAIN, parsed!!.type)
        assertEquals("4521897634", parsed.pnr)
        assertEquals("NDLS", parsed.fromLocation)
        assertEquals("BCT", parsed.toLocation)
        assertEquals("16:55", parsed.journeyTimeDisplay)
        assertEquals("₹2,140", parsed.amountDisplay)
        assertTrue(parsed.title.contains("12952"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 18, 16, 55)
    }

    @Test
    fun irctc_compactBookingSms_parsesTrainColonHyphenRouteAndNumericDoj() {
        val sms = "PNR:8234567890,TRAIN:12627,DOJ:22-12-26,3A,SBC-NDLS,Dep:19:20,RAVI,B4 32,Fare Rs.2,485."
        val parsed = ReminderParser.parse("VM-IRCTCi", "IRCTC", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.TRAVEL_TRAIN, parsed!!.type)
        assertEquals("8234567890", parsed.pnr)
        assertEquals("SBC", parsed.fromLocation)
        assertEquals("NDLS", parsed.toLocation)
        assertEquals("19:20", parsed.journeyTimeDisplay)
        assertEquals("₹2,485", parsed.amountDisplay)
        assertTrue(parsed.title.contains("12627"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 22, 19, 20)
    }

    @Test
    fun irctc_chartPreparedSms_parsesPnrTrnCoachAndDepTime() {
        val sms = "Chart Prepared for PNR:4521897634, Trn:12952, DOJ:18-Dec-2026, 3A, NDLS-BCT, Dep:16:55, Coach:B2, Berth:45(LB). Wish you a happy journey! -IRCTC"
        val parsed = ReminderParser.parse("AD-IRCTCi", "IRCTC", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.TRAVEL_TRAIN, parsed!!.type)
        assertEquals("4521897634", parsed.pnr)
        assertEquals("NDLS", parsed.fromLocation)
        assertEquals("BCT", parsed.toLocation)
        assertEquals("16:55", parsed.journeyTimeDisplay)
        assertTrue(parsed.title.contains("12952"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 18, 16, 55)
    }

    // -------------------------------------------------------------------------
    // 2. redBus & Other Bus Tickets
    // -------------------------------------------------------------------------

    @Test
    fun redBus_ticketConfirmed_parsesBookingIdRouteAnd12hTime() {
        val sms = "redBus Ticket Confirmed! Booking ID RB889912. Bus from Bengaluru to Hyderabad on 20/12/26 at 9:30 PM. Seat L4. Fare INR 1,250."
        val parsed = ReminderParser.parse("VM-REDBUS", "redBus", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.TRAVEL_BUS, parsed!!.type)
        assertEquals("RB889912", parsed.pnr)
        assertEquals("Bengaluru", parsed.fromLocation)
        assertEquals("Hyderabad", parsed.toLocation)
        assertEquals("9:30 PM", parsed.journeyTimeDisplay)
        assertEquals("₹1,250", parsed.amountDisplay)
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 20, 21, 30)
    }

    @Test
    fun abhiBusVrl_ticketWithTin_parsesTinRouteAnd24hTime() {
        val sms = "AbhiBus: Ticket Confirmed! TIN: AB9876543, VRL Travels from Pune to Goa on 24-12-2026 at 22:15. Boarding Point: Swargate. Seat U5. Fare Rs. 1,450."
        val parsed = ReminderParser.parse("AD-ABHIBS", "AbhiBus", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.TRAVEL_BUS, parsed!!.type)
        assertEquals("AB9876543", parsed.pnr)
        assertEquals("Pune", parsed.fromLocation)
        assertEquals("Goa", parsed.toLocation)
        assertEquals("22:15", parsed.journeyTimeDisplay)
        assertEquals("₹1,450", parsed.amountDisplay)
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 24, 22, 15)
    }

    @Test
    fun ksrtc_airavatBusTicket_parsesPnrRouteAndMorningTime() {
        val sms = "KSRTC Ticket Confirmed. PNR: K12345678, Route: Mysuru-Bengaluru, DOJ: 21-Dec-2026, Dep: 7:15 AM, Seat: 12, Fare Rs. 480."
        val parsed = ReminderParser.parse("VK-KSRTCB", "KSRTC", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.TRAVEL_BUS, parsed!!.type)
        assertEquals("K12345678", parsed.pnr)
        assertEquals("Mysuru", parsed.fromLocation)
        assertEquals("Bengaluru", parsed.toLocation)
        assertEquals("7:15 AM", parsed.journeyTimeDisplay)
        assertEquals("₹480", parsed.amountDisplay)
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 21, 7, 15)
    }

    // -------------------------------------------------------------------------
    // 3. Indian Credit Card Statements (HDFC, ICICI, SBI, Axis, Kotak)
    // -------------------------------------------------------------------------

    @Test
    fun hdfcCreditCard_parsesTotalMinDueAndDueDate() {
        val sms = "HDFC Bank Credit Card ending XX4598 statement generated. Total Amt Due: Rs. 24,560.50. Min Amt Due: Rs. 1,230.00. Due Date: 28-Dec-2026."
        val parsed = ReminderParser.parse("AD-HDFCBK", "HDFC Bank", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_CREDIT_CARD, parsed!!.type)
        assertTrue(parsed.type.isBill)
        assertEquals("₹24,560.50", parsed.amountDisplay)
        assertEquals("₹1,230.00", parsed.minDueDisplay)
        assertTrue(parsed.title.contains("HDFC"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 28)
    }

    @Test
    fun iciciCreditCard_statementPeriodAndPayBy_picksDueDateNotStatementDate() {
        val sms = "ICICI Bank Credit Card XX9012 statement for 15-Nov-2026 to 14-Dec-2026 generated. Total Amt Due is INR 14,890.00, Min Amt Due INR 745.00. Pay by 02-Jan-2027."
        val parsed = ReminderParser.parse("AX-ICICIB", "ICICI Bank", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_CREDIT_CARD, parsed!!.type)
        assertEquals("₹14,890.00", parsed.amountDisplay)
        assertEquals("₹745.00", parsed.minDueDisplay)
        assertTrue(parsed.title.contains("ICICI"))
        assertDueDate(parsed.dueTimestamp, 2027, Calendar.JANUARY, 2)
    }

    @Test
    fun sbiCard_dueDateIsAndIgnoreIfAlreadyPaid_parsesCorrectly() {
        val sms = "SBI Card XX3456: Total Amt Due is Rs. 11,250.00, Min Amt Due is Rs. 563.00. Payment due date is 04/01/2027. Ignore if already paid."
        val parsed = ReminderParser.parse("VM-SBICRD", "SBI Card", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_CREDIT_CARD, parsed!!.type)
        assertEquals("₹11,250.00", parsed.amountDisplay)
        assertEquals("₹563.00", parsed.minDueDisplay)
        assertTrue(parsed.title.contains("SBI"))
        assertDueDate(parsed.dueTimestamp, 2027, Calendar.JANUARY, 4)
    }

    @Test
    fun axisCreditCard_generatedOnBeforePayBy_picksPayByDate() {
        val sms = "Axis Bank Credit Card XX7788 statement generated on 11-Dec-2026. Total Amt Due Rs 8,420.50. Min Amt Due Rs 425.00. Please pay by 31-Dec-2026."
        val parsed = ReminderParser.parse("AD-AXISBK", "Axis Bank", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_CREDIT_CARD, parsed!!.type)
        assertEquals("₹8,420.50", parsed.amountDisplay)
        assertEquals("₹425.00", parsed.minDueDisplay)
        assertTrue(parsed.title.contains("Axis"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 31)
    }

    @Test
    fun kotakCreditCard_parsesTotalMinDueAndPayByShortYear() {
        val sms = "Kotak Card XX6611 statement ready: Total Amt Due Rs. 15,300, Min Amt Due Rs. 765. Pay by 29-Dec-26 to avoid late payment fee."
        val parsed = ReminderParser.parse("VM-KOTAKB", "Kotak Bank", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_CREDIT_CARD, parsed!!.type)
        assertEquals("₹15,300", parsed.amountDisplay)
        assertEquals("₹765", parsed.minDueDisplay)
        assertTrue(parsed.title.contains("Kotak"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 29)
    }

    // -------------------------------------------------------------------------
    // 4. Electricity Bills (BESCOM, TSSPDCL, APSPDCL, MSEDCL)
    // -------------------------------------------------------------------------

    @Test
    fun bescomElectricityBill_parsesAmountProviderAndDueDate() {
        val sms = "Your BESCOM electricity bill for Account ID 1234567890 of ₹1,845 is generated. Pay on or before 22/12/26 to avoid late fee."
        val parsed = ReminderParser.parse("VK-BESCOM", "BESCOM", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_ELECTRICITY, parsed!!.type)
        assertEquals("₹1,845", parsed.amountDisplay)
        assertTrue(parsed.title.contains("BESCOM"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 22)
    }

    @Test
    fun tsspdclElectricityBill_parsesDueDateBeforeFineDate() {
        val sms = "Dear Consumer, TSSPDCL Electricity Bill for USC No 102938475 is Rs.2,340/- for Dec-2026. Due Date: 25-12-2026. Last Date with fine: 09-01-2027."
        val parsed = ReminderParser.parse("AD-TSSPDL", "TSSPDCL", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_ELECTRICITY, parsed!!.type)
        assertEquals("₹2,340", parsed.amountDisplay)
        assertTrue(parsed.title.contains("TSSPDCL"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 25)
    }

    @Test
    fun apspdclElectricityBill_withoutWordElectricity_parsesProviderAndDueDate() {
        val sms = "APSPDCL: Your bill for SC No 0412345678901 is Rs. 1,620. Due date 26-Dec-2026. Pay online via APSPDCL app."
        val parsed = ReminderParser.parse("VM-APSPDL", "APSPDCL", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_ELECTRICITY, parsed!!.type)
        assertEquals("₹1,620", parsed.amountDisplay)
        assertTrue(parsed.title.contains("APSPDCL"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 26)
    }

    @Test
    fun msedclElectricityBill_withPromptPaymentDiscount_parsesBillNotPromo() {
        val sms = "MSEDCL: Consumer No 170012345678, Bill Month Dec-2026, Bill Amt Rs. 3,180, Due Date 23-Dec-2026. Pay before due date for prompt payment discount."
        val parsed = ReminderParser.parse("AX-MSEDCL", "MSEDCL", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_ELECTRICITY, parsed!!.type)
        assertEquals("₹3,180", parsed.amountDisplay)
        assertTrue(parsed.title.contains("MSEDCL"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 23)
    }

    // -------------------------------------------------------------------------
    // 5. Water & Gas (PNG / LPG) Bills
    // -------------------------------------------------------------------------

    @Test
    fun bwssbWaterBill_parsesAmountAndDueDate() {
        val sms = "BWSSB Water bill for RR No W123456 of Rs. 420 is due on 24-Dec-2026."
        val parsed = ReminderParser.parse("VM-BWSSB", "BWSSB", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_WATER, parsed!!.type)
        assertEquals("₹420", parsed.amountDisplay)
        assertTrue(parsed.title.contains("BWSSB"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 24)
    }

    @Test
    fun hmwssbWaterBill_parsesWaterChargesAndDueBy() {
        val sms = "HMWSSB: Dear Consumer, Water charges bill of Rs. 680 for CAN 612345678 is due by 27/12/2026."
        val parsed = ReminderParser.parse("AD-HMWSSB", "HMWSSB", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_WATER, parsed!!.type)
        assertEquals("₹680", parsed.amountDisplay)
        assertTrue(parsed.title.contains("HMWSSB"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 27)
    }

    @Test
    fun iglPngGasBill_parsesAmountAndDueDate() {
        val sms = "IGL: Your PNG bill for BP No 4001234567 of INR 980.00 is generated. Pay on or before 27/12/2026 to avoid late charges."
        val parsed = ReminderParser.parse("AD-IGLGAS", "IGL", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_GAS, parsed!!.type)
        assertEquals("₹980.00", parsed.amountDisplay)
        assertTrue(parsed.title.contains("IGL"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 27)
    }

    @Test
    fun mglPipedGasBill_parsesAmountAndDueDate() {
        val sms = "Mahanagar Gas: Piped Gas bill of Rs. 1,120.50 for CA No 1200456789 is due on 29-Dec-2026."
        val parsed = ReminderParser.parse("VM-MGLGAS", "MGL", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_GAS, parsed!!.type)
        assertEquals("₹1,120.50", parsed.amountDisplay)
        assertTrue(parsed.title.contains("MGL"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 29)
    }

    @Test
    fun indaneLpgRefill_parsesCylinderDeliveryDateAndAmount() {
        val sms = "Indane: Your LPG cylinder refill order #987654 of Rs. 803.00 is scheduled for delivery on 19-Dec-2026. Pay via UPI or cash."
        val parsed = ReminderParser.parse("AD-INDANE", "Indane", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_GAS, parsed!!.type)
        assertEquals("₹803.00", parsed.amountDisplay)
        assertTrue(parsed.title.contains("Indane"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 19)
    }

    // -------------------------------------------------------------------------
    // 6. Broadband (ACT, Airtel Xstream, JioFiber), Mobile & DTH (Tata Play, Airtel DTH)
    // -------------------------------------------------------------------------

    @Test
    fun actFibernetBroadband_parsesAmountAndDueDate() {
        val sms = "ACT Fibernet: Your broadband bill for A/c 1020304050 of Rs. 1,075.00 is generated. Due date: 25-Dec-2026."
        val parsed = ReminderParser.parse("AD-ACTFIB", "ACT Fibernet", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_BROADBAND, parsed!!.type)
        assertEquals("₹1,075.00", parsed.amountDisplay)
        assertTrue(parsed.title.contains("ACT"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 25)
    }

    @Test
    fun airtelXstreamFiber_parsesBroadbandBillAndPayBy() {
        val sms = "Airtel Xstream Fiber: Your bill of Rs. 942.82 for DSL ID 0801234567 is generated on 12-Dec-2026. Pay by 26-Dec-2026 to enjoy uninterrupted Wi-Fi."
        val parsed = ReminderParser.parse("AD-AIRTEL", "Airtel", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_BROADBAND, parsed!!.type)
        assertEquals("₹942.82", parsed.amountDisplay)
        assertTrue(parsed.title.contains("Airtel"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 26)
    }

    @Test
    fun jioFiberBroadband_lastDateToPayIs_parsesCorrectly() {
        val sms = "JioFiber: Your postpaid bill of ₹1,178.82 for JioFiber ID 299123456789 is ready. Last date to pay is 30-Dec-2026."
        val parsed = ReminderParser.parse("AX-JIOFIB", "JioFiber", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_BROADBAND, parsed!!.type)
        assertEquals("₹1,178.82", parsed.amountDisplay)
        assertTrue(parsed.title.contains("JioFiber"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 30)
    }

    @Test
    fun tataPlayDth_parsesExpiryDateAndAmount() {
        val sms = "Tata Play: Your DTH account 1098765432 recharge of ₹350 expires on 21-Dec-2026. Recharge now to avoid interruption."
        val parsed = ReminderParser.parse("VM-TATPLY", "Tata Play", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_DTH, parsed!!.type)
        assertEquals("₹350", parsed.amountDisplay)
        assertTrue(parsed.title.contains("Tata Play"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 21)
    }

    @Test
    fun airtelDth_parsesExpiryDateAndAmount() {
        val sms = "Airtel DTH: Your Digital TV pack for Customer ID 3012345678 expires on 23-Dec-2026. Recharge with Rs. 420 before 23-Dec-2026."
        val parsed = ReminderParser.parse("AD-AIRDTH", "Airtel DTH", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_DTH, parsed!!.type)
        assertEquals("₹420", parsed.amountDisplay)
        assertTrue(parsed.title.contains("Airtel"))
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 23)
    }

    @Test
    fun airtelPostpaidMobile_parsesBillAndDueBy() {
        val sms = "Airtel postpaid bill of Rs. 599 is due by 19/12/26."
        val parsed = ReminderParser.parse("AD-AIRTEL", "Airtel", sms, refTimestamp)

        assertNotNull(parsed)
        assertEquals(ReminderType.BILL_MOBILE, parsed!!.type)
        assertEquals("₹599", parsed.amountDisplay)
        assertDueDate(parsed.dueTimestamp, 2026, Calendar.DECEMBER, 19)
    }

    // -------------------------------------------------------------------------
    // 7. Negative Tests — OTPs
    // -------------------------------------------------------------------------

    @Test
    fun negative_bankBillPaymentOtp_returnsNull() {
        val sms = "834921 is your OTP for HDFC Credit Card bill payment of Rs. 5,000 on 15-Dec-2026. Do not share."
        assertNull(ReminderParser.parse("AD-HDFCBK", "HDFC Bank", sms, refTimestamp))
    }

    @Test
    fun negative_irctcLoginOtp_returnsNull() {
        val sms = "Your IRCTC verification OTP is 642910 for login on 18-Dec-2026. Valid for 10 mins."
        assertNull(ReminderParser.parse("AD-IRCTCi", "IRCTC", sms, refTimestamp))
    }

    @Test
    fun negative_bescomBillPaymentOtp_returnsNull() {
        val sms = "Use 482910 as OTP to complete your BESCOM electricity bill payment of Rs. 1,845 on 22-Dec-2026."
        assertNull(ReminderParser.parse("VK-BESCOM", "BESCOM", sms, refTimestamp))
    }

    // -------------------------------------------------------------------------
    // 8. Negative Tests — Promotional "offers due soon" SMS
    // -------------------------------------------------------------------------

    @Test
    fun negative_promoCreditCardOfferDueSoon_returnsNull() {
        val sms = "Special festive offer due soon! Get Rs. 500 cashback on HDFC Credit Card spend before 31-Dec-2026. T&C apply."
        assertNull(ReminderParser.parse("VM-HDFCBK-P", "HDFC Offers", sms, refTimestamp))
    }

    @Test
    fun negative_promoBroadbandOfferDueSoon_returnsNull() {
        val sms = "Hurry! Exclusive broadband offer due soon — upgrade to Airtel Xstream Fiber at Rs. 799 before 25-Dec-2026."
        assertNull(ReminderParser.parse("AD-AIRTEL-P", "Airtel", sms, refTimestamp))
    }

    @Test
    fun negative_promoRedBusDiscountOffer_returnsNull() {
        val sms = "Limited time offer expires on 28-Dec-2026! Book redBus tickets and save Rs. 250 using code FESTIVE."
        assertNull(ReminderParser.parse("VM-REDBUS-P", "redBus", sms, refTimestamp))
    }

    @Test
    fun negative_promoTataPlayOfferDueSoon_returnsNull() {
        val sms = "Big festive offer due soon on Tata Play DTH! Recharge with Rs. 350 before 30-Dec-2026 and get 20% off."
        assertNull(ReminderParser.parse("VM-TATPLY-P", "Tata Play", sms, refTimestamp))
    }

    @Test
    fun negative_promoPreApprovedCard_returnsNull() {
        val sms = "Pre-approved Credit Card with Rs. 2,00,000 limit! Apply now before 31-Dec-2026."
        assertNull(ReminderParser.parse("VM-PROMO-P", "CardOffer", sms, refTimestamp))
    }

    // -------------------------------------------------------------------------
    // 9. Negative Tests — "Payment received" confirmations
    // -------------------------------------------------------------------------

    @Test
    fun negative_creditCardPaymentReceived_returnsNull() {
        val sms = "Thank you for your payment of Rs. 12,000 received on 15-Dec-2026 towards your HDFC Credit Card."
        assertNull(ReminderParser.parse("AD-HDFCBK", "HDFC Bank", sms, refTimestamp))
    }

    @Test
    fun negative_bescomElectricityPaymentReceived_returnsNull() {
        val sms = "Payment of Rs. 1,845.00 received for your BESCOM electricity bill on 18-Dec-2026. Ref No 998877."
        assertNull(ReminderParser.parse("VK-BESCOM", "BESCOM", sms, refTimestamp))
    }

    @Test
    fun negative_jioFiberWeHaveReceivedAmount_returnsNull() {
        val sms = "We have received Rs. 1,178.82 towards your JioFiber broadband bill on 19-Dec-2026. Receipt sent to email."
        assertNull(ReminderParser.parse("AX-JIOFIB", "JioFiber", sms, refTimestamp))
    }

    @Test
    fun negative_tataPlayDthPaymentCredited_returnsNull() {
        val sms = "Payment Received! Rs. 350 credited to your Tata Play DTH account on 17-Dec-2026. Recharge successful."
        assertNull(ReminderParser.parse("VM-TATPLY", "Tata Play", sms, refTimestamp))
    }

    // -------------------------------------------------------------------------
    // 10. Negative Tests — Balance alerts
    // -------------------------------------------------------------------------

    @Test
    fun negative_bankAccountAvailableBalanceAlert_returnsNull() {
        val sms = "HDFC Bank: Avl Bal in A/c XX1234 on 18-Dec-2026 is INR 45,230.50. Credit Card linked limit Rs. 1,50,000."
        assertNull(ReminderParser.parse("AD-HDFCBK", "HDFC Bank", sms, refTimestamp))
    }

    @Test
    fun negative_creditCardAvailableLimitBalanceAlert_returnsNull() {
        val sms = "ICICI Bank: Your Credit Card XX9012 available credit limit is Rs. 1,25,000.00 as on 18-Dec-2026."
        assertNull(ReminderParser.parse("AX-ICICIB", "ICICI Bank", sms, refTimestamp))
    }

    @Test
    fun negative_dthAccountBalanceAlert_returnsNull() {
        val sms = "Tata Play: Your DTH account balance is Rs. 45.20 as on 18-Dec-2026. Recharge anytime on the Tata Play app."
        assertNull(ReminderParser.parse("VM-TATPLY", "Tata Play", sms, refTimestamp))
    }

    @Test
    fun negative_creditCardSpendTransactionAlert_returnsNull() {
        val sms = "Axis Bank: Rs. 2,499.00 spent on your Credit Card XX7788 at AMAZON on 18-Dec-2026. Avl limit Rs. 84,500."
        assertNull(ReminderParser.parse("AD-AXISBK", "Axis Bank", sms, refTimestamp))
    }

    @Test
    fun amountParsing_handlesPlainAndGroupedAmounts() {
        assertEquals("₹1500", ReminderParser.extractFirstAmount("BESCOM bill of Rs.1500 is due."))
        assertEquals("₹1,23,456.78", ReminderParser.extractFirstAmount("Total due Rs 1,23,456.78 on card."))
        assertEquals("₹15000.00", ReminderParser.extractFirstAmount("Pay INR 15000.00 before due date."))
        assertEquals("₹25000", ReminderParser.extractFirstAmount("Amount 25000 Rs due soon."))

        val sms = "HDFC Bank Credit Card XX4598 Total Amt Due: Rs.15000.00. Min Amt Due: Rs.1500. Due Date: 28-Dec-2026."
        val parsed = ReminderParser.parse("AD-HDFCBK", "HDFC Bank", sms, refTimestamp)
        assertNotNull(parsed)
        assertEquals("₹15000.00", parsed!!.amountDisplay)
        assertEquals("₹1500", parsed.minDueDisplay)
    }
}
