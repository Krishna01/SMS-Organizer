package com.example.sms.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.DefaultSmsRoleHelper
import com.example.data.SmsRepository
import com.example.data.UserPreferencesRepository
import java.util.concurrent.TimeUnit

class OtpCleanupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefsRepo = UserPreferencesRepository(applicationContext)
        val prefs = prefsRepo.getCurrentPreferences()
        if (!prefs.autoDeleteOtpsEnabled) return Result.success()
        if (!DefaultSmsRoleHelper.isDefaultSmsApp(applicationContext)) return Result.success()

        val smsRepo = SmsRepository(applicationContext)
        val deleted = smsRepo.deleteExpiredOtps(
            manualOverrides = prefs.senderCategoryOverrides,
            olderThanHours = 24L
        )
        prefsRepo.recordOtpSweep(deletedCount = deleted)
        return Result.success()
    }
}

object OtpCleanupScheduler {
    private const val UNIQUE_WORK_NAME = "sms_manager_otp_24h_cleanup"

    fun syncSchedule(context: Context, enabled: Boolean) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        if (enabled) {
            val request = PeriodicWorkRequestBuilder<OtpCleanupWorker>(
                repeatInterval = 6L,
                repeatIntervalTimeUnit = TimeUnit.HOURS
            ).build()
            workManager.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        } else {
            workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
