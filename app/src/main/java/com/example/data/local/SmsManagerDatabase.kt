package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        OtpRecordEntity::class,
        SenderMetaEntity::class,
        MessageMetaEntity::class,
        ReminderEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class SmsManagerDatabase : RoomDatabase() {

    abstract fun otpRecordDao(): OtpRecordDao
    abstract fun senderMetaDao(): SenderMetaDao
    abstract fun messageMetaDao(): MessageMetaDao
    abstract fun reminderDao(): ReminderDao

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

        @Volatile
        private var instance: SmsManagerDatabase? = null

        fun getInstance(context: Context): SmsManagerDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SmsManagerDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
