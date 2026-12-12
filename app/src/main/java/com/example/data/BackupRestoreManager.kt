package com.example.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.example.data.local.MessageMetaEntity
import com.example.data.local.OtpRecordEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.SenderMetaEntity
import com.example.data.local.SmsManagerDatabase
import com.example.domain.ReminderParser
import com.example.domain.ReminderType
import com.example.domain.SmsClassifierEngine
import com.example.model.SmsCategory
import com.example.model.ThemeMode
import com.example.model.ThemePalette
import com.example.sms.worker.OtpCleanupScheduler
import com.example.sms.worker.ReminderNotificationScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets

@Serializable
data class BackupFilePayload(
    val formatMagic: String = "",
    val schemaVersion: Int = 0,
    val exportedAt: Long = 0L,
    val includesSmsMessages: Boolean = false,
    val settings: BackupSettingsDto = BackupSettingsDto(),
    val senderMeta: List<SenderMetaBackupDto> = emptyList(),
    val messageMeta: List<MessageMetaBackupDto> = emptyList(),
    val reminders: List<ReminderBackupDto> = emptyList(),
    val otpRecords: List<OtpRecordBackupDto> = emptyList(),
    val smsMessages: List<SmsMessageBackupDto> = emptyList()
)

@Serializable
data class BackupSettingsDto(
    val themePalette: String = ThemePalette.CRISP_EDITORIAL.name,
    val themeMode: String = ThemeMode.SYSTEM.name,
    val autoDeleteOtpsEnabled: Boolean = false,
    val autoMarkReadOnOtpCopy: Boolean = true,
    val sensitiveOtpClipboard: Boolean = true,
    val senderCategoryOverrides: Map<String, String> = emptyMap()
)

@Serializable
data class SenderMetaBackupDto(
    val normalizedAddress: String = "",
    val address: String = "",
    val displayName: String = "",
    val isPinned: Boolean = false,
    val pinnedAt: Long = 0L,
    val isArchived: Boolean = false,
    val isMuted: Boolean = false,
    val isBlocked: Boolean = false,
    val updatedAt: Long = 0L
)

@Serializable
data class MessageMetaBackupDto(
    val smsId: Long,
    val threadId: Long = -1L,
    val address: String = "",
    val displayName: String = "",
    val body: String = "",
    val timestamp: Long = 0L,
    val isIncoming: Boolean = true,
    val isStarred: Boolean = false,
    val isArchived: Boolean = false,
    val isDeleted: Boolean = false,
    val hasReminder: Boolean = false,
    val deletedAt: Long = 0L,
    val updatedAt: Long = 0L
)

@Serializable
data class ReminderBackupDto(
    val smsId: Long = -1L,
    val threadId: Long = -1L,
    val address: String = "",
    val displayName: String = "",
    val type: String = ReminderType.MANUAL.code,
    val title: String = "",
    val subtitle: String = "",
    val amountDisplay: String? = null,
    val minDueDisplay: String? = null,
    val pnr: String? = null,
    val fromLocation: String? = null,
    val toLocation: String? = null,
    val journeyTimeDisplay: String? = null,
    val dueTimestamp: Long,
    val isCompleted: Boolean = false,
    val isIgnored: Boolean = false,
    val snoozedUntil: Long = 0L,
    val lastNotifiedAt: Long = 0L,
    val createdAt: Long = 0L,
    val dedupeKey: String = ""
)

@Serializable
data class OtpRecordBackupDto(
    val smsId: Long,
    val threadId: Long = -1L,
    val address: String = "",
    val displayName: String = "",
    val body: String = "",
    val otpCode: String = "",
    val timestamp: Long = 0L,
    val copiedAt: Long = 0L
)

@Serializable
data class SmsMessageBackupDto(
    val address: String,
    val body: String,
    val date: Long,
    val dateSent: Long = 0L,
    val read: Int = 1,
    val seen: Int = 1,
    val type: Int = 1,
    val status: Int = -1
)

data class ValidatedBackupPreview(
    val uriString: String,
    val payload: BackupFilePayload,
    val starredCount: Int,
    val archivedCount: Int,
    val blockedCount: Int,
    val pinnedCount: Int,
    val mutedCount: Int,
    val deletedCount: Int,
    val reminderCount: Int,
    val activeReminderCount: Int,
    val otpRecordCount: Int,
    val labelOverrideCount: Int,
    val smsMessageCount: Int
)

