package com.example

import android.app.Application
import com.example.data.UserPreferencesRepository
import com.example.sms.notification.SmsNotificationHelper
import com.example.sms.worker.OtpCleanupScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SmsManagerApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        SmsNotificationHelper.createNotificationChannels(this)
        com.example.sms.worker.ReminderNotificationScheduler.ensurePeriodicSchedule(this)
        appScope.launch {
            val prefs = UserPreferencesRepository(this@SmsManagerApplication).getCurrentPreferences()
            OtpCleanupScheduler.syncSchedule(this@SmsManagerApplication, prefs.autoDeleteOtpsEnabled)
        }
    }
}
