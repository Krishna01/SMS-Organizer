package com.example.domain

import com.example.model.ClassificationResult
import com.example.model.SmsCategory
import com.example.model.TransactionDirection
import com.example.model.TransactionInfo
import java.util.Locale

/**
 * 100% offline, compiled Kotlin regex & sender-ID classification engine tuned
 * for Indian DLT headers (e.g., AD-HDFCBK, VM-SBIINB, JM-ZOMATO, VK-ICICIB-T/P/S)
 * as well as global banking, UPI, OTP, marketing, and personal phone formats.
 */
object SmsClassifierEngine {

    // Indian TRAI DLT header format: 2-letter operator/circle prefix + '-' + 3-9 char sender ID + optional '-S/-T/-P/-G' suffix
    private val dltHeaderRegex = Regex("""^([A-Z]{2})[-]?([A-Z0-9]{3,11})(?:-([STPG]))?$""", RegexOption.IGNORE_CASE)

    // Personal phone number patterns: 10-digit Indian/US numbers or E.164 international numbers (+91..., +1..., etc.)
    private val personalPhoneRegex = Regex("""^(\+?\d{1,3}[\s-]?)?\d{10,12}$""")

    // OTP context & extraction patterns
    private val otpContextRegex = Regex(
        """\b(otp|one[\s-]?time[\s-]?(password|passcode|pin|code)|verification\s+code|security\s+code|login\s+code|auth(?:entication)?\s+code|passcode|2fa|mfa|pin\s+to\s+verify|do\s+not\s+share\s+(?:this|it|your\s+(?:otp|code))|valid\s+for\s+\d+\s*(?:min|mins|minutes|sec|secs|seconds))\b""",
        RegexOption.IGNORE_CASE
    )

    // Strong explicit OTP code capture patterns (ordered from highest confidence to fallback)
    private val otpLabeledPatterns = listOf(
        Regex("""(?:otp|one[\s-]?time[\s-]?(?:password|passcode|code)|verification\s+code|security\s+code|login\s+code|passcode|code)\s*(?:is|:|-|for\s+[\w\s]{1,25}\s+is)?\s*[:#-]?\s*([0-9]{4,8})\b""", RegexOption.IGNORE_CASE),
        Regex("""\b([0-9]{4,8})\s+(?:is\s+(?:your|the)\s+(?:otp|one[\s-]?time|verification|security|login|secret|confirmation|auth)|is\s+the\s+code)\b""", RegexOption.IGNORE_CASE),
        Regex("""(?:use|enter)\s+(?:code\s+|otp\s+)?([0-9]{4,8})\s+(?:to\s+(?:verify|login|log\s+in|sign\s+in|confirm|complete|authenticate))""", RegexOption.IGNORE_CASE),
        Regex("""G-([0-9]{6})\b""")
    )

    // Fallback numeric token inside a message confirmed to have strong OTP context (excludes currency & account endings)
    private val otpStandaloneCodeRegex = Regex("""(?<![₹$€£.\d/X*#])(\d{4,8})(?![.\d%])""")

    // Transaction / Bank / UPI keywords
    private val transactionStrongRegex = Regex(
        """\b(debited|credited|withdrawn|deposited|spent|txn|transaction|upi|imps|neft|rtgs|vpa|a/c|acct|account\s+(?:no|ending|xx|\*)|avl\.?\s*bal|available\s+balance|curr\.?\s*bal|closing\s+balance|card\s+ending|credit\s+card|debit\s+card|net\s*banking|emi\s+of|auto[\s-]?debit|mandate|refund\s+of|salary\s+credited|payment\s+of|paid\s+(?:rs|inr|₹|\$)|received\s+(?:rs|inr|₹|\$)|sent\s+(?:rs|inr|₹|\$))\b""",
        RegexOption.IGNORE_CASE
    )

    private val debitKeywordsRegex = Regex(
        """\b(debited|spent|withdrawn|paid|sent|deducted|charged|purchase|dr\b|auto[\s-]?debit|transfer\s+to|debited\s+by)\b""",
        RegexOption.IGNORE_CASE
    )

    private val creditKeywordsRegex = Regex(
        """\b(credited|received|deposited|refund(?:ed)?|cashback\s+credited|cr\b|salary\s+credited|added\s+to\s+your\s+(?:a/c|account|wallet))\b""",
        RegexOption.IGNORE_CASE
    )

