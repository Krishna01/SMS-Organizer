package com.example.domain

import java.util.Calendar
import java.util.Locale

enum class ReminderType(val code: String, val isBill: Boolean, val label: String) {
    TRAVEL_TRAIN("TRAVEL_TRAIN", isBill = false, label = "Train Ticket"),
    TRAVEL_BUS("TRAVEL_BUS", isBill = false, label = "Bus Ticket"),
    BILL_ELECTRICITY("BILL_ELECTRICITY", isBill = true, label = "Electricity Bill"),
    BILL_WATER("BILL_WATER", isBill = true, label = "Water Bill"),
    BILL_GAS("BILL_GAS", isBill = true, label = "Gas Bill"),
    BILL_BROADBAND("BILL_BROADBAND", isBill = true, label = "Broadband Bill"),
    BILL_MOBILE("BILL_MOBILE", isBill = true, label = "Mobile Bill"),
    BILL_DTH("BILL_DTH", isBill = true, label = "DTH Recharge"),
    BILL_CREDIT_CARD("BILL_CREDIT_CARD", isBill = true, label = "Credit Card Bill"),
    MANUAL("MANUAL", isBill = false, label = "Reminder");

    companion object {
        fun fromCode(code: String): ReminderType = when (code) {
            "BILL_UTILITY" -> BILL_ELECTRICITY
            else -> entries.firstOrNull { it.code == code } ?: MANUAL
        }
    }
}

data class ParsedReminder(
    val type: ReminderType,
    val title: String,
    val subtitle: String,
    val amountDisplay: String? = null,
    val minDueDisplay: String? = null,
    val pnr: String? = null,
    val fromLocation: String? = null,
    val toLocation: String? = null,
    val journeyTimeDisplay: String? = null,
    val dueTimestamp: Long
)

/**
 * Pure-Kotlin, offline, unit-testable regex parser tuned for Indian SMS formats
 * (INR / ₹ / Rs., dd-MMM-yyyy, dd/MM/yy, IRCTC, RedBus, Indian utilities, and Credit Cards).
 */
object ReminderParser {

    // Reject OTPs and obvious promotional spam before extracting reminders
    private val promoNoiseRegex = Regex(
        """\b(pre[\s-]?approved|apply\s+now|instant\s+loan|upgrade\s+(?:your\s+card|to\b)|get\s+a\s+free|lifetime\s+free|cashback\s+offer|flat\s+\d+%\s+off|up\s*to\s+\d+%\s+off|(?:get|save)\s+\d+%\s+off|\d+%\s+(?:off|cashback)|mega\s+sale|flash\s+sale|offers?\s+(?:due|ending|expir\w*|valid|closing)\s*(?:soon|on|till|until|by)?|(?:special|festive|exclusive|limited[\s-]?time|exciting|bumper|diwali)\s+(?:\w+\s+)?offers?|(?:using|use|apply)\s+(?:promo\s*)?code\b|hurry\b|t\s*&\s*c\s+apply|book\s+.*save\s+(?:Rs\.?|INR|₹))\b""",
        RegexOption.IGNORE_CASE
    )

    // Currency pattern supporting ₹, Rs., Rs, INR (prefix or suffix) with Indian comma grouping (e.g. 1,24,500.50)
    private val amountTokenPattern =
        """(?:(?:INR|Rs\.?|₹)\s*([0-9]{1,3}(?:,[0-9]{2,3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?))|(?:([0-9]{1,3}(?:,[0-9]{2,3})*(?:\.[0-9]{1,2})?)\s*(?:INR|Rs\.?))"""
    private val amountRegex = Regex(amountTokenPattern, RegexOption.IGNORE_CASE)