/**
 * 100% on-device Backup & Restore engine using Android Storage Access Framework (SAF).
 * Requires zero storage permissions and zero network access.
 */
class BackupRestoreManager(
    private val context: Context,
    private val database: SmsManagerDatabase,
    private val prefsRepository: UserPreferencesRepository,
    private val smsRepository: SmsRepository
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    suspend fun buildBackupPayload(
        includeSmsMessages: Boolean,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): BackupFilePayload = withContext(Dispatchers.IO) {
        onProgress(0.08f, "Reading app preferences and labels...")
        val prefs = prefsRepository.getCurrentPreferences()

        onProgress(0.20f, "Collecting starred, archived, blocked, pinned, and muted data...")
        val senders = database.senderMetaDao().getAllSync()
        val messages = database.messageMetaDao().getAllSync()
        val reminders = database.reminderDao().getAllSync()
        val otpRecords = database.otpRecordDao().getAllSync()

        val exportedSms = if (includeSmsMessages) {
            if (!DefaultSmsRoleHelper.hasReadSmsPermission(context)) {
                emptyList()
            } else {
                onProgress(0.35f, "Reading SMS messages from device...")
                smsRepository.exportAllSmsForBackup { processed, total ->
                    val ratio = if (total > 0) processed.toFloat() / total.toFloat() else 1f
                    onProgress(0.35f + ratio * 0.35f, "Exporting SMS messages ($processed / $total)...")
                }.map { rec ->
                    SmsMessageBackupDto(
                        address = rec.address,
                        body = rec.body,
                        date = rec.date,
                        dateSent = rec.dateSent,
                        read = rec.read,
                        seen = rec.seen,
                        type = rec.type,
                        status = rec.status
                    )
                }
            }
        } else {
            emptyList()
        }

        onProgress(0.75f, "Packaging single backup file...")
        val exportedAt = System.currentTimeMillis()
        BackupFilePayload(
            formatMagic = FORMAT_MAGIC,
            schemaVersion = CURRENT_SCHEMA_VERSION,
            exportedAt = exportedAt,
            includesSmsMessages = includeSmsMessages && exportedSms.isNotEmpty(),
            settings = BackupSettingsDto(
                themePalette = prefs.themePalette.name,
                themeMode = prefs.themeMode.name,
                autoDeleteOtpsEnabled = prefs.autoDeleteOtpsEnabled,
                autoMarkReadOnOtpCopy = prefs.autoMarkReadOnOtpCopy,
                sensitiveOtpClipboard = prefs.sensitiveOtpClipboard,
                senderCategoryOverrides = prefs.senderCategoryOverrides.mapValues { it.value.name }
            ),
            senderMeta = senders.map {
                SenderMetaBackupDto(
                    normalizedAddress = it.normalizedAddress,
                    address = it.address,
                    displayName = it.displayName,
                    isPinned = it.isPinned,
                    pinnedAt = it.pinnedAt,
                    isArchived = it.isArchived,
                    isMuted = it.isMuted,
                    isBlocked = it.isBlocked,
                    updatedAt = it.updatedAt
                )
            },
            messageMeta = messages.map {
                MessageMetaBackupDto(
                    smsId = it.smsId,
                    threadId = it.threadId,
                    address = it.address,
                    displayName = it.displayName,
                    body = it.body,
                    timestamp = it.timestamp,
                    isIncoming = it.isIncoming,
                    isStarred = it.isStarred,
                    isArchived = it.isArchived,
                    isDeleted = it.isDeleted,
                    hasReminder = it.hasReminder,
                    deletedAt = it.deletedAt,
                    updatedAt = it.updatedAt
                )
            },
            reminders = reminders.map {
                ReminderBackupDto(
                    smsId = it.smsId,
                    threadId = it.threadId,
                    address = it.address,
                    displayName = it.displayName,
                    type = it.type,
                    title = it.title,
                    subtitle = it.subtitle,
                    amountDisplay = it.amountDisplay,
                    minDueDisplay = it.minDueDisplay,
                    pnr = it.pnr,
                    fromLocation = it.fromLocation,
                    toLocation = it.toLocation,
                    journeyTimeDisplay = it.journeyTimeDisplay,
                    dueTimestamp = it.dueTimestamp,
                    isCompleted = it.isCompleted,
                    isIgnored = it.isIgnored,
                    snoozedUntil = it.snoozedUntil,
                    lastNotifiedAt = it.lastNotifiedAt,
                    createdAt = it.createdAt,
                    dedupeKey = it.dedupeKey
                )
            },
            otpRecords = otpRecords.map {
                OtpRecordBackupDto(
                    smsId = it.smsId,
                    threadId = it.threadId,
                    address = it.address,
                    displayName = it.displayName,
                    body = it.body,
                    otpCode = it.otpCode,
                    timestamp = it.timestamp,
                    copiedAt = it.copiedAt
                )
            },
            smsMessages = exportedSms
        )
    }

    suspend fun exportToJson(
        includeSmsMessages: Boolean = false,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildBackupPayload(includeSmsMessages, onProgress)
            json.encodeToString(payload)
        }
    }

    suspend fun exportToUri(
        uri: Uri,
        includeSmsMessages: Boolean,
        onProgress: (Float, String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildBackupPayload(includeSmsMessages, onProgress)

            onProgress(0.86f, "Writing backup to chosen location...")
            val encoded = json.encodeToString(payload)
            val outputStream = context.contentResolver.openOutputStream(uri, "wt")
                ?: throw IllegalStateException("Could not open destination file for writing.")
            outputStream.use { os ->
                OutputStreamWriter(os, StandardCharsets.UTF_8).use { writer ->
                    writer.write(encoded)
                    writer.flush()
                }
            }

            val summaryParts = buildList {
                val starred = payload.messageMeta.count { it.isStarred && !it.isDeleted }
                val archived = payload.senderMeta.count { it.isArchived && !it.isBlocked } +
                    payload.messageMeta.count { it.isArchived && !it.isDeleted }
                val blocked = payload.senderMeta.count { it.isBlocked }
                if (starred > 0) add("$starred starred")
                if (archived > 0) add("$archived archived")
                if (blocked > 0) add("$blocked blocked")
                if (payload.reminders.isNotEmpty()) add("${payload.reminders.size} reminders")
                if (payload.smsMessages.isNotEmpty()) add("${payload.smsMessages.size} SMS")
                if (isEmpty()) add("App settings & metadata")
            }
            val summaryText = summaryParts.joinToString(" · ")
            prefsRepository.recordBackup(summary = summaryText, timestamp = payload.exportedAt)

            onProgress(1f, "Backup complete")
            if (includeSmsMessages && payload.smsMessages.isNotEmpty()) {
                "Backup saved with ${payload.smsMessages.size} SMS messages and app data."
            } else {
                "Backup saved ($summaryText)."
            }
        }
    }

    fun validateJson(rawText: String, uriString: String = ""): Result<ValidatedBackupPreview> = runCatching {
        if (rawText.isBlank()) {
            throw IllegalArgumentException("The selected backup file is empty.")
        }
        val trimmed = rawText.trimStart()
        if (!trimmed.startsWith("{")) {
            throw IllegalArgumentException("Invalid file format. Please select a JSON backup exported by Sms Manager.")
        }

        val payload = try {
            json.decodeFromString<BackupFilePayload>(rawText)
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "This file is not a valid Sms Manager backup (${e.localizedMessage ?: "malformed JSON"})."
            )
        }

        validatePayloadOrThrow(payload)

        ValidatedBackupPreview(
            uriString = uriString,
            payload = payload,
            starredCount = payload.messageMeta.count { it.isStarred && !it.isDeleted },
            archivedCount = payload.senderMeta.count { it.isArchived && !it.isBlocked } +
                payload.messageMeta.count { it.isArchived && !it.isDeleted },
            blockedCount = payload.senderMeta.count { it.isBlocked },
            pinnedCount = payload.senderMeta.count { it.isPinned },
            mutedCount = payload.senderMeta.count { it.isMuted && !it.isBlocked },
            deletedCount = payload.messageMeta.count { it.isDeleted },
            reminderCount = payload.reminders.size,
            activeReminderCount = payload.reminders.count { !it.isCompleted && !it.isIgnored },
            otpRecordCount = payload.otpRecords.size,
            labelOverrideCount = payload.settings.senderCategoryOverrides.size,
            smsMessageCount = payload.smsMessages.size
        )
    }

    suspend fun validateFromUri(uri: Uri): Result<ValidatedBackupPreview> = withContext(Dispatchers.IO) {
        runCatching {
            val fileDescriptorSize = runCatching {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            }.getOrDefault(-1L)
            if (fileDescriptorSize > MAX_BACKUP_BYTES) {
                throw IllegalArgumentException("Selected file is too large to be an Sms Manager backup.")
            }

            val inputStream = context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Could not open the selected file.")
            val rawText = inputStream.use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { reader ->
                    reader.readText()
                }
            }

            validateJson(rawText = rawText, uriString = uri.toString()).getOrThrow()
        }
    }

    suspend fun restoreFromJson(
        rawText: String,
        restoreSmsMessages: Boolean = false,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<String> {
        val preview = validateJson(rawText).getOrElse { return Result.failure(it) }
        return restoreFromPayload(
            payload = preview.payload,
            restoreSmsMessages = restoreSmsMessages,
            onProgress = onProgress
        )
    }

    suspend fun restoreFromPayload(
        payload: BackupFilePayload,
        restoreSmsMessages: Boolean,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            // Always validate payload integrity before touching existing database or preferences
            validatePayloadOrThrow(payload)

            onProgress(0.12f, "Restoring starred, archived, blocked, pinned, and muted records...")
            val senderEntities = payload.senderMeta.mapNotNull { dto ->
                val normalized = dto.normalizedAddress.ifBlank {
                    SmsClassifierEngine.normalizeAddress(dto.address)
                }
                if (normalized.isBlank()) return@mapNotNull null
                SenderMetaEntity(
                    normalizedAddress = normalized,
                    address = dto.address.ifBlank { normalized },
                    displayName = dto.displayName.ifBlank { dto.address.ifBlank { normalized } },
                    isPinned = dto.isPinned,
                    pinnedAt = dto.pinnedAt,
                    isArchived = dto.isArchived,
                    isMuted = dto.isMuted,
                    isBlocked = dto.isBlocked,
                    updatedAt = dto.updatedAt
                )
            }
            val messageEntities = payload.messageMeta.map {
                MessageMetaEntity(
                    smsId = it.smsId,
                    threadId = it.threadId,
                    address = it.address,
                    displayName = it.displayName.ifBlank { it.address },
                    body = it.body,
                    timestamp = it.timestamp,
                    isIncoming = it.isIncoming,
                    isStarred = it.isStarred,
                    isArchived = it.isArchived,
                    isDeleted = it.isDeleted,
                    hasReminder = it.hasReminder,
                    deletedAt = it.deletedAt,
                    updatedAt = it.updatedAt
                )
            }
            val reminderEntities = payload.reminders
                .map {
                    val normalizedType = ReminderType.fromCode(it.type).code
                    val key = it.dedupeKey.ifBlank {
                        ReminderParser.computeDedupeKey(
                            type = normalizedType,
                            address = it.address,
                            dueTimestamp = it.dueTimestamp,
                            pnr = it.pnr,
                            amountDisplay = it.amountDisplay
                        )
                    }
                    ReminderEntity(
                        id = 0L,
                        smsId = it.smsId,
                        threadId = it.threadId,
                        address = it.address,
                        displayName = it.displayName.ifBlank { it.address },
                        type = normalizedType,
                        title = it.title.ifBlank { ReminderType.fromCode(normalizedType).label },
                        subtitle = it.subtitle,
                        amountDisplay = it.amountDisplay,
                        minDueDisplay = it.minDueDisplay,
                        pnr = it.pnr,
                        fromLocation = it.fromLocation,
                        toLocation = it.toLocation,
                        journeyTimeDisplay = it.journeyTimeDisplay,
                        dueTimestamp = it.dueTimestamp,
                        isCompleted = it.isCompleted,
                        isIgnored = it.isIgnored,
                        snoozedUntil = it.snoozedUntil,
                        lastNotifiedAt = it.lastNotifiedAt,
                        createdAt = it.createdAt,
                        dedupeKey = key
                    )
                }
                .groupBy { it.dedupeKey }
                .values
                .map { group ->
                    val latest = group.maxBy { it.createdAt }
                    latest.copy(
                        isCompleted = group.any { it.isCompleted },
                        isIgnored = latest.isIgnored,
                        snoozedUntil = group.maxOf { it.snoozedUntil },
                        lastNotifiedAt = group.maxOf { it.lastNotifiedAt }
                    )
                }
            val otpEntities = payload.otpRecords.map {
                OtpRecordEntity(
                    smsId = it.smsId,
                    threadId = it.threadId,
                    address = it.address,
                    displayName = it.displayName.ifBlank { it.address },
                    body = it.body,
                    otpCode = it.otpCode,
                    timestamp = it.timestamp,
                    copiedAt = it.copiedAt
                )
            }

            val previousReminderIds = database.reminderDao().getAllSync().map { it.id }

            database.withTransaction {
                database.senderMetaDao().clearAll()
                database.messageMetaDao().clearAll()
                database.reminderDao().clearAll()
                database.otpRecordDao().clearAll()

                if (senderEntities.isNotEmpty()) database.senderMetaDao().upsertAll(senderEntities)
                if (messageEntities.isNotEmpty()) database.messageMetaDao().upsertAll(messageEntities)
                if (reminderEntities.isNotEmpty()) database.reminderDao().upsertAll(reminderEntities)
                if (otpEntities.isNotEmpty()) database.otpRecordDao().upsertAll(otpEntities)
            }

            onProgress(0.42f, "Restoring theme, OTP rules, and sender labels...")
            val palette = runCatching { ThemePalette.valueOf(payload.settings.themePalette) }
                .getOrDefault(ThemePalette.CRISP_EDITORIAL)
            val mode = runCatching { ThemeMode.valueOf(payload.settings.themeMode) }
                .getOrDefault(ThemeMode.SYSTEM)
            val overrides = payload.settings.senderCategoryOverrides.mapNotNull { (addr, catName) ->
                runCatching { SmsCategory.valueOf(catName) }.getOrNull()?.let { addr to it }
            }.toMap()

            prefsRepository.restorePreferences(
                themePalette = palette,
                themeMode = mode,
                autoDeleteOtpsEnabled = payload.settings.autoDeleteOtpsEnabled,
                autoMarkReadOnOtpCopy = payload.settings.autoMarkReadOnOtpCopy,
                sensitiveOtpClipboard = payload.settings.sensitiveOtpClipboard,
                senderCategoryOverrides = overrides
            )
            runCatching {
                OtpCleanupScheduler.syncSchedule(context, payload.settings.autoDeleteOtpsEnabled)
            }

            onProgress(0.52f, "Rescheduling active reminder alerts...")
            runCatching {
                previousReminderIds.forEach { oldId ->
                    com.example.sms.notification.SmsNotificationHelper.cancelReminderNotification(context, oldId)
                    ReminderNotificationScheduler.cancelForReminder(context, oldId)
                }
                database.reminderDao().getAllSync()
                    .filter { !it.isCompleted && !it.isIgnored }
                    .forEach { reminder ->
                        ReminderNotificationScheduler.scheduleForReminder(
                            context = context,
                            reminder = reminder
                        )
                    }
            }

            val smsResultNote = if (restoreSmsMessages && payload.smsMessages.isNotEmpty()) {
                if (!DefaultSmsRoleHelper.isDefaultSmsApp(context)) {
                    " App data restored; set Sms Manager as Default SMS App to also restore SMS messages."
                } else {
                    onProgress(0.58f, "Restoring SMS messages through Default SMS role...")
                    val rawRecords = payload.smsMessages.map {
                        RawSmsBackupRecord(
                            address = it.address,
                            body = it.body,
                            date = it.date,
                            dateSent = it.dateSent,
                            read = it.read,
                            seen = it.seen,
                            type = it.type,
                            status = it.status
                        )
                    }
                    val (inserted, skipped) = smsRepository.restoreSmsFromBackup(rawRecords) { processed, total ->
                        val ratio = if (total > 0) processed.toFloat() / total.toFloat() else 1f
                        onProgress(0.58f + ratio * 0.38f, "Restoring SMS messages ($processed / $total)...")
                    }
                    " Restored $inserted SMS (${skipped} already present)."
                }
            } else {
                ""
            }

            onProgress(1f, "Restore complete")
            "App data restored successfully.$smsResultNote"
        }
    }

    private fun validatePayloadOrThrow(payload: BackupFilePayload) {
        if (payload.formatMagic != FORMAT_MAGIC) {
            throw IllegalArgumentException(
                "Unrecognized backup signature. Only files exported by Sms Manager can be restored."
            )
        }
        if (payload.schemaVersion !in 1..CURRENT_SCHEMA_VERSION) {
            throw IllegalArgumentException(
                "Backup version ${payload.schemaVersion} is not supported by this version of Sms Manager."
            )
        }
        if (payload.exportedAt <= 0L) {
            throw IllegalArgumentException("Backup file is missing a valid export timestamp.")
        }
    }

    companion object {
        const val FORMAT_MAGIC = "SMS_MANAGER_OFFLINE_BACKUP"
        const val CURRENT_SCHEMA_VERSION = 2
        private const val MAX_BACKUP_BYTES = 100L * 1024L * 1024L // 100 MB safety guard
    }
}