    // Currency & Amount extraction (Indian Rs./INR/₹ and Global $/€/£/AED/SGD)
    private val currencyAmountRegex = Regex(
        """(?:(?:INR|Rs\.?|₹|\$|USD|EUR|€|GBP|£|AED|SGD)\s*([0-9]{1,3}(?:,[0-9]{2,3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?))|(?:([0-9]{1,3}(?:,[0-9]{2,3})*(?:\.[0-9]{1,2})?)\s*(?:INR|Rs\.?|USD|EUR|GBP))""",
        RegexOption.IGNORE_CASE
    )

    private val accountMaskRegex = Regex(
        """(?:a/c|acct|account|card)\s*(?:no\.?|ending|xx|x+|\*+)?\s*[xX*]*(\d{3,4})\b""",
        RegexOption.IGNORE_CASE
    )

    // Promotional / Marketing keywords
    private val promoKeywordsRegex = Regex(
        """\b(flat\s+\d+%|up\s*to\s+\d+%\s*off|\d+%\s*off|mega\s+sale|flash\s+sale|exclusive\s+offer|limited\s+(?:time|period)\s+offer|shop\s+now|order\s+now|buy\s+now|use\s+code|promo\s*code|coupon|voucher|free\s+delivery|pre[\s-]?approved\s+(?:loan|credit)|instant\s+loan|apply\s+now|win\s+(?:up\s*to|a|exciting)|cashback\s+up\s*to|unsubscribe|opt[\s-]?out|t&c\s*apply|hurry|grab\s+now|deals\s+on|festive\s+sale|jackpot|bonus\s+rs)\b""",
        RegexOption.IGNORE_CASE
    )

    // Known Indian & Global banking / UPI / fintech sender tokens -> clean display badge name
    private val knownBankSenders: Map<String, String> = mapOf(
        "HDFCBK" to "HDFC Bank",
        "HDFCCC" to "HDFC Card",
        "ICICIB" to "ICICI Bank",
        "SBIINB" to "SBI",
        "SBIPSG" to "SBI",
        "CBSSBI" to "SBI",
        "SBICRD" to "SBI Card",
        "AXISBK" to "Axis Bank",
        "KOTAKB" to "Kotak Bank",
        "INDUSB" to "IndusInd",
        "YESBNK" to "Yes Bank",
        "PNBSMS" to "PNB",
        "BOBTXN" to "Bank of Baroda",
        "CANBNK" to "Canara Bank",
        "IDFCFB" to "IDFC First",
        "FEDBNK" to "Federal Bank",
        "RBLBNK" to "RBL Bank",
        "SCBANK" to "Standard Chartered",
        "CITIBK" to "Citi",
        "HSBCIN" to "HSBC",
        "AMEXIN" to "Amex",
        "PAYTMB" to "Paytm",
        "PYTM" to "Paytm",
        "PHONEP" to "PhonePe",
        "GPAY" to "Google Pay",
        "BHIM" to "BHIM UPI",
        "CRED" to "CRED",
        "RAZORP" to "Razorpay",
        "JUSPAY" to "Juspay",
        "CHASE" to "Chase",
        "BOFA" to "Bank of America",
        "WELLSF" to "Wells Fargo",
        "CAPITAL" to "Capital One",
        "STRIPE" to "Stripe",
        "PAYPAL" to "PayPal",
        "REVOLUT" to "Revolut",
        "MONZO" to "Monzo"
    )

    private val promoSenderHints = setOf(
        "MYNTRA", "AJIO", "NYKAA", "MEESHO", "ZOMATO", "SWIGGY", "BLINKT", "ZEPTO",
        "DOMINO", "PIZZAH", "MAKEMY", "GOIBIB", "BOOKMY", "LENSKT", "CROMAR",
        "RELIAC", "BIGBAS", "FLIPKT", "SNAPDL", "PHARME", "TATA1M", "URBAN",
        "BAJAJF", "POLICY", "RUMMY", "DREAM1"
    )

    fun normalizeAddress(address: String): String {
        val trimmed = address.trim()
        if (trimmed.isEmpty()) return ""
        val digitsOnly = trimmed.filter { it.isDigit() }
        // Normalize 10+ digit phone numbers by keeping the last 10 digits for reliable matching
        return if (digitsOnly.length >= 10 && trimmed.all { it.isDigit() || it in setOf('+', '-', ' ', '(', ')') }) {
            digitsOnly.takeLast(10)
        } else {
            // Strip DLT prefix (e.g., AD-HDFCBK -> HDFCBK) for consistent sender identity
            extractSenderCore(trimmed).uppercase(Locale.US)
        }
    }

