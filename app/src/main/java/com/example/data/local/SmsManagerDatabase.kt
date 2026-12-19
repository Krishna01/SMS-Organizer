package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.domain.ReminderParser

@Database(
    entities = [
        OtpRecordEntity::class,
        SenderMetaEntity::class,
        MessageMetaEntity::class,
        ReminderEntity::class,
        ConversationCacheEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class SmsManagerDatabase : RoomDatabase() {

    abstract fun otpRecordDao(): OtpRecordDao
    abstract fun senderMetaDao(): SenderMetaDao
    abstract fun messageMetaDao(): MessageMetaDao
    abstract fun reminderDao(): ReminderDao
    abstract fun conversationCacheDao(): ConversationCacheDao

    companion object {
        private const val DB_NAME = "sms_manager_local.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sender_meta` (
                        `normalizedAddress` TEXT NOT NULL,
                        `address` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `isPinned` INTEGER NOT NULL,
                        `pinnedAt` INTEGER NOT NULL,
                        `isArchived` INTEGER NOT NULL,
                        `isMuted` INTEGER NOT NULL,
                        `isBlocked` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`normalizedAddress`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `message_meta` (
                        `smsId` INTEGER NOT NULL,
                        `threadId` INTEGER NOT NULL,
                        `address` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `body` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `isIncoming` INTEGER NOT NULL,
                        `isStarred` INTEGER NOT NULL,
                        `isArchived` INTEGER NOT NULL,
                        `isDeleted` INTEGER NOT NULL,
                        `hasReminder` INTEGER NOT NULL,
                        `deletedAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`smsId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reminders` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `smsId` INTEGER NOT NULL,
                        `threadId` INTEGER NOT NULL,
                        `address` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `subtitle` TEXT NOT NULL,
                        `amountDisplay` TEXT,
                        `minDueDisplay` TEXT,
                        `pnr` TEXT,
                        `dueTimestamp` INTEGER NOT NULL,
                        `isCompleted` INTEGER NOT NULL,
                        `snoozedUntil` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `reminders` ADD COLUMN `fromLocation` TEXT")
                db.execSQL("ALTER TABLE `reminders` ADD COLUMN `toLocation` TEXT")
                db.execSQL("ALTER TABLE `reminders` ADD COLUMN `journeyTimeDisplay` TEXT")
                db.execSQL("ALTER TABLE `reminders` ADD COLUMN `lastNotifiedAt` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `reminders` ADD COLUMN `dedupeKey` TEXT NOT NULL DEFAULT ''")

                // Deduplicate existing rows before creating the unique index,
                // prioritizing completed rows and then newest entries.
                val seenKeys = HashSet<String>()
                val duplicateIds = mutableListOf<Long>()
                val survivingKeys = mutableListOf<Pair<Long, String>>()

                db.query(
                    """
                    SELECT `id`, `type`, `address`, `dueTimestamp`, `pnr`, `amountDisplay`
                    FROM `reminders`
                    ORDER BY `isCompleted` DESC, `createdAt` DESC, `id` DESC
                    """.trimIndent()
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(0)
                        val type = cursor.getString(1).orEmpty()
                        val address = cursor.getString(2).orEmpty()
                        val dueTimestamp = cursor.getLong(3)
                        val pnr = if (cursor.isNull(4)) null else cursor.getString(4)
                        val amountDisplay = if (cursor.isNull(5)) null else cursor.getString(5)

                        val key = ReminderParser.computeDedupeKey(
                            type = type,
                            address = address,
                            dueTimestamp = dueTimestamp,
                            pnr = pnr,
                            amountDisplay = amountDisplay
                        )
                        if (seenKeys.add(key)) {
                            survivingKeys += id to key
                        } else {
                            duplicateIds += id
                        }
                    }
                }

                duplicateIds.forEach { dupId ->
                    db.execSQL("DELETE FROM `reminders` WHERE `id` = ?", arrayOf<Any>(dupId))
                }
                survivingKeys.forEach { (id, key) ->
                    db.execSQL(
                        "UPDATE `reminders` SET `dedupeKey` = ? WHERE `id` = ?",
                        arrayOf<Any>(key, id)
                    )
                }

                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_reminders_dedupeKey` ON `reminders` (`dedupeKey`)"
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `reminders` ADD COLUMN `isIgnored` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `conversation_cache` (
                        `threadId` INTEGER NOT NULL,
                        `address` TEXT NOT NULL,
                        `normalizedAddress` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `isSavedContact` INTEGER NOT NULL,
                        `latestSnippet` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `unreadCount` INTEGER NOT NULL,
                        `messageCount` INTEGER NOT NULL,
                        `category` TEXT NOT NULL,
                        `isManualOverride` INTEGER NOT NULL,
                        `latestOtp` TEXT,
                        `txBankName` TEXT,
                        `txAmountDisplay` TEXT,
                        `txDirection` TEXT,
                        `txAccountHint` TEXT,
                        `isPinned` INTEGER NOT NULL,
                        `pinnedAt` INTEGER NOT NULL,
                        `isMuted` INTEGER NOT NULL,
                        `isBlocked` INTEGER NOT NULL,
                        `isArchived` INTEGER NOT NULL,
                        `hasOtp` INTEGER NOT NULL,
                        `hasStarred` INTEGER NOT NULL,
                        `hasReminder` INTEGER NOT NULL,
                        `latestSmsId` INTEGER NOT NULL,
                        `latestBody` TEXT NOT NULL,
                        PRIMARY KEY(`threadId`)
                    )
                    """.trimIndent()
                )
            }
        }

        @Volatile
        private var instance: SmsManagerDatabase? = null

        fun getInstance(context: Context): SmsManagerDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SmsManagerDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6
                    )
                    .build()
                    .also { instance = it }
            }
        }
    }
}
