package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ReminderEntity
import com.example.data.local.SmsManagerDatabase
import com.example.domain.ReminderType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ReminderDeduplicationTest {

    private lateinit var context: Context
    private lateinit var db: SmsManagerDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SmsManagerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun dateMillis(year: Int, monthOneBased: Int, day: Int, hour: Int = 9, minute: Int = 0): Long {
        return Calendar.getInstance().apply {
            clear()
            set(year, monthOneBased - 1, day, hour, minute, 0)
        }.timeInMillis
    }

    @Test
    fun pnrDuplicateUpdatesExistingAndPreservesCompleted() = runTest {
        val dao = db.reminderDao()
        val initialDue = dateMillis(2026, 12, 20, 8, 0)
        val updatedDue = dateMillis(2026, 12, 20, 18, 45)

        val (firstId, firstNew) = dao.upsertDeduplicated(
            ReminderEntity(
                smsId = 101L,
                threadId = 1L,
                address = "VK-IRCTCi",
                displayName = "IRCTC",
                type = ReminderType.TRAVEL_TRAIN.code,
                title = "Train #12951 Ticket",
                subtitle = "PNR: 2345678901",
                pnr = "2345678901",
                dueTimestamp = initialDue,
                isCompleted = false
            )
        )
        assertTrue(firstNew)
        dao.setCompleted(firstId, true)

        val (secondId, secondNew) = dao.upsertDeduplicated(
            ReminderEntity(
                smsId = 102L,
                threadId = 1L,
                address = "AD-IRCTCi",
                displayName = "IRCTC",
                type = ReminderType.TRAVEL_TRAIN.code,
                title = "Train #12951 · MMCT → NDLS",
                subtitle = "PNR: 2345678901 · Dep 18:45",
                pnr = "2345678901",
                fromLocation = "MMCT",
                toLocation = "NDLS",
                journeyTimeDisplay = "18:45",
                dueTimestamp = updatedDue,
                isCompleted = false
            )
        )
        assertFalse(secondNew)
        assertEquals(firstId, secondId)

        val all = dao.getAllSync()
        assertEquals(1, all.size)
        val saved = all.first()
        assertEquals("MMCT", saved.fromLocation)
        assertEquals("NDLS", saved.toLocation)
        assertEquals("18:45", saved.journeyTimeDisplay)
        assertEquals(updatedDue, saved.dueTimestamp)
        assertTrue("isCompleted must remain true on duplicate update", saved.isCompleted)
    }

    @Test
    fun billDuplicateByTypeSenderDayAndAmountMergesAndPreservesCompleted() = runTest {
        val dao = db.reminderDao()
        val morningDue = dateMillis(2026, 12, 25, 9, 0)
        val eveningSameDay = dateMillis(2026, 12, 25, 21, 30)

        val (id1, isNew1) = dao.upsertDeduplicated(
            ReminderEntity(
                smsId = 201L,
                threadId = 2L,
                address = "VM-BESCOM",
                displayName = "BESCOM",
                type = ReminderType.BILL_ELECTRICITY.code,
                title = "BESCOM Electricity Bill",
                amountDisplay = "₹1,450.00",
                dueTimestamp = morningDue
            )
        )
        assertTrue(isNew1)
        dao.setCompleted(id1, true)

        // Second SMS from different sender prefix for the same bill (same normalized sender, day, amount)
        val (id2, isNew2) = dao.upsertDeduplicated(
            ReminderEntity(
                smsId = 202L,
                threadId = 2L,
                address = "AD-BESCOM",
                displayName = "BESCOM",
                type = ReminderType.BILL_ELECTRICITY.code,
                title = "BESCOM Electricity Bill",
                subtitle = "Final reminder",
                amountDisplay = "₹1450",
                dueTimestamp = eveningSameDay
            )
        )
        assertFalse(isNew2)
        assertEquals(id1, id2)

        // Third follow-up SMS with no amount on the same day should also merge
        val (id3, isNew3) = dao.upsertDeduplicated(
            ReminderEntity(
                smsId = 203L,
                threadId = 2L,
                address = "VK-BESCOM",
                displayName = "BESCOM",
                type = ReminderType.BILL_ELECTRICITY.code,
                title = "BESCOM Electricity Bill",
                amountDisplay = null,
                dueTimestamp = morningDue
            )
        )
        assertFalse(isNew3)
        assertEquals(id1, id3)

        val all = dao.getAllSync()
        assertEquals(1, all.size)
        assertTrue(all.first().isCompleted)
        assertEquals("₹1450", all.first().amountDisplay)
    }

    @Test
    fun distinctAmountsSameDayRemainSeparateBills() = runTest {
        val dao = db.reminderDao()
        val due = dateMillis(2026, 12, 28, 9, 0)

        dao.upsertDeduplicated(
            ReminderEntity(
                smsId = 301L,
                address = "VM-BESCOM",
                displayName = "BESCOM",
                type = ReminderType.BILL_ELECTRICITY.code,
                title = "BESCOM Electricity Bill",
                amountDisplay = "₹850",
                dueTimestamp = due
            )
        )
        dao.upsertDeduplicated(
            ReminderEntity(
                smsId = 302L,
                address = "VM-BESCOM",
                displayName = "BESCOM",
                type = ReminderType.BILL_ELECTRICITY.code,
                title = "BESCOM Electricity Bill",
                amountDisplay = "₹2,400",
                dueTimestamp = due
            )
        )

        assertEquals(2, dao.getAllSync().size)
    }

    @Test
    fun ignoredReminder_preservesIgnoredOnDuplicate_andUnignoresOnScanWithoutDuplicates() = runTest {
        val dao = db.reminderDao()
        val due = dateMillis(2026, 12, 26, 9, 0)

        val (id1, inserted1) = dao.upsertDeduplicated(
            ReminderEntity(
                smsId = 401L,
                threadId = 4L,
                address = "VM-HDFCBK",
                displayName = "HDFC Bank",
                type = ReminderType.BILL_CREDIT_CARD.code,
                title = "HDFC Credit Card Bill",
                amountDisplay = "₹14,200",
                dueTimestamp = due
            )
        )
        assertTrue(inserted1)
        dao.setIgnored(id1, true)
        assertTrue(dao.getById(id1)!!.isIgnored)

        // Incoming duplicate SMS while ignored must NOT create duplicate and must keep isIgnored = true
        val (id2, inserted2) = dao.upsertDeduplicated(
            ReminderEntity(
                smsId = 402L,
                threadId = 4L,
                address = "AD-HDFCBK",
                displayName = "HDFC Bank",
                type = ReminderType.BILL_CREDIT_CARD.code,
                title = "HDFC Credit Card Bill",
                amountDisplay = "₹14,200",
                dueTimestamp = due
            )
        )
        assertFalse(inserted2)
        assertEquals(id1, id2)
        assertTrue(dao.getById(id1)!!.isIgnored)
        assertEquals(1, dao.getAllSync().size)

        // Tapping "Scan SMS" clears isIgnored and then re-scans SMS using the same dedupeKey
        val unignoredCount = dao.clearAllIgnored()
        assertEquals(1, unignoredCount)
        assertFalse(dao.getById(id1)!!.isIgnored)

        val (id3, inserted3) = dao.upsertDeduplicated(
            ReminderEntity(
                smsId = 401L,
                threadId = 4L,
                address = "VM-HDFCBK",
                displayName = "HDFC Bank",
                type = ReminderType.BILL_CREDIT_CARD.code,
                title = "HDFC Credit Card Bill",
                amountDisplay = "₹14,200",
                dueTimestamp = due
            )
        )
        assertFalse(inserted3)
        assertEquals(id1, id3)
        assertEquals(1, dao.getAllSync().size)
        assertFalse(dao.getById(id1)!!.isIgnored)
    }

    @Test
    fun migration3To4RemovesExistingDuplicatesAndCreatesUniqueIndex() = runTest {
        val dbName = "migration_3_4_test.db"
        context.deleteDatabase(dbName)

        // 1. Seed a real version-3 SQLite database with duplicate reminders (one marked completed)
        val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    SmsManagerDatabase.MIGRATION_1_2.migrate(db)
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `otp_records` (
                            `smsId` INTEGER NOT NULL,
                            `threadId` INTEGER NOT NULL,
                            `address` TEXT NOT NULL,
                            `displayName` TEXT NOT NULL,
                            `body` TEXT NOT NULL,
                            `otpCode` TEXT NOT NULL,
                            `timestamp` INTEGER NOT NULL,
                            `copiedAt` INTEGER NOT NULL,
                            PRIMARY KEY(`smsId`)
                        )
                        """.trimIndent()
                    )
                    SmsManagerDatabase.MIGRATION_2_3.migrate(db)

                    val due = dateMillis(2026, 12, 22, 9, 0)
                    // Duplicate PNR rows: first is completed, second is newer and incomplete
                    db.execSQL(
                        """
                        INSERT INTO `reminders`
                        (`smsId`,`threadId`,`address`,`displayName`,`type`,`title`,`subtitle`,`amountDisplay`,`minDueDisplay`,`pnr`,`fromLocation`,`toLocation`,`journeyTimeDisplay`,`dueTimestamp`,`isCompleted`,`snoozedUntil`,`lastNotifiedAt`,`createdAt`)
                        VALUES
                        (10,1,'VK-IRCTCi','IRCTC','TRAVEL_TRAIN','Train 1','PNR 9876543210',NULL,NULL,'9876543210',NULL,NULL,NULL,$due,1,0,0,1000),
                        (11,1,'AD-IRCTCi','IRCTC','TRAVEL_TRAIN','Train 1','PNR 9876543210',NULL,NULL,'9876543210',NULL,NULL,NULL,$due,0,0,0,2000),
                        (20,2,'VM-BESCOM','BESCOM','BILL_ELECTRICITY','BESCOM Bill','','₹1,200',NULL,NULL,NULL,NULL,NULL,$due,0,0,0,1000),
                        (21,2,'AD-BESCOM','BESCOM','BILL_ELECTRICITY','BESCOM Bill','','₹1200.00',NULL,NULL,NULL,NULL,NULL,$due,0,0,0,2000)
                        """.trimIndent()
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val openHelper = FrameworkSQLiteOpenHelperFactory().create(helperConfig)
        openHelper.writableDatabase.close()
        openHelper.close()

        // 2. Open with Room at version 5 using MIGRATION_3_4 and MIGRATION_4_5
        val migratedDb = Room.databaseBuilder(context, SmsManagerDatabase::class.java, dbName)
            .addMigrations(
                SmsManagerDatabase.MIGRATION_1_2,
                SmsManagerDatabase.MIGRATION_2_3,
                SmsManagerDatabase.MIGRATION_3_4,
                SmsManagerDatabase.MIGRATION_4_5,
                SmsManagerDatabase.MIGRATION_5_6
            )
            .allowMainThreadQueries()
            .build()

        try {
            val rows = migratedDb.reminderDao().getAllSync()
            assertEquals("Expected 2 deduplicated reminders after MIGRATION_3_4 + MIGRATION_4_5", 2, rows.size)

            val trainRow = rows.first { it.pnr == "9876543210" }
            assertTrue("Completed duplicate must survive migration", trainRow.isCompleted)
            assertFalse("isIgnored must default to false on MIGRATION_4_5", trainRow.isIgnored)
            assertEquals("PNR:9876543210", trainRow.dedupeKey)

            val billRow = rows.first { it.type == ReminderType.BILL_ELECTRICITY.code }
            assertEquals(21L, billRow.smsId)
            assertFalse("isIgnored must default to false on MIGRATION_4_5", billRow.isIgnored)
            assertTrue(billRow.dedupeKey.startsWith("BILL_ELECTRICITY|bescom|2026-12-22|1200"))
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun migration4To5PreservesExistingRemindersAndDefaultsIsIgnoredFalse() = runTest {
        val dbName = "migration_4_5_test.db"
        context.deleteDatabase(dbName)

        val due = dateMillis(2026, 12, 27, 9, 0)
        val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    SmsManagerDatabase.MIGRATION_1_2.migrate(db)
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `otp_records` (
                            `smsId` INTEGER NOT NULL,
                            `threadId` INTEGER NOT NULL,
                            `address` TEXT NOT NULL,
                            `displayName` TEXT NOT NULL,
                            `body` TEXT NOT NULL,
                            `otpCode` TEXT NOT NULL,
                            `timestamp` INTEGER NOT NULL,
                            `copiedAt` INTEGER NOT NULL,
                            PRIMARY KEY(`smsId`)
                        )
                        """.trimIndent()
                    )
                    SmsManagerDatabase.MIGRATION_2_3.migrate(db)
                    SmsManagerDatabase.MIGRATION_3_4.migrate(db)

                    db.execSQL(
                        """
                        INSERT INTO `reminders`
                        (`smsId`,`threadId`,`address`,`displayName`,`type`,`title`,`subtitle`,`amountDisplay`,`minDueDisplay`,`pnr`,`fromLocation`,`toLocation`,`journeyTimeDisplay`,`dueTimestamp`,`isCompleted`,`snoozedUntil`,`lastNotifiedAt`,`createdAt`,`dedupeKey`)
                        VALUES
                        (30,3,'AD-HDFCBK','HDFC Bank','BILL_CREDIT_CARD','HDFC Credit Card Bill','Total Due','₹12,000',NULL,NULL,NULL,NULL,NULL,$due,1,0,0,1000,'BILL_CREDIT_CARD|hdfcbk|2026-12-27|12000')
                        """.trimIndent()
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val openHelper = FrameworkSQLiteOpenHelperFactory().create(helperConfig)
        openHelper.writableDatabase.close()
        openHelper.close()

        val migratedDb = Room.databaseBuilder(context, SmsManagerDatabase::class.java, dbName)
            .addMigrations(
                SmsManagerDatabase.MIGRATION_1_2,
                SmsManagerDatabase.MIGRATION_2_3,
                SmsManagerDatabase.MIGRATION_3_4,
                SmsManagerDatabase.MIGRATION_4_5,
                SmsManagerDatabase.MIGRATION_5_6
            )
            .allowMainThreadQueries()
            .build()

        try {
            val rows = migratedDb.reminderDao().getAllSync()
            assertEquals(1, rows.size)
            val saved = rows.first()
            assertEquals(30L, saved.smsId)
            assertTrue("Completed state must survive 4->5 migration", saved.isCompleted)
            assertFalse("isIgnored must default to false after 4->5 migration", saved.isIgnored)
            assertEquals("BILL_CREDIT_CARD|hdfcbk|2026-12-27|12000", saved.dedupeKey)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun migration5To6CreatesConversationCacheTable() = runTest {
        val dbName = "migration_5_6_test.db"
        context.deleteDatabase(dbName)

        val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    SmsManagerDatabase.MIGRATION_1_2.migrate(db)
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `otp_records` (
                            `smsId` INTEGER NOT NULL,
                            `threadId` INTEGER NOT NULL,
                            `address` TEXT NOT NULL,
                            `displayName` TEXT NOT NULL,
                            `body` TEXT NOT NULL,
                            `otpCode` TEXT NOT NULL,
                            `timestamp` INTEGER NOT NULL,
                            `copiedAt` INTEGER NOT NULL,
                            PRIMARY KEY(`smsId`)
                        )
                        """.trimIndent()
                    )
                    SmsManagerDatabase.MIGRATION_2_3.migrate(db)
                    SmsManagerDatabase.MIGRATION_3_4.migrate(db)
                    SmsManagerDatabase.MIGRATION_4_5.migrate(db)
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val openHelper = FrameworkSQLiteOpenHelperFactory().create(helperConfig)
        openHelper.writableDatabase.close()
        openHelper.close()

        val migratedDb = Room.databaseBuilder(context, SmsManagerDatabase::class.java, dbName)
            .addMigrations(
                SmsManagerDatabase.MIGRATION_1_2,
                SmsManagerDatabase.MIGRATION_2_3,
                SmsManagerDatabase.MIGRATION_3_4,
                SmsManagerDatabase.MIGRATION_4_5,
                SmsManagerDatabase.MIGRATION_5_6
            )
            .allowMainThreadQueries()
            .build()

        try {
            assertTrue(migratedDb.conversationCacheDao().getAllSync().isEmpty())
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
