package com.example.model

enum class SmsCategory(val label: String) {
    PERSONAL("Personal"),
    TRANSACTIONS("Transactions"),
    OTPS("OTPs"),
    PROMOTIONS("Promotions")
}

enum class InboxTab(val label: String) {
    PERSONAL("Personal"),
    TRANSACTIONS("Transactions"),
    REMINDERS("Reminders"),
    PROMOTIONS("Promotions")
}

enum class SearchCategoryFilter(val label: String, val category: SmsCategory?) {
    ALL("All", null),
    PERSONAL("Personal", SmsCategory.PERSONAL),
    TRANSACTIONS("Transactions", SmsCategory.TRANSACTIONS),
    PROMOTIONS("Promotions", SmsCategory.PROMOTIONS),
    OTPS("OTPs", SmsCategory.OTPS)
}

enum class SmsDeliveryStatus {
    NONE,
    SENDING,
    SENT,
    DELIVERED,
    FAILED
}

enum class TransactionDirection {
    DEBIT,
    CREDIT,
    INFO
}

data class TransactionInfo(
    val bankName: String?,
    val amountDisplay: String?,
    val direction: TransactionDirection,
    val accountHint: String? = null
)

data class ClassificationResult(
    val category: SmsCategory,
    val extractedOtp: String? = null,
    val transactionInfo: TransactionInfo? = null,
    val isManualOverride: Boolean = false
)

data class SmsMessageItem(
    val id: Long,
    val threadId: Long,
    val address: String,
    val body: String,
    val timestamp: Long,
    val isIncoming: Boolean,
    val isRead: Boolean,
    val deliveryStatus: SmsDeliveryStatus,
    val category: SmsCategory,
    val extractedOtp: String? = null,
    val transactionInfo: TransactionInfo? = null,
    val isStarred: Boolean = false,
    val isArchived: Boolean = false,
    val isDeleted: Boolean = false,
    val hasReminder: Boolean = false,
    val hasOtp: Boolean = !extractedOtp.isNullOrBlank()
)

data class ConversationThread(
    val threadId: Long,
    val address: String,
    val normalizedAddress: String,
    val displayName: String,
    val isSavedContact: Boolean,
    val latestSnippet: String,
    val timestamp: Long,
    val unreadCount: Int,
    val messageCount: Int,
    val category: SmsCategory,
    val isManualOverride: Boolean,
    val latestOtp: String? = null,
    val latestTransaction: TransactionInfo? = null,
    val isPinned: Boolean = false,
    val pinnedAt: Long = 0L,
    val isMuted: Boolean = false,
    val isBlocked: Boolean = false,
    val isArchived: Boolean = false,
    val hasOtp: Boolean = false,
    val hasStarred: Boolean = false,
    val hasReminder: Boolean = false,
    val latestSmsId: Long = -1L,
    val latestBody: String = ""
)

data class ContactItem(
    val id: String,
    val name: String,
    val phoneNumber: String,
    val normalizedNumber: String
)

enum class ThemePalette(val displayName: String, val subtitle: String) {
    CRISP_EDITORIAL("Crisp Editorial", "Cool alabaster & cobalt ink"),
    OLED_DARK("OLED Dark Privacy", "Pure black & luminous cyan"),
    WARM_ORGANIC("Warm Organic", "Warm linen & terracotta"),
    MATERIAL_YOU("Material You", "Dynamic wallpaper palette")
}

enum class ThemeMode(val displayName: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

data class OtpListItem(
    val smsId: Long,
    val threadId: Long,
    val address: String,
    val displayName: String,
    val body: String,
    val otpCode: String,
    val timestamp: Long,
    val isRead: Boolean,
    val isReplicatedRecord: Boolean = false
)

data class UserPreferences(
    val themePalette: ThemePalette = ThemePalette.CRISP_EDITORIAL,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val autoDeleteOtpsEnabled: Boolean = false,
    val autoMarkReadOnOtpCopy: Boolean = true,
    val sensitiveOtpClipboard: Boolean = true,
    val lastOtpSweepTimestamp: Long = 0L,
    val lastOtpSweepCount: Int = 0,
    val lastBackupTimestamp: Long = 0L,
    val lastBackupSummary: String = "",
    val senderCategoryOverrides: Map<String, SmsCategory> = emptyMap()
)

data class IncomingSendToIntent(
    val address: String,
    val body: String = ""
)