    fun extractSenderCore(address: String): String {
        val trimmed = address.trim()
        val match = dltHeaderRegex.matchEntire(trimmed)
        return if (match != null) {
            match.groupValues[2].uppercase(Locale.US)
        } else {
            trimmed.uppercase(Locale.US)
        }
    }

    fun isPersonalPhoneNumber(address: String): Boolean {
        val cleaned = address.trim().replace("(", "").replace(")", "")
        return personalPhoneRegex.matches(cleaned)
    }

    fun extractOtp(body: String): String? {
        // Explicit labeled patterns first
        for (pattern in otpLabeledPatterns) {
            val match = pattern.find(body)
            if (match != null) {
                val candidate = match.groupValues[1]
                if (isPlausibleOtp(candidate, body)) return candidate
            }
        }
        // Fallback: if strong OTP context exists, find a standalone 4-8 digit token
        if (otpContextRegex.containsMatchIn(body)) {
            val matches = otpStandaloneCodeRegex.findAll(body)
                .map { it.groupValues[1] }
                .filter { isPlausibleOtp(it, body) }
                .toList()
            // Prefer 6-digit then 4-digit codes
            return matches.firstOrNull { it.length == 6 }
                ?: matches.firstOrNull { it.length == 4 }
                ?: matches.firstOrNull()
        }
        return null
    }

    private fun isPlausibleOtp(code: String, body: String): Boolean {
        if (code.length !in 4..8) return false
        // Exclude common years like 2024..2030 unless explicitly labeled
        val asInt = code.toIntOrNull()
        if (code.length == 4 && asInt != null && asInt in 2020..2035 && !body.contains("OTP", ignoreCase = true)) {
            return false
        }
        // Exclude masked account endings like XX1234 or *1234
        val maskCheck = Regex("""(?:XX|x{2,}|\*{2,}|ending\s+(?:with\s+)?)$code""", RegexOption.IGNORE_CASE)
        if (maskCheck.containsMatchIn(body)) return false
        return true
    }

    fun extractTransactionInfo(address: String, body: String): TransactionInfo? {
        val hasTxKeywords = transactionStrongRegex.containsMatchIn(body)
        val amountMatch = currencyAmountRegex.find(body)
        val bankFromSender = resolveBankName(address, body)

        if (!hasTxKeywords && bankFromSender == null) return null
        if (!hasTxKeywords && amountMatch == null) return null

        val amountDisplay = amountMatch?.let { formatExtractedAmount(it.value) }
        val direction = when {
            creditKeywordsRegex.containsMatchIn(body) && !debitKeywordsRegex.containsMatchIn(body) ->
                TransactionDirection.CREDIT
            debitKeywordsRegex.containsMatchIn(body) ->
                TransactionDirection.DEBIT
            creditKeywordsRegex.containsMatchIn(body) ->
                TransactionDirection.CREDIT
            else -> TransactionDirection.INFO
        }
        val accountHint = accountMaskRegex.find(body)?.groupValues?.getOrNull(1)?.let { "••$it" }

        return TransactionInfo(
            bankName = bankFromSender ?: inferGenericBankLabel(body),
            amountDisplay = amountDisplay,
            direction = direction,
            accountHint = accountHint
        )
    }

    private fun formatExtractedAmount(raw: String): String {
        val cleaned = raw.trim().replace(Regex("""\s+"""), " ")
        return when {
            cleaned.startsWith("Rs.", ignoreCase = true) ->
                "₹" + cleaned.substring(3).trim()
            cleaned.startsWith("Rs", ignoreCase = true) ->
                "₹" + cleaned.substring(2).trim()
            cleaned.startsWith("INR", ignoreCase = true) ->
                "₹" + cleaned.substring(3).trim()
            cleaned.endsWith("INR", ignoreCase = true) ->
                "₹" + cleaned.dropLast(3).trim()
            cleaned.endsWith("Rs.", ignoreCase = true) ->
                "₹" + cleaned.dropLast(3).trim()
            cleaned.endsWith("Rs", ignoreCase = true) ->
                "₹" + cleaned.dropLast(2).trim()
            else -> cleaned
        }
    }

