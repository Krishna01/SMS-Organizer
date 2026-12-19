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

    @Test
    fun otpDetection_acceptsMessagesContainingOtpWord() {
        val labeled = SmsClassifierEngine.classify(
            address = "AD-HDFCBK",
            body = "Your OTP for login is 482915. Valid for 5 minutes."
        )
        assertEquals(SmsCategory.OTPS, labeled.category)
        assertEquals("482915", labeled.extractedOtp)

        val lowercase = SmsClassifierEngine.classify(
            address = "VM-SBIINB",
            body = "Use otp 9042 to complete your request."
        )
        assertEquals(SmsCategory.OTPS, lowercase.category)
        assertEquals("9042", lowercase.extractedOtp)

        val fallbackStandalone = SmsClassifierEngine.classify(
            address = "AX-AXISBK",
            body = "OTP alert: please share nowhere 739104 for card authentication."
        )
        assertEquals(SmsCategory.OTPS, fallbackStandalone.category)
        assertEquals("739104", fallbackStandalone.extractedOtp)
    }

    @Test
    fun otpDetection_rejectsMessagesWithoutOtpWord() {
        val negatives = listOf(
            "123456 is your verification code for logging in.",
            "Your security code is 654321. Do not share this code with anyone.",
            "Your one-time password is 482910. Valid for 5 mins.",
            "Use passcode 778899 to complete sign in.",
            "Your 2FA login code is 334455.",
            "G-912345 is your Google verification code.",
            "Connect to hotspot 123456 for free Wi-Fi."
        )
        for (body in negatives) {
            assertNull("Expected null OTP for: $body", SmsClassifierEngine.extractOtp(body))
            val result = SmsClassifierEngine.classify(address = "AD-TESTCO", body = body)
            assertNull("Expected null extractedOtp for: $body", result.extractedOtp)
            assertTrue("Expected non-OTPS category for: $body", result.category != SmsCategory.OTPS)
        }
    }

    @Test
    fun otpDetection_bankAlertWithoutOtpIsNotOtp() {
        val result = SmsClassifierEngine.classify(
            address = "AD-HDFCBK",
            body = "HDFC Bank: Avl Bal for A/C XX4821 is Rs. 25,400.00. Do not share your PIN or code with anyone."
        )
        assertEquals(SmsCategory.TRANSACTIONS, result.category)
        assertNull(result.extractedOtp)
    }

    @Test
    fun amountExtraction_parsesPlainAndGroupedPrefixAndSuffixAmounts() {
        val cases = listOf(
            "Debited Rs.1500 from A/C XX1234 via UPI." to "₹1500",
            "Debited Rs 1500 from A/C XX1234." to "₹1500",
            "Debited INR 15000.00 from A/C XX1234." to "₹15000.00",
            "Credited Rs 1,23,456.78 to your A/C XX5678." to "₹1,23,456.78",
            "Paid ₹25000.50 via UPI." to "₹25000.50",
            "Received 15000.00 INR in your bank account." to "₹15000.00",
            "Debited 1,23,456.78 Rs. from A/C XX1234." to "₹1,23,456.78",
            "Spent 2500 Rs at store." to "₹2500",
            "Debited USD 1,234.56 from card ending 4455." to "USD 1,234.56",
            "Paid 1500.00 EUR for subscription txn." to "1500.00 EUR",
            "Credited Rs. 1,000,000.99 via NEFT." to "₹1,000,000.99"
        )
        for ((body, expectedAmount) in cases) {
            val info = SmsClassifierEngine.extractTransactionInfo("AD-HDFCBK", body)
            assertEquals("Failed for body: $body", expectedAmount, info?.amountDisplay)
        }
    }
}
