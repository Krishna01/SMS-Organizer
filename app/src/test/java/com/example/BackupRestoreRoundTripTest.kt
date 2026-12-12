package com.example

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.BackupRestoreManager
import com.example.data.SmsRepository
import com.example.data.UserPreferencesRepository
import com.example.data.local.MessageMetaEntity
import com.example.data.local.OtpRecordEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.SenderMetaEntity
import com.example.data.local.SmsManagerDatabase
import com.example.domain.ReminderParser
import com.example.domain.ReminderType
import com.example.model.SmsCategory
import com.example.model.ThemeMode
import com.example.model.ThemePalette
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BackupRestoreRoundTripTest {

    private lateinit var context: Context
    private lateinit var database: SmsManagerDatabase
    private lateinit var prefsRepository: UserPreferencesRepository
    private lateinit var manager: BackupRestoreManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, SmsManagerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefsRepository = UserPreferencesRepository(context)
        manager = BackupRestoreManager(
            context = context,
            database = database,
            prefsRepository = prefsRepository,
            smsRepository = SmsRepository(context)
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun roundTrip_exportWipeRestore_preservesAllTablesAndPreferences() = runBlocking {
        // 1. Seed message_meta (starred, archived, deleted, hasReminder)
        val starredMsg = MessageMetaEntity(
            smsId = 101L,
            threadId = 10L,
            address = "AD-HDFCBK",
            displayName = "HDFC Bank",
            body = "HDFC Credit Card Total Amt Due Rs. 12,400 due on 28-Dec-2026.",
            timestamp = 1_765_400_000_000L,
            isIncoming = true,
            isStarred = true,
            isArchived = false,
            isDeleted = false,
            hasReminder = true,
            deletedAt = 0L,
            updatedAt = 1_765_400_001_000L
        )
        val archivedMsg = MessageMetaEntity(
            smsId = 102L,
            threadId = 11L,
            address = "+919876543210",
            displayName = "Aarav",
            body = "Archived note from Aarav",
            timestamp = 1_765_401_000_000L,
            isIncoming = true,
            isStarred = false,
            isArchived = true,
            isDeleted = false,
            hasReminder = false,
            deletedAt = 0L,
            updatedAt = 1_765_401_001_000L
        )
        val deletedMsg = MessageMetaEntity(
            smsId = 103L,
            threadId = 12L,
            address = "VM-PROMO",
            displayName = "MegaDeals",
            body = "Flat 50% off today only!",
            timestamp = 1_765_402_000_000L,
            isIncoming = true,
            isStarred = false,
            isArchived = false,
            isDeleted = true,
            hasReminder = false,
            deletedAt = 1_765_402_500_000L,
            updatedAt = 1_765_402_500_000L
        )
        database.messageMetaDao().upsertAll(listOf(starredMsg, archivedMsg, deletedMsg))

        // 2. Seed sender_meta (pinned, muted, blocked, archived)
        val pinnedMutedSender = SenderMetaEntity(
            normalizedAddress = "9876543210",
            address = "+919876543210",
            displayName = "Aarav",
            isPinned = true,
            pinnedAt = 1_765_403_000_000L,
            isArchived = false,
            isMuted = true,
            isBlocked = false,
            updatedAt = 1_765_403_000_000L
        )
        val blockedSender = SenderMetaEntity(
            normalizedAddress = "SPAMMER",
            address = "VM-SPAMMER",
            displayName = "Spam Promo",
            isPinned = false,
            pinnedAt = 0L,
            isArchived = false,
            isMuted = false,
            isBlocked = true,
            updatedAt = 1_765_403_100_000L
        )
        val archivedSender = SenderMetaEntity(
            normalizedAddress = "OLDBANK",
            address = "AX-OLDBANK",
            displayName = "Old Bank",
            isPinned = false,
            pinnedAt = 0L,
            isArchived = true,
            isMuted = false,
            isBlocked = false,
            updatedAt = 1_765_403_200_000L
        )
        database.senderMetaDao().upsertAll(listOf(pinnedMutedSender, blockedSender, archivedSender))

        // 3. Seed reminders (including isCompleted, snoozedUntil, lastNotifiedAt, PNR, route, dedupeKey)
        val paidBillReminder = ReminderEntity(
            smsId = 101L,
            threadId = 10L,
            address = "AD-HDFCBK",
            displayName = "HDFC Bank",
            type = ReminderType.BILL_CREDIT_CARD.code,
            title = "HDFC Credit Card Bill",
            subtitle = "Total Due: ₹12,400 · Min Due: ₹620",
            amountDisplay = "₹12,400",
            minDueDisplay = "₹620",
            dueTimestamp = 1_798_428_600_000L,
            isCompleted = true,
            snoozedUntil = 0L,
            lastNotifiedAt = 1_798_342_200_000L,
            createdAt = 1_765_404_000_000L,
            dedupeKey = ReminderParser.computeDedupeKey(
                type = ReminderType.BILL_CREDIT_CARD.code,
                address = "AD-HDFCBK",
                dueTimestamp = 1_798_428_600_000L,
                pnr = null,
                amountDisplay = "₹12,400"
            )
        )
        val snoozedTrainReminder = ReminderEntity(
            smsId = 201L,
            threadId = 20L,
            address = "AD-IRCTCi",
            displayName = "IRCTC",
            type = ReminderType.TRAVEL_TRAIN.code,
            title = "Train #12952 · NDLS → BCT",
            subtitle = "PNR: 4521897634 · Dep 16:55",
            amountDisplay = "₹2,140",
            pnr = "4521897634",
            fromLocation = "NDLS",
            toLocation = "BCT",
            journeyTimeDisplay = "16:55",
            dueTimestamp = 1_797_612_900_000L,
            isCompleted = false,
            snoozedUntil = 1_797_540_000_000L,
            lastNotifiedAt = 1_797_526_500_000L,
            createdAt = 1_765_404_100_000L,
            dedupeKey = "PNR:4521897634"
        )
        val ignoredUtilityReminder = ReminderEntity(
            smsId = 202L,
            threadId = 21L,
            address = "VM-BESCOM",
            displayName = "BESCOM",
            type = ReminderType.BILL_ELECTRICITY.code,
            title = "BESCOM Electricity Bill",
            subtitle = "Consumer bill",
            amountDisplay = "₹980",
            dueTimestamp = 1_798_515_000_000L,
            isCompleted = false,
            isIgnored = true,
            snoozedUntil = 0L,
            lastNotifiedAt = 0L,
            createdAt = 1_765_404_200_000L,
            dedupeKey = ReminderParser.computeDedupeKey(
                type = ReminderType.BILL_ELECTRICITY.code,
                address = "VM-BESCOM",
                dueTimestamp = 1_798_515_000_000L,
                pnr = null,
                amountDisplay = "₹980"
            )
        )
        database.reminderDao().upsertAll(listOf(paidBillReminder, snoozedTrainReminder, ignoredUtilityReminder))

        // 4. Seed otp_records
        val otpRecord = OtpRecordEntity(
            smsId = 301L,
            threadId = 30L,
            address = "AD-HDFCBK",
            displayName = "HDFC Bank",
            body = "834921 is your OTP for HDFC login.",
            otpCode = "834921",
            timestamp = 1_765_405_000_000L,
            copiedAt = 1_765_405_010_000L
        )
        database.otpRecordDao().upsert(otpRecord)

        // 5. Seed non-default user preferences
        val expectedOverrides = mapOf(
            "HDFCBK" to SmsCategory.TRANSACTIONS,
            "9876543210" to SmsCategory.PERSONAL
        )
        prefsRepository.restorePreferences(
            themePalette = ThemePalette.WARM_ORGANIC,
            themeMode = ThemeMode.DARK,
            autoDeleteOtpsEnabled = true,
            autoMarkReadOnOtpCopy = false,
            sensitiveOtpClipboard = false,
            senderCategoryOverrides = expectedOverrides
        )

        // 6. Export to JSON
        val exportedJson = manager.exportToJson(includeSmsMessages = false).getOrThrow()

        // Validate preview summary counts
        val preview = manager.validateJson(exportedJson).getOrThrow()
        assertEquals(1, preview.starredCount)
        assertEquals(2, preview.archivedCount) // 1 archived sender + 1 archived message
        assertEquals(1, preview.blockedCount)
        assertEquals(1, preview.pinnedCount)
        assertEquals(1, preview.mutedCount)
        assertEquals(1, preview.deletedCount)
        assertEquals(3, preview.reminderCount)
        assertEquals(1, preview.activeReminderCount)
        assertEquals(1, preview.otpRecordCount)
        assertEquals(2, preview.labelOverrideCount)

        // 7. Wipe ALL database tables and reset preferences to opposite defaults
        database.senderMetaDao().clearAll()
        database.messageMetaDao().clearAll()
        database.reminderDao().clearAll()
        database.otpRecordDao().clearAll()
        prefsRepository.restorePreferences(
            themePalette = ThemePalette.CRISP_EDITORIAL,
            themeMode = ThemeMode.LIGHT,
            autoDeleteOtpsEnabled = false,
            autoMarkReadOnOtpCopy = true,
            sensitiveOtpClipboard = true,
            senderCategoryOverrides = emptyMap()
        )
        assertTrue(database.messageMetaDao().getAllSync().isEmpty())
        assertTrue(database.senderMetaDao().getAllSync().isEmpty())
        assertTrue(database.reminderDao().getAllSync().isEmpty())
        assertTrue(database.otpRecordDao().getAllSync().isEmpty())

        // 8. Restore from exported JSON
        val restoreResult = manager.restoreFromJson(exportedJson, restoreSmsMessages = false)
        assertTrue("Restore should succeed: ${restoreResult.exceptionOrNull()}", restoreResult.isSuccess)

        // 9. Compare EVERY table and preference against original seed data
        val restoredMessages = database.messageMetaDao().getAllSync().associateBy { it.smsId }
        assertEquals(3, restoredMessages.size)
        assertEquals(starredMsg, restoredMessages[101L])
        assertEquals(archivedMsg, restoredMessages[102L])
        assertEquals(deletedMsg, restoredMessages[103L])

        val restoredSenders = database.senderMetaDao().getAllSync().associateBy { it.normalizedAddress }
        assertEquals(3, restoredSenders.size)
        assertEquals(pinnedMutedSender, restoredSenders["9876543210"])
        assertEquals(blockedSender, restoredSenders["SPAMMER"])
        assertEquals(archivedSender, restoredSenders["OLDBANK"])

        val restoredReminders = database.reminderDao().getAllSync().associateBy { it.dedupeKey }
        assertEquals(3, restoredReminders.size)
        val restoredBill = restoredReminders[paidBillReminder.dedupeKey]
        assertNotNull(restoredBill)
        assertEquals(paidBillReminder.copy(id = restoredBill!!.id), restoredBill)
        assertTrue(restoredBill.isCompleted)
        assertFalse(restoredBill.isIgnored)

        val restoredTrain = restoredReminders["PNR:4521897634"]
        assertNotNull(restoredTrain)
        assertEquals(snoozedTrainReminder.copy(id = restoredTrain!!.id), restoredTrain)
        assertFalse(restoredTrain.isCompleted)
        assertFalse(restoredTrain.isIgnored)
        assertEquals(1_797_540_000_000L, restoredTrain.snoozedUntil)
        assertEquals(1_797_526_500_000L, restoredTrain.lastNotifiedAt)

        val restoredIgnored = restoredReminders[ignoredUtilityReminder.dedupeKey]
        assertNotNull(restoredIgnored)
        assertEquals(ignoredUtilityReminder.copy(id = restoredIgnored!!.id), restoredIgnored)
        assertTrue(restoredIgnored.isIgnored)

        val restoredOtps = database.otpRecordDao().getAllSync()
        assertEquals(listOf(otpRecord), restoredOtps)

        val restoredPrefs = prefsRepository.getCurrentPreferences()
        assertEquals(ThemePalette.WARM_ORGANIC, restoredPrefs.themePalette)
        assertEquals(ThemeMode.DARK, restoredPrefs.themeMode)
        assertTrue(restoredPrefs.autoDeleteOtpsEnabled)
        assertFalse(restoredPrefs.autoMarkReadOnOtpCopy)
        assertFalse(restoredPrefs.sensitiveOtpClipboard)
        assertEquals(expectedOverrides, restoredPrefs.senderCategoryOverrides)
    }

    @Test
    fun restore_olderSchemaVersionV1Backup_migratesAndRestoresCleanly() = runBlocking {
        // Simulates a v1 backup missing newer fields (dedupeKey, minDueDisplay, journeyTimeDisplay,
        // otpRecords, sensitiveOtpClipboard, hasReminder) and containing legacy BILL_UTILITY + duplicate PNR.
        val legacyV1Json = """
            {
              "formatMagic": "${BackupRestoreManager.FORMAT_MAGIC}",
              "schemaVersion": 1,
              "exportedAt": 1750000000000,
              "settings": {
                "themePalette": "OLED_DARK",
                "themeMode": "DARK",
                "autoDeleteOtpsEnabled": true,
                "senderCategoryOverrides": {
                  "BESCOM": "TRANSACTIONS"
                }
              },
              "senderMeta": [
                {
                  "address": "+91-9988776655",
                  "isPinned": true,
                  "isMuted": true
                }
              ],
              "messageMeta": [
                {
                  "smsId": 501,
                  "address": "VK-BESCOM",
                  "body": "BESCOM bill Rs 1,200 due 25-Dec-2026",
                  "isStarred": true
                }
              ],
              "reminders": [
                {
                  "smsId": 501,
                  "address": "VK-BESCOM",
                  "displayName": "BESCOM",
                  "type": "BILL_UTILITY",
                  "title": "BESCOM Bill",
                  "amountDisplay": "₹1,200",
                  "dueTimestamp": 1798169400000,
                  "isCompleted": false,
                  "createdAt": 1750000001000
                },
                {
                  "smsId": 601,
                  "address": "AD-IRCTCi",
                  "displayName": "IRCTC",
                  "type": "TRAVEL_TRAIN",
                  "title": "Train #12952",
                  "pnr": "4521897634",
                  "dueTimestamp": 1797612900000,
                  "isCompleted": true,
                  "createdAt": 1750000001000
                },
                {
                  "smsId": 602,
                  "address": "AD-IRCTCi",
                  "displayName": "IRCTC",
                  "type": "TRAVEL_TRAIN",
                  "title": "Train #12952 Chart Prepared",
                  "pnr": "4521897634",
                  "dueTimestamp": 1797612900000,
                  "isCompleted": false,
                  "snoozedUntil": 1797500000000,
                  "createdAt": 1750000002000
                }
              ]
            }
        """.trimIndent()

        val result = manager.restoreFromJson(legacyV1Json, restoreSmsMessages = false)
        assertTrue("v1 restore should succeed: ${result.exceptionOrNull()}", result.isSuccess)

        val senders = database.senderMetaDao().getAllSync()
        assertEquals(1, senders.size)
        assertEquals("9988776655", senders[0].normalizedAddress)
        assertTrue(senders[0].isPinned)
        assertTrue(senders[0].isMuted)

        val messages = database.messageMetaDao().getAllSync()
        assertEquals(1, messages.size)
        assertTrue(messages[0].isStarred)

        val reminders = database.reminderDao().getAllSync()
        assertEquals(2, reminders.size) // 3 legacy rows deduplicated cleanly to 2

        val electricity = reminders.first { it.smsId == 501L }
        assertEquals(ReminderType.BILL_ELECTRICITY.code, electricity.type)
        assertTrue(electricity.dedupeKey.startsWith("BILL_ELECTRICITY|"))

        val train = reminders.first { it.pnr == "4521897634" }
        assertEquals("PNR:4521897634", train.dedupeKey)
        assertTrue("Completed flag must be preserved across duplicate v1 reminders", train.isCompleted)
        assertEquals(1_797_500_000_000L, train.snoozedUntil)

        val prefs = prefsRepository.getCurrentPreferences()
        assertEquals(ThemePalette.OLED_DARK, prefs.themePalette)
        assertEquals(ThemeMode.DARK, prefs.themeMode)
        assertTrue(prefs.autoDeleteOtpsEnabled)
        assertEquals(mapOf("BESCOM" to SmsCategory.TRANSACTIONS), prefs.senderCategoryOverrides)
    }

    @Test
    fun restore_corruptOrInvalidFiles_returnsClearErrorWithoutModifyingExistingData() = runBlocking {
        // Seed existing data that MUST remain untouched after failed restores
        val existingSender = SenderMetaEntity(
            normalizedAddress = "HDFCBK",
            address = "AD-HDFCBK",
            displayName = "HDFC Bank",
            isPinned = true,
            pinnedAt = 1_765_000_000_000L
        )
        val existingMessage = MessageMetaEntity(
            smsId = 900L,
            threadId = 90L,
            address = "AD-HDFCBK",
            displayName = "HDFC Bank",
            body = "Important starred message",
            timestamp = 1_765_000_000_000L,
            isIncoming = true,
            isStarred = true
        )
        database.senderMetaDao().upsert(existingSender)
        database.messageMetaDao().upsert(existingMessage)
        prefsRepository.setThemePalette(ThemePalette.MATERIAL_YOU)

        val invalidInputs = listOf(
            "" to "empty",
            "not json at all" to "Invalid file format",
            """{"formatMagic":"${BackupRestoreManager.FORMAT_MAGIC}","schemaVersion":2,"exportedAt":""" to "not a valid Sms Manager backup",
            // Unrelated JSON omitting formatMagic/schemaVersion MUST NOT pass via defaults!
            """{"exportedAt":1765000000000,"unrelated":"value"}""" to "Unrecognized backup signature",
            """{"formatMagic":"OTHER_APP_BACKUP","schemaVersion":1,"exportedAt":1765000000000}""" to "Unrecognized backup signature",
            """{"formatMagic":"${BackupRestoreManager.FORMAT_MAGIC}","schemaVersion":99,"exportedAt":1765000000000}""" to "not supported",
            """{"formatMagic":"${BackupRestoreManager.FORMAT_MAGIC}","schemaVersion":2,"exportedAt":0}""" to "export timestamp"
        )

        for ((corruptPayload, expectedMessageSnippet) in invalidInputs) {
            val result = manager.restoreFromJson(corruptPayload, restoreSmsMessages = false)
            assertTrue("Expected failure for input: $corruptPayload", result.isFailure)
            val errMsg = result.exceptionOrNull()?.message.orEmpty()
            assertTrue(
                "Expected error containing '$expectedMessageSnippet' but got '$errMsg'",
                errMsg.contains(expectedMessageSnippet, ignoreCase = true)
            )
        }

        // Verify existing DB tables and preferences were NEVER modified
        assertEquals(listOf(existingSender), database.senderMetaDao().getAllSync())
        assertEquals(listOf(existingMessage), database.messageMetaDao().getAllSync())
        assertEquals(ThemePalette.MATERIAL_YOU, prefsRepository.getCurrentPreferences().themePalette)
    }
}