    private fun resolveBankName(address: String, body: String): String? {
        val core = extractSenderCore(address)
        knownBankSenders.entries.firstOrNull { (key, _) ->
            core.contains(key, ignoreCase = true)
        }?.let { return it.value }

        // Body fallback for well-known bank/UPI names
        val bodyUpper = body.uppercase(Locale.US)
        return when {
            "HDFC" in bodyUpper -> "HDFC Bank"
            "ICICI" in bodyUpper -> "ICICI Bank"
            "STATE BANK" in bodyUpper || "SBI " in bodyUpper || "SBI." in bodyUpper -> "SBI"
            "AXIS BANK" in bodyUpper -> "Axis Bank"
            "KOTAK" in bodyUpper -> "Kotak Bank"
            "IDFC" in bodyUpper -> "IDFC First"
            "INDUSIND" in bodyUpper -> "IndusInd"
            "YES BANK" in bodyUpper -> "Yes Bank"
            "PAYTM" in bodyUpper -> "Paytm"
            "PHONEPE" in bodyUpper -> "PhonePe"
            "GOOGLE PAY" in bodyUpper || "GPAY" in bodyUpper -> "Google Pay"
            "UPI" in bodyUpper -> "UPI"
            "CHASE" in bodyUpper -> "Chase"
            "AMEX" in bodyUpper -> "Amex"
            "PAYPAL" in bodyUpper -> "PayPal"
            else -> null
        }
    }

    private fun inferGenericBankLabel(body: String): String? {
        return when {
            body.contains("UPI", ignoreCase = true) -> "UPI"
            body.contains("credit card", ignoreCase = true) -> "Credit Card"
            body.contains("debit card", ignoreCase = true) -> "Debit Card"
            body.contains("bank", ignoreCase = true) || body.contains("a/c", ignoreCase = true) -> "Bank"
            else -> null
        }
    }

    fun classify(
        address: String,
        body: String,
        isSavedContact: Boolean = false,
        manualOverrides: Map<String, SmsCategory> = emptyMap()
    ): ClassificationResult {
        val normalized = normalizeAddress(address)
        val otp = extractOtp(body)
        val txInfo = extractTransactionInfo(address, body)

        // 1. Respect explicit user override first while still keeping extracted OTP / Tx metadata useful!
        val overrideCategory = manualOverrides[normalized]
        if (overrideCategory != null) {
            return ClassificationResult(
                category = overrideCategory,
                extractedOtp = otp,
                transactionInfo = txInfo,
                isManualOverride = true
            )
        }

        // 2. OTP detection (highest priority automated rule so 1-tap Copy OTP is immediately surfaced)
        if (otp != null) {
            return ClassificationResult(
                category = SmsCategory.OTPS,
                extractedOtp = otp,
                transactionInfo = txInfo
            )
        }

        // 3. Saved personal contact or 10-digit human phone number -> Personal
        // (Unless it clearly contains an automated bank transaction alert)
        val isPhone = isPersonalPhoneNumber(address)
        if (isSavedContact || isPhone) {
            return ClassificationResult(
                category = SmsCategory.PERSONAL,
                extractedOtp = null,
                transactionInfo = null
            )
        }

        // 4. Indian TRAI DLT suffix '-P' explicitly designates Promotional messages
        val dltMatch = dltHeaderRegex.matchEntire(address.trim())
        val dltSuffix = dltMatch?.groupValues?.getOrNull(3)?.uppercase(Locale.US)
        if (dltSuffix == "P") {
            return ClassificationResult(category = SmsCategory.PROMOTIONS)
        }

        // 5. Financial / Bank / UPI Transactions
        val hasPromoSignal = promoKeywordsRegex.containsMatchIn(body)
        if (txInfo != null && (!hasPromoSignal || transactionStrongRegex.containsMatchIn(body))) {
            // Avoid classifying "Pre-approved loan of Rs 5,00,000" as a transaction
            val isLoanPromo = body.contains("pre-approved", ignoreCase = true) ||
                body.contains("preapproved", ignoreCase = true) ||
                body.contains("apply now", ignoreCase = true) ||
                body.contains("eligible for", ignoreCase = true)
            if (!isLoanPromo) {
                return ClassificationResult(
                    category = SmsCategory.TRANSACTIONS,
                    transactionInfo = txInfo
                )
            }
        }

        // 6. Promotions / Marketing bulk senders
        val core = extractSenderCore(address)
        if (hasPromoSignal || promoSenderHints.any { core.contains(it) }) {
            return ClassificationResult(category = SmsCategory.PROMOTIONS)
        }

        // 7. Non-phone alphanumeric sender IDs default to Promotions unless recognized as bank
        if (dltMatch != null || address.any { it.isLetter() }) {
            return if (txInfo != null) {
                ClassificationResult(category = SmsCategory.TRANSACTIONS, transactionInfo = txInfo)
            } else {
                ClassificationResult(category = SmsCategory.PROMOTIONS)
            }
        }

        return ClassificationResult(category = SmsCategory.PERSONAL)
    }
}
