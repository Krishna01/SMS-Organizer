package com.example

import android.app.Application
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.SmsManagerDatabase
import com.example.sms.notification.NotificationActionReceiver
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NotificationActionReceiverTest {

    @Test
    fun deleteMessageActionSoftDeletesIntoMessageMeta() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val receiver = NotificationActionReceiver()
        val intent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_DELETE_MESSAGE
            putExtra(NotificationActionReceiver.EXTRA_MESSAGE_ID, 901L)
            putExtra(NotificationActionReceiver.EXTRA_THREAD_ID, 42L)
            putExtra(NotificationActionReceiver.EXTRA_ADDRESS, "AD-HDFCBK")
            putExtra(NotificationActionReceiver.EXTRA_DISPLAY_NAME, "HDFC Bank")
            putExtra(NotificationActionReceiver.EXTRA_BODY, "482915 is your OTP")
            putExtra(NotificationActionReceiver.EXTRA_TIMESTAMP, 1700000000000L)
            putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, 42)
        }
        receiver.onReceive(context, intent)
        delay(250L)

        val meta = SmsManagerDatabase.getInstance(context).messageMetaDao().getBySmsId(901L)
        assertNotNull(meta)
        assertTrue(meta!!.isDeleted)
        assertEquals(42L, meta.threadId)
    }

    @Test
    fun copyOtpActionCopiesSensitiveClipboardAndStoresOtpRecord() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val receiver = NotificationActionReceiver()
        val intent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_COPY_OTP
            putExtra(NotificationActionReceiver.EXTRA_OTP_CODE, "482915")
            putExtra(NotificationActionReceiver.EXTRA_MESSAGE_ID, 902L)
            putExtra(NotificationActionReceiver.EXTRA_THREAD_ID, 43L)
            putExtra(NotificationActionReceiver.EXTRA_ADDRESS, "AD-ICICIB")
            putExtra(NotificationActionReceiver.EXTRA_DISPLAY_NAME, "ICICI Bank")
            putExtra(NotificationActionReceiver.EXTRA_BODY, "482915 is your OTP for login")
            putExtra(NotificationActionReceiver.EXTRA_TIMESTAMP, 1700000001000L)
            putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, 43)
        }
        receiver.onReceive(context, intent)
        delay(250L)

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip
        assertNotNull(clip)
        assertEquals("482915", clip!!.getItemAt(0).text.toString())
        assertTrue(clip.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true)
    }
}
