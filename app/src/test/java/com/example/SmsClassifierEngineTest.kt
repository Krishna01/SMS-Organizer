package com.example

import com.example.domain.SmsClassifierEngine
import com.example.model.SmsCategory
import com.example.model.TransactionDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsClassifierEngineTest {

    @Test
    fun classifiesIndianBankDebitTransactionAndExtractsBadges() {
        val result = SmsClassifierEngine.classify(
            address = "AD-HDFCBK",
            body = "Sent Rs.2,450.00 from HDFC Bank A/C XX4821 via UPI to Zomato on 09-12-26. Avl bal: Rs.18,900.50."
        )
        assertEquals(SmsCategory.TRANSACTIONS, result.category)
        assertEquals("HDFC Bank", result.transactionInfo?.bankName)
        assertEquals("₹2,450.00", result.transactionInfo?.amountDisplay)
        assertEquals(TransactionDirection.DEBIT, result.transactionInfo?.direction)
        assertEquals("••4821", result.transactionInfo?.accountHint)
        assertNull(result.extractedOtp)
    }

    @Test
    fun classifiesCreditTransactionProperly() {
        val result = SmsClassifierEngine.classify(
            address = "VM-SBIINB",
            body = "Your A/C X9012 is credited by INR 45,000.00 on 09Dec26 by NEFT salary. Available balance INR 72,100.00."
        )
        assertEquals(SmsCategory.TRANSACTIONS, result.category)
        assertEquals("SBI", result.transactionInfo?.bankName)
        assertEquals("₹45,000.00", result.transactionInfo?.amountDisplay)
        assertEquals(TransactionDirection.CREDIT, result.transactionInfo?.direction)
    }

    @Test
    fun classifiesOtpAndExtractsExactCodeWithoutAccountNumberCollision() {
        val result = SmsClassifierEngine.classify(
            address = "VK-ICICIB",
            body = "648291 is your OTP for login to ICICI Bank iMobile for A/C XX1234. Do not share this code with anyone. Valid for 5 mins."
        )
        assertEquals(SmsCategory.OTPS, result.category)
        assertEquals("648291", result.extractedOtp)
    }

    @Test
    fun classifiesPromotionalDltAndOffers() {
        val result = SmsClassifierEngine.classify(
            address = "JM-MYNTRA-P",
            body = "Flash Sale! Get FLAT 50% OFF on festive styles. Shop now with code FEST50. T&C apply."
        )
        assertEquals(SmsCategory.PROMOTIONS, result.category)
        assertNull(result.extractedOtp)
    }

    @Test
    fun classifiesPersonalTenDigitPhoneNumber() {
        val result = SmsClassifierEngine.classify(
            address = "+919876543210",
            body = "Hey! Are we still meeting for coffee at 6 PM?"
        )
        assertEquals(SmsCategory.PERSONAL, result.category)
    }

    @Test
    fun respectsManualSenderCategoryOverride() {
        val normalized = SmsClassifierEngine.normalizeAddress("AD-HDFCBK")
        val result = SmsClassifierEngine.classify(
            address = "AD-HDFCBK",
            body = "Sent Rs.500.00 via UPI",
            manualOverrides = mapOf(normalized to SmsCategory.PERSONAL)
        )
        assertEquals(SmsCategory.PERSONAL, result.category)
        assertTrue(result.isManualOverride)
    }
}
