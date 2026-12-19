package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.ConversationThread
import com.example.model.SmsCategory
import com.example.model.TransactionDirection
import com.example.model.TransactionInfo

@Entity(tableName = "conversation_cache")
data class ConversationCacheEntity(
    @PrimaryKey val threadId: Long,
    val address: String,
    val normalizedAddress: String,
    val displayName: String,
    val isSavedContact: Boolean,
    val latestSnippet: String,
    val timestamp: Long,
    val unreadCount: Int,
    val messageCount: Int,
    val category: String,
    val isManualOverride: Boolean,
    val latestOtp: String?,
    val txBankName: String?,
    val txAmountDisplay: String?,
    val txDirection: String?,
    val txAccountHint: String?,
    val isPinned: Boolean,
    val pinnedAt: Long,
    val isMuted: Boolean,
    val isBlocked: Boolean,
    val isArchived: Boolean,
    val hasOtp: Boolean,
    val hasStarred: Boolean,
    val hasReminder: Boolean,
    val latestSmsId: Long,
    val latestBody: String
) {
    fun toConversationThread(): ConversationThread {
        val parsedCategory = runCatching { SmsCategory.valueOf(category) }
            .getOrDefault(SmsCategory.PERSONAL)
        val parsedDirection = txDirection?.let { dir ->
            runCatching { TransactionDirection.valueOf(dir) }.getOrNull()
        }
        val txInfo = if (parsedDirection != null) {
            TransactionInfo(
                bankName = txBankName,
                amountDisplay = txAmountDisplay,
                direction = parsedDirection,
                accountHint = txAccountHint
            )
        } else {
            null
        }
        return ConversationThread(
            threadId = threadId,
            address = address,
            normalizedAddress = normalizedAddress,
            displayName = displayName,
            isSavedContact = isSavedContact,
            latestSnippet = latestSnippet,
            timestamp = timestamp,
            unreadCount = unreadCount,
            messageCount = messageCount,
            category = parsedCategory,
            isManualOverride = isManualOverride,
            latestOtp = latestOtp,
            latestTransaction = txInfo,
            isPinned = isPinned,
            pinnedAt = pinnedAt,
            isMuted = isMuted,
            isBlocked = isBlocked,
            isArchived = isArchived,
            hasOtp = hasOtp,
            hasStarred = hasStarred,
            hasReminder = hasReminder,
            latestSmsId = latestSmsId,
            latestBody = latestBody
        )
    }
}

fun ConversationThread.toCacheEntity(): ConversationCacheEntity = ConversationCacheEntity(
    threadId = threadId,
    address = address,
    normalizedAddress = normalizedAddress,
    displayName = displayName,
    isSavedContact = isSavedContact,
    latestSnippet = latestSnippet,
    timestamp = timestamp,
    unreadCount = unreadCount,
    messageCount = messageCount,
    category = category.name,
    isManualOverride = isManualOverride,
    latestOtp = latestOtp,
    txBankName = latestTransaction?.bankName,
    txAmountDisplay = latestTransaction?.amountDisplay,
    txDirection = latestTransaction?.direction?.name,
    txAccountHint = latestTransaction?.accountHint,
    isPinned = isPinned,
    pinnedAt = pinnedAt,
    isMuted = isMuted,
    isBlocked = isBlocked,
    isArchived = isArchived,
    hasOtp = hasOtp,
    hasStarred = hasStarred,
    hasReminder = hasReminder,
    latestSmsId = latestSmsId,
    latestBody = latestBody
)