    // Credit card labeled amounts
    private val totalDueRegex = Regex(
        """(?:total\s+(?:amt\.?|amount)?\s*due|tad|statement\s+(?:balance|amount|amt)|bill\s+(?:amount|amt)|amt\.?\s*due)\s*(?:is|:|-|of)?\s*(?:INR|Rs\.?|₹)?\s*([0-9]{1,3}(?:,[0-9]{2,3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE
    )
    private val minDueRegex = Regex(
        """(?:min(?:imum)?\.?\s*(?:amt\.?|amount)?\s*due|mad)\s*(?:is|:|-|of)?\s*(?:INR|Rs\.?|₹)?\s*([0-9]{1,3}(?:,[0-9]{2,3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE
    )

    // Travel detection & extraction
    private val trainSignalRegex = Regex(
        """\b(irctc|(?:train|trn)\s*(?:no\.?|#)?\s*[:#-]?\s*\d{4,5}|indian\s+railways?|coach\s*[:#-]?\s*[a-z0-9]{1,4}|berth|rac\b|wl/\d+|cnf/[a-z0-9]+|pnr\s*[:#-]?\s*\d{10})\b""",
        RegexOption.IGNORE_CASE
    )
    private val busSignalRegex = Regex(
        """\b(redbus|abhibus|ksrtc|msrtc|apsrtc|tsrtc|upsrtc|gsrtc|vrl\s+travels|srs\s+travels|orange\s+travels|intracity|zingbus|volvo\s+bus|sleeper\s+bus|bus\s+(?:ticket|booking|pnr|no|service)|boarding\s+point|seat\s*(?:no\.?|s)?\s*[:#-]?\s*[a-z0-9]{1,5})\b""",
        RegexOption.IGNORE_CASE
    )
    private val pnrRegex = Regex(
        """\b(?:pnr|tin|ticket\s*(?:no\.?|id)|booking\s*(?:id|ref|no\.?))\s*(?:no\.?)?\s*[:#-]?\s*((?=[A-Z0-9]*\d)[A-Z0-9]{6,14})\b""",
        RegexOption.IGNORE_CASE
    )
    private val trainNumberRegex = Regex(
        """\b(?:train|trn)\s*(?:no\.?|#)?\s*[:#-]?\s*(\d{4,5})\b""",
        RegexOption.IGNORE_CASE
    )
    private val fromToLabeledRegex = Regex(
        """\bfrom\s*[:#-]?\s*([A-Za-z][A-Za-z\s.]{1,24}?)\s+to\s*[:#-]?\s*([A-Za-z][A-Za-z\s.]{1,24}?)(?=\s*(?:,|;|\.|on\b|dt\b|date\b|dep\b|at\b|doj\b|\d|$))""",
        RegexOption.IGNORE_CASE
    )
    private val stationCodeRouteRegex = Regex(
        """\b([A-Z]{2,5})\s*(?:to|->|→|-)\s*([A-Z]{2,5})\b"""
    )
    private val cityRouteRegex = Regex(
        """\b(?:[Jj]ourney|[Tt]rip|[Bb]us|[Tt]rain|[Tt]icket|[Tt]ravel|[Rr]oute)\s*(?:for|from|:)?\s*([A-Z][a-z]{2,18})\s*(?:to|->|→|-)\s*([A-Z][a-z]{2,18})\b"""
    )

    // Bill category signals
    private val creditCardSignalRegex = Regex(
        """\b(credit\s+card|cc\s+ending|cc\s+xx|card\s+ending|statement\s+for\s+.*card|sbicard|sbi\s+card|hdfc\s+card|icici\s+card|axis\s+card|kotak\s+card|min(?:imum)?\.?\s*(?:amt\.?|amount)?\s*due|total\s+(?:amt\.?|amount)?\s*due)\b""",
        RegexOption.IGNORE_CASE
    )
    private val electricitySignalRegex = Regex(
        """\b(electricity|electric\s+bill|power\s+bill|bescom|mescom|hescom|gescom|cescom|msedcl|mahavitaran|tata\s+power|adani\s+electricity|bses|cesc|tangedco|tsspdcl|tsnpdcl|tgspdcl|tgnpdcl|apspdcl|apepdcl|apcpdcl|uppcl|dhbvn|uhbvn|pspcl|kseb|wbsedcl|torrent\s+power|dgvcl|mgvcl|pgvcl|ugvcl)\b""",
        RegexOption.IGNORE_CASE
    )
    private val waterSignalRegex = Regex(
        """\b(water\s+bill|water\s+supply|water\s+charges|bwssb|delhi\s+jal\s+board|djb\b|hmwssb|cmwssb|municipal\s+water)\b""",
        RegexOption.IGNORE_CASE
    )
    private val gasSignalRegex = Regex(
        """\b(gas\s+bill|piped\s+gas|png\s+bill|lpg\s+(?:cylinder|refill|gas|bill)|igl\b|mgl\b|mahanagar\s+gas|indraprastha\s+gas|adani\s+total\s+gas|gujarat\s+gas|indane|hp\s+gas|bharat\s+gas)\b""",
        RegexOption.IGNORE_CASE
    )
    private val broadbandSignalRegex = Regex(
        """\b(broadband|fiber|fibre|wifi\s+bill|wi-fi\s+bill|xstream\s+fiber|jiofiber|jio\s+fiber|act\s+fibernet|hathway|excitel|tikona|you\s+broadband|spectra\s+broadband|bsnl\s+ftth)\b""",
        RegexOption.IGNORE_CASE
    )
    private val mobileBillSignalRegex = Regex(
        """\b(postpaid\s+bill|mobile\s+bill|telecom\s+bill|plan\s+(?:expir|due|renew)|airtel\s+(?:postpaid|bill)|jio\s+postpaid|vi\s+postpaid|vodafone\s+bill|bsnl\s+mobile\s+bill)\b""",
        RegexOption.IGNORE_CASE
    )
    private val dthSignalRegex = Regex(
        """\b(dth\b|tata\s*play|tata\s*sky|dish\s*tv|airtel\s+digital\s+tv|sun\s+direct|videocon\s+d2h|\bd2h\b|set[\s-]?top\s+box)\b""",
        RegexOption.IGNORE_CASE
    )
    private val billDueCueRegex = Regex(
        """\b(due\s*(?:date|on|by)|pay\s*(?:on\s+or\s+)?(?:before|by)|last\s+date|bill\s+(?:is\s+)?(?:generated|ready|due)|payment\s+due|expires?\s+on|valid\s+(?:till|until)|auto[\s-]?debit\s+on|recharge\s+(?:before|by)|overdue)\b""",
        RegexOption.IGNORE_CASE
    )
    private val billAlreadyPaidRegex = Regex(
        """\b(thank\s+you\s+for\s+(?:your\s+)?payment|payment\s+(?:of\s+[^\n;]{0,50}?)?(?:has\s+been\s+)?(?:received|credited|processed|completed|successful)|bill\s+(?:has\s+been\s+)?paid(?:\s+successfully)?|we\s+have\s+received\s+(?:your\s+)?(?:payment|(?:Rs\.?|INR|₹))|successfully\s+(?:recharged|paid|debited|processed)|recharge\s+(?:of\s+[^\n;]{0,35}?)?(?:is\s+|was\s+)?successful|credited\s+to\s+your\s+[^\n;]{0,40}?(?:card|account|dth|broadband)|auto[\s-]?debit\s+of\s+[^\n;]{0,45}?\b(?:successful|completed|processed))\b""",
        RegexOption.IGNORE_CASE
    )
    private val balanceAlertRegex = Regex(
        """\b(avl\.?\s*bal|available\s+balance|account\s+balance\s+is|clear\s+balance|closing\s+balance|current\s+balance|available\s+(?:credit\s+)?limit|avl\.?\s*limit|data\s+balance\s+is|spent\s+on\s+(?:your\s+)?(?:credit\s+)?card)\b""",
        RegexOption.IGNORE_CASE
    )
    private val gasRefillDeliveryRegex = Regex(
        """\b(refill|cylinder)\b.*\b(scheduled|delivery|deliver(?:ed|y)?\s+on|booking)\b""",
        RegexOption.IGNORE_CASE
    )

    // Date & Time patterns (Indian dd-MMM-yyyy, dd MMM yyyy, dd/MM/yy, dd/MM/yyyy, dd-MM-yyyy, yyyy-MM-dd)
    private val monthMap = mapOf(
        "jan" to Calendar.JANUARY, "january" to Calendar.JANUARY,
        "feb" to Calendar.FEBRUARY, "february" to Calendar.FEBRUARY,
        "mar" to Calendar.MARCH, "march" to Calendar.MARCH,
        "apr" to Calendar.APRIL, "april" to Calendar.APRIL,
        "may" to Calendar.MAY,
        "jun" to Calendar.JUNE, "june" to Calendar.JUNE,
        "jul" to Calendar.JULY, "july" to Calendar.JULY,
        "aug" to Calendar.AUGUST, "august" to Calendar.AUGUST,
        "sep" to Calendar.SEPTEMBER, "sept" to Calendar.SEPTEMBER, "september" to Calendar.SEPTEMBER,
        "oct" to Calendar.OCTOBER, "october" to Calendar.OCTOBER,
        "nov" to Calendar.NOVEMBER, "november" to Calendar.NOVEMBER,
        "dec" to Calendar.DECEMBER, "december" to Calendar.DECEMBER
    )

    // Tier 1: Explicit due-date / journey-date prefixes (always preferred over generic "on <statementDate>")
    private val strongLabeledDatePrefix =
        """(?:payment\s+due\s*(?:date|on|by)|due\s*(?:date|on|by)|pay\s*(?:on\s+or\s+)?(?:before|by)|last\s+date(?:\s+(?:to\s+pay|for\s+payment))?|doj|date\s+of\s+journey|journey\s+date|dep(?:arture)?\s*(?:date|on)?|expires?\s+on|valid\s+(?:till|until)|delivery\s+on)\s*(?:is\b\s*)?[:#-]?\s*"""

    // Tier 2: Generic preposition prefixes used when no explicit due label is present
    private val softLabeledDatePrefix =
        """\b(?:by|on)\s*[:#-]?\s*"""

    // dd-MMM-yyyy, dd MMM yyyy, dd-MMM-yy, dd MMM
    private val alphaDatePattern =
        """\b(\d{1,2})[\s/-]+(Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?|Jul(?:y)?|Aug(?:ust)?|Sep(?:t|tember)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)(?:[\s,/-]+(\d{2,4}))?\b"""

    // dd/MM/yyyy, dd/MM/yy, dd-MM-yyyy, dd-MM-yy, dd.MM.yyyy
    private val numericIndianDatePattern =
        """\b(\d{1,2})[/.-](\d{1,2})[/.-](\d{2,4})\b"""

    // yyyy-MM-dd
    private val isoDatePattern =
        """\b(20\d{2})-(\d{1,2})-(\d{1,2})\b"""

    private val strongAlphaDateRegex = Regex(strongLabeledDatePrefix + alphaDatePattern, RegexOption.IGNORE_CASE)
    private val strongNumericDateRegex = Regex(strongLabeledDatePrefix + numericIndianDatePattern, RegexOption.IGNORE_CASE)
    private val strongIsoDateRegex = Regex(strongLabeledDatePrefix + isoDatePattern, RegexOption.IGNORE_CASE)

    private val softAlphaDateRegex = Regex(softLabeledDatePrefix + alphaDatePattern, RegexOption.IGNORE_CASE)
    private val softNumericDateRegex = Regex(softLabeledDatePrefix + numericIndianDatePattern, RegexOption.IGNORE_CASE)
    private val softIsoDateRegex = Regex(softLabeledDatePrefix + isoDatePattern, RegexOption.IGNORE_CASE)

    private val anyAlphaDateRegex = Regex(alphaDatePattern, RegexOption.IGNORE_CASE)
    private val anyNumericDateRegex = Regex(numericIndianDatePattern)
    private val anyIsoDateRegex = Regex(isoDatePattern)

    // Time: 18:30, 06:15 hrs, 6:30 PM, 10:05am, Dep: 22:15
    private val time12hRegex = Regex(
        """\b(\d{1,2})(?::(\d{2}))?\s*(AM|PM)\b""",
        RegexOption.IGNORE_CASE
    )
    private val time24hRegex = Regex(
        """(?:(?:at|dep(?:arture)?|time|boarding|starts?\s+at)\s*[:#-]?\s*)?(\d{1,2}):(\d{2})(?:\s*(?:hrs?|hours?|ist))?\b""",
        RegexOption.IGNORE_CASE
    )

    private data class DateParts(val year: Int, val month: Int, val day: Int)
    private data class TimeParts(val hour24: Int, val minute: Int, val display: String)

    /**
     * Parses an SMS into a structured [ParsedReminder] if it represents a travel ticket
     * (train/bus), utility/telecom bill, or credit card bill due alert. Returns null otherwise.
     */
    fun parse(
        address: String,
        displayName: String,
        body: String,
        referenceTimestamp: Long = System.currentTimeMillis()
    ): ParsedReminder? {
        val text = body.trim()
        if (text.length < 12) return null

        // Never create reminders from OTP messages or promotional offers
        if (SmsClassifierEngine.extractOtp(text) != null) return null
        if (promoNoiseRegex.containsMatchIn(text)) return null

        val senderContext = "$address $displayName $text"

        // 1. Travel tickets (Train / Bus)
        val isTrain = trainSignalRegex.containsMatchIn(senderContext)
        val isBus = !isTrain && busSignalRegex.containsMatchIn(senderContext)
        if (isTrain || isBus) {
            return parseTravelTicket(
                type = if (isTrain) ReminderType.TRAVEL_TRAIN else ReminderType.TRAVEL_BUS,
                address = address,
                displayName = displayName,
                body = text,
                referenceTimestamp = referenceTimestamp
            )
        }

        // Ignore "thank you for payment" / payment received confirmations
        if (billAlreadyPaidRegex.containsMatchIn(text)) return null

        // Ignore pure bank/card/DTH balance or card-spend alerts unless they also carry an explicit bill-due cue
        val hasExplicitBillDueCue = billDueCueRegex.containsMatchIn(text) ||
            totalDueRegex.containsMatchIn(text) ||
            minDueRegex.containsMatchIn(text)
        if (balanceAlertRegex.containsMatchIn(text) && !hasExplicitBillDueCue) return null

        // 2. Credit card bill due
        if (creditCardSignalRegex.containsMatchIn(senderContext)) {
            if (hasExplicitBillDueCue) {
                return parseCreditCardBill(
                    address = address,
                    displayName = displayName,
                    body = text,
                    referenceTimestamp = referenceTimestamp
                )
            }
        }

        // 3. Utility & telecom bills (Electricity, Water, Gas, Broadband, Mobile, DTH)
        val utilityType = detectUtilityBillType(senderContext)
        if (utilityType != null) {
            val hasBillSignal = billDueCueRegex.containsMatchIn(text) ||
                text.contains("bill", ignoreCase = true) ||
                text.contains("recharge", ignoreCase = true) ||
                text.contains("due", ignoreCase = true) ||
                (utilityType == ReminderType.BILL_GAS && gasRefillDeliveryRegex.containsMatchIn(text))
            if (hasBillSignal) {
                return parseUtilityBill(
                    type = utilityType,
                    address = address,
                    displayName = displayName,
                    body = text,
                    referenceTimestamp = referenceTimestamp
                )
            }
        }

        return null
    }

    private fun parseTravelTicket(
        type: ReminderType,
        address: String,
        displayName: String,
        body: String,
        referenceTimestamp: Long
    ): ParsedReminder? {
        val dateParts = extractDate(body, referenceTimestamp) ?: return null
        val timeParts = extractTime(body)
        val dueTs = buildTimestamp(
            date = dateParts,
            hour24 = timeParts?.hour24 ?: 8,
            minute = timeParts?.minute ?: 0
        )

        val pnr = pnrRegex.find(body)?.groupValues?.getOrNull(1)?.uppercase(Locale.US)
        val (fromLoc, toLoc) = extractRoute(body)
        val trainNo = if (type == ReminderType.TRAVEL_TRAIN) {
            trainNumberRegex.find(body)?.groupValues?.getOrNull(1)
        } else null
        val fareAmount = extractFirstAmount(body)

        val title = buildString {
            append(if (type == ReminderType.TRAVEL_TRAIN) "Train" else "Bus")
            if (!trainNo.isNullOrBlank()) append(" #$trainNo")
            if (!fromLoc.isNullOrBlank() && !toLoc.isNullOrBlank()) {
                append(" · $fromLoc → $toLoc")
            } else {
                append(" Ticket")
            }
        }

        val subtitle = buildString {
            if (!pnr.isNullOrBlank()) append("PNR: $pnr")
            if (!timeParts?.display.isNullOrBlank()) {
                if (isNotEmpty()) append(" · ")
                append("Dep ${timeParts.display}")
            }
            if (isEmpty()) {
                append(displayName.ifBlank { address })
            }
        }

        return ParsedReminder(
            type = type,
            title = title,
            subtitle = subtitle,
            amountDisplay = fareAmount,
            pnr = pnr,
            fromLocation = fromLoc,
            toLocation = toLoc,
            journeyTimeDisplay = timeParts?.display,
            dueTimestamp = dueTs
        )
    }

    private fun parseCreditCardBill(
        address: String,
        displayName: String,
        body: String,
        referenceTimestamp: Long
    ): ParsedReminder? {
        val dateParts = extractDate(body, referenceTimestamp) ?: return null
        val dueTs = buildTimestamp(dateParts, hour24 = 9, minute = 0)

        val totalDue = totalDueRegex.find(body)?.groupValues?.getOrNull(1)?.let { formatRupees(it) }
            ?: extractFirstAmount(body)
        val minDue = minDueRegex.find(body)?.groupValues?.getOrNull(1)?.let { formatRupees(it) }
        if (totalDue == null && minDue == null) return null

        val issuer = inferIssuerLabel(address, displayName, body, defaultLabel = "Credit Card")
        val title = if (issuer.contains("Card", ignoreCase = true)) {
            "$issuer Bill"
        } else {
            "$issuer Credit Card Bill"
        }

        val subtitle = buildString {
            if (totalDue != null) append("Total Due: $totalDue")
            if (minDue != null) {
                if (isNotEmpty()) append(" · ")
                append("Min Due: $minDue")
            }
        }

        return ParsedReminder(
            type = ReminderType.BILL_CREDIT_CARD,
            title = title,
            subtitle = subtitle,
            amountDisplay = totalDue,
            minDueDisplay = minDue,
            dueTimestamp = dueTs
        )
    }

    private fun parseUtilityBill(
        type: ReminderType,
        address: String,
        displayName: String,
        body: String,
        referenceTimestamp: Long
    ): ParsedReminder? {
        val dateParts = extractDate(body, referenceTimestamp) ?: return null
        val dueTs = buildTimestamp(dateParts, hour24 = 9, minute = 0)
        val amount = extractFirstAmount(body)

        // Require at least a due cue OR an amount alongside the utility keyword + date
        if (amount == null && !billDueCueRegex.containsMatchIn(body)) return null

        val provider = inferUtilityProvider(address, displayName, body, type)
        val title = if (provider != null && !type.label.contains(provider, ignoreCase = true)) {
            "$provider ${type.label}"
        } else {
            type.label
        }

        val subtitle = body.replace('\n', ' ').trim().take(100)

        return ParsedReminder(
            type = type,
            title = title,
            subtitle = subtitle,
            amountDisplay = amount,
            dueTimestamp = dueTs
        )
    }

    private fun detectUtilityBillType(text: String): ReminderType? = when {
        electricitySignalRegex.containsMatchIn(text) -> ReminderType.BILL_ELECTRICITY
        waterSignalRegex.containsMatchIn(text) -> ReminderType.BILL_WATER
        gasSignalRegex.containsMatchIn(text) -> ReminderType.BILL_GAS
        broadbandSignalRegex.containsMatchIn(text) -> ReminderType.BILL_BROADBAND
        dthSignalRegex.containsMatchIn(text) -> ReminderType.BILL_DTH
        mobileBillSignalRegex.containsMatchIn(text) -> ReminderType.BILL_MOBILE
        else -> null
    }

    private fun inferIssuerLabel(
        address: String,
        displayName: String,
        body: String,
        defaultLabel: String
    ): String {
        val combined = "$address $displayName $body".uppercase(Locale.US)
        return when {
            "HDFC" in combined -> "HDFC"
            "ICICI" in combined -> "ICICI"
            "SBICRD" in combined || "SBI CARD" in combined || "SBI " in combined -> "SBI"
            "AXIS" in combined -> "Axis"
            "KOTAK" in combined -> "Kotak"
            "AMEX" in combined -> "Amex"
            "INDUSIND" in combined -> "IndusInd"
            "IDFC" in combined -> "IDFC First"
            "RBL" in combined -> "RBL"
            "HSBC" in combined -> "HSBC"
            "CITI" in combined -> "Citi"
            "CRED" in combined -> "CRED"
            else -> defaultLabel
        }
    }

    private fun inferUtilityProvider(
        address: String,
        displayName: String,
        body: String,
        type: ReminderType
    ): String? {
        val combined = "$address $displayName $body".uppercase(Locale.US)
        return when (type) {
            ReminderType.BILL_ELECTRICITY -> when {
                "BESCOM" in combined -> "BESCOM"
                "MESCOM" in combined -> "MESCOM"
                "HESCOM" in combined -> "HESCOM"
                "GESCOM" in combined -> "GESCOM"
                "CESCOM" in combined -> "CESCOM"
                "MSEDCL" in combined || "MAHAVITARAN" in combined -> "MSEDCL"
                "TATA POWER" in combined -> "Tata Power"
                "ADANI" in combined -> "Adani"
                "BSES" in combined -> "BSES"
                "TANGEDCO" in combined -> "TANGEDCO"
                "CESC" in combined -> "CESC"
                "TSSPDCL" in combined || "TGSPDCL" in combined -> "TSSPDCL"
                "TSNPDCL" in combined || "TGNPDCL" in combined -> "TSNPDCL"
                "APSPDCL" in combined -> "APSPDCL"
                "APEPDCL" in combined -> "APEPDCL"
                "APCPDCL" in combined -> "APCPDCL"
                "KSEB" in combined -> "KSEB"
                "TORRENT" in combined -> "Torrent Power"
                else -> null
            }
            ReminderType.BILL_WATER -> when {
                "BWSSB" in combined -> "BWSSB"
                "DJB" in combined || "JAL BOARD" in combined -> "DJB"
                "HMWSSB" in combined -> "HMWSSB"
                else -> null
            }
            ReminderType.BILL_GAS -> when {
                "IGL" in combined || "INDRAPRASTHA" in combined -> "IGL"
                "MGL" in combined || "MAHANAGAR" in combined -> "MGL"
                "ADANI" in combined -> "Adani Gas"
                "INDANE" in combined -> "Indane"
                "HP GAS" in combined -> "HP Gas"
                "BHARAT GAS" in combined -> "Bharat Gas"
                else -> null
            }
            ReminderType.BILL_BROADBAND -> when {
                "JIOFIBER" in combined || "JIO FIBER" in combined -> "JioFiber"
                "AIRTEL" in combined -> "Airtel"
                "ACT " in combined || "FIBERNET" in combined -> "ACT"
                "HATHWAY" in combined -> "Hathway"
                "EXCITEL" in combined -> "Excitel"
                "BSNL" in combined -> "BSNL"
                else -> null
            }
            ReminderType.BILL_MOBILE -> when {
                "AIRTEL" in combined -> "Airtel"
                "JIO" in combined -> "Jio"
                "VODAFONE" in combined || "VI " in combined -> "Vi"
                "BSNL" in combined -> "BSNL"
                else -> null
            }
            ReminderType.BILL_DTH -> when {
                "TATA PLAY" in combined || "TATAPLAY" in combined -> "Tata Play"
                "TATA SKY" in combined -> "Tata Sky"
                "AIRTEL" in combined -> "Airtel"
                "DISH" in combined -> "Dish TV"
                "SUN DIRECT" in combined -> "Sun Direct"
                "D2H" in combined -> "d2h"
                else -> null
            }
            else -> null
        }
    }

    private fun extractRoute(body: String): Pair<String?, String?> {
        fromToLabeledRegex.find(body)?.let { m ->
            val from = m.groupValues[1].trim().trimEnd(',', '.', '-')
            val to = m.groupValues[2].trim().trimEnd(',', '.', '-')
            if (from.isNotBlank() && to.isNotBlank()) return from to to
        }
        cityRouteRegex.find(body)?.let { m ->
            val from = m.groupValues[1].trim()
            val to = m.groupValues[2].trim()
            if (from.isNotBlank() && to.isNotBlank()) return from to to
        }
        stationCodeRouteRegex.findAll(body).forEach { m ->
            val from = m.groupValues[1].trim()
            val to = m.groupValues[2].trim()
            val ignoreTokens = setOf("INR", "PNR", "SMS", "OTP", "UPI", "EMI", "DUE", "PAY", "VIA", "FOR", "THE", "AND", "MIN", "MAX", "AMT")
            if (from !in ignoreTokens && to !in ignoreTokens && from != to) {
                return from to to
            }
        }
        return null to null
    }

    fun extractFirstAmount(body: String): String? {
        val match = amountRegex.find(body) ?: return null
        val number = match.groupValues[1].ifBlank { match.groupValues[2] }
        return if (number.isNotBlank()) formatRupees(number) else null
    }

    private fun formatRupees(numberRaw: String): String {
        return "₹${numberRaw.trim()}"
    }

    private fun extractDate(body: String, referenceTimestamp: Long): DateParts? {
        val refCal = Calendar.getInstance().apply { timeInMillis = referenceTimestamp }
        val refYear = refCal.get(Calendar.YEAR)

        // 1. Prefer explicitly labeled due/journey dates (e.g., "Due Date:", "Pay by", "DOJ:", "Expires on")
        strongAlphaDateRegex.find(body)?.let { m ->
            parseAlphaDateMatch(m.groupValues[1], m.groupValues[2], m.groupValues[3], refCal)?.let { return it }
        }
        strongNumericDateRegex.find(body)?.let { m ->
            parseIndianNumericDate(m.groupValues[1], m.groupValues[2], m.groupValues[3])?.let { return it }
        }
        strongIsoDateRegex.find(body)?.let { m ->
            parseIsoDate(m.groupValues[1], m.groupValues[2], m.groupValues[3])?.let { return it }
        }

        // 2. Next prefer generic "on <date>" / "by <date>" labels
        softAlphaDateRegex.find(body)?.let { m ->
            parseAlphaDateMatch(m.groupValues[1], m.groupValues[2], m.groupValues[3], refCal)?.let { return it }
        }
        softNumericDateRegex.find(body)?.let { m ->
            parseIndianNumericDate(m.groupValues[1], m.groupValues[2], m.groupValues[3])?.let { return it }
        }
        softIsoDateRegex.find(body)?.let { m ->
            parseIsoDate(m.groupValues[1], m.groupValues[2], m.groupValues[3])?.let { return it }
        }

        // 3. Fallback to any valid date in the message
        anyAlphaDateRegex.find(body)?.let { m ->
            parseAlphaDateMatch(m.groupValues[1], m.groupValues[2], m.groupValues[3], refCal)?.let { return it }
        }
        anyIsoDateRegex.find(body)?.let { m ->
            parseIsoDate(m.groupValues[1], m.groupValues[2], m.groupValues[3])?.let { return it }
        }
        anyNumericDateRegex.findAll(body).forEach { m ->
            val parsed = parseIndianNumericDate(m.groupValues[1], m.groupValues[2], m.groupValues[3])
            if (parsed != null && parsed.year in (refYear - 1)..(refYear + 3)) {
                return parsed
            }
        }

        return null
    }

    private fun parseAlphaDateMatch(
        dayStr: String,
        monthStr: String,
        yearStr: String,
        refCal: Calendar
    ): DateParts? {
        val day = dayStr.toIntOrNull() ?: return null
        val month = monthMap[monthStr.lowercase(Locale.US)] ?: return null
        if (day !in 1..31) return null

        val year = if (yearStr.isNotBlank()) {
            normalizeYear(yearStr.toIntOrNull() ?: return null)
        } else {
            val currentYear = refCal.get(Calendar.YEAR)
            val currentMonth = refCal.get(Calendar.MONTH)
            // If message is in Dec and mentions Jan, assume next year
            if (currentMonth >= Calendar.OCTOBER && month <= Calendar.FEBRUARY) {
                currentYear + 1
            } else {
                currentYear
            }
        }
        return validateDate(year, month, day)
    }

    private fun parseIndianNumericDate(dayStr: String, monthStr: String, yearStr: String): DateParts? {
        val day = dayStr.toIntOrNull() ?: return null
        val monthOneBased = monthStr.toIntOrNull() ?: return null
        val rawYear = yearStr.toIntOrNull() ?: return null
        if (day !in 1..31 || monthOneBased !in 1..12) return null
        val year = normalizeYear(rawYear)
        return validateDate(year, monthOneBased - 1, day)
    }

    private fun parseIsoDate(yearStr: String, monthStr: String, dayStr: String): DateParts? {
        val year = yearStr.toIntOrNull() ?: return null
        val monthOneBased = monthStr.toIntOrNull() ?: return null
        val day = dayStr.toIntOrNull() ?: return null
        if (day !in 1..31 || monthOneBased !in 1..12) return null
        return validateDate(year, monthOneBased - 1, day)
    }

    private fun normalizeYear(rawYear: Int): Int {
        return if (rawYear < 100) 2000 + rawYear else rawYear
    }

    private fun validateDate(year: Int, monthZeroBased: Int, day: Int): DateParts? {
        if (year !in 2000..2100) return null
        val cal = Calendar.getInstance().apply {
            isLenient = false
            clear()
            set(year, monthZeroBased, day)
        }
        return runCatching {
            cal.timeInMillis
            DateParts(year, monthZeroBased, day)
        }.getOrNull()
    }

    private fun extractTime(body: String): TimeParts? {
        time12hRegex.find(body)?.let { m ->
            val rawHour = m.groupValues[1].toIntOrNull() ?: return@let
            val minute = m.groupValues[2].toIntOrNull() ?: 0
            val amPm = m.groupValues[3].uppercase(Locale.US)
            if (rawHour in 1..12 && minute in 0..59) {
                val hour24 = when {
                    amPm == "AM" && rawHour == 12 -> 0
                    amPm == "PM" && rawHour != 12 -> rawHour + 12
                    else -> rawHour
                }
                val display = String.format(Locale.US, "%d:%02d %s", rawHour, minute, amPm)
                return TimeParts(hour24, minute, display)
            }
        }
        time24hRegex.find(body)?.let { m ->
            val hour = m.groupValues[1].toIntOrNull() ?: return@let
            val minute = m.groupValues[2].toIntOrNull() ?: return@let
            if (hour in 0..23 && minute in 0..59) {
                val display = String.format(Locale.US, "%02d:%02d", hour, minute)
                return TimeParts(hour, minute, display)
            }
        }
        return null
    }

    private fun buildTimestamp(date: DateParts, hour24: Int, minute: Int): Long {
        return Calendar.getInstance().apply {
            clear()
            set(Calendar.YEAR, date.year)
            set(Calendar.MONTH, date.month)
            set(Calendar.DAY_OF_MONTH, date.day)
            set(Calendar.HOUR_OF_DAY, hour24)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    /**
     * Computes a deterministic deduplication key for reminders:
     * 1. When a PNR is present: "PNR:<UPPERCASE_ALPHANUMERIC_PNR>"
     * 2. Otherwise: "<TYPE>|<NORMALIZED_SENDER>|<YYYY-MM-DD>" (+ "|<NORMALIZED_AMOUNT>" when present)
     */
    fun computeDedupeKey(
        type: String,
        address: String,
        dueTimestamp: Long,
        pnr: String?,
        amountDisplay: String?
    ): String {
        val cleanPnr = pnr?.trim()?.uppercase(Locale.US)?.replace(Regex("[^A-Z0-9]"), "")
        if (!cleanPnr.isNullOrBlank()) {
            return "PNR:$cleanPnr"
        }
        val base = computeBaseKey(type = type, address = address, dueTimestamp = dueTimestamp)
        val cleanAmount = normalizeAmountForKey(amountDisplay)
        return if (cleanAmount != null) "$base|$cleanAmount" else base
    }

    fun computeBaseKey(
        type: String,
        address: String,
        dueTimestamp: Long
    ): String {
        val cleanType = type.trim().uppercase(Locale.US).ifBlank { ReminderType.MANUAL.code }
        val normalizedSender = SmsClassifierEngine.normalizeAddress(address)
            .lowercase(Locale.US)
            .ifBlank { "unknown" }
        val dayKey = dayBucketKey(dueTimestamp)
        return "$cleanType|$normalizedSender|$dayKey"
    }

    fun normalizeAmountForKey(amountDisplay: String?): String? {
        if (amountDisplay.isNullOrBlank()) return null
        val numeric = amountDisplay
            .replace("₹", "")
            .replace("INR", "", ignoreCase = true)
            .replace("Rs.", "", ignoreCase = true)
            .replace("Rs", "", ignoreCase = true)
            .replace(",", "")
            .trim()
        val parsed = numeric.toDoubleOrNull() ?: return numeric.takeIf { it.isNotBlank() }
        val roundedPaise = Math.round(parsed * 100.0)
        return if (roundedPaise % 100L == 0L) {
            (roundedPaise / 100L).toString()
        } else {
            String.format(Locale.US, "%.2f", roundedPaise / 100.0)
        }
    }

    fun dayBucketKey(timestampMillis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = timestampMillis }
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }
}
