package com.example

import com.example.model.UserPreferences
import com.example.sms.notification.NotificationActionReceiver
import com.example.sms.notification.buildOtpNotificationSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OtpNotificationTest {

    @Test
    fun lockScreenDefaultIsPrivateAndHidesOtpCode() {
        val prefs = UserPreferences()
        assertFalse(prefs.showOtpOnLockScreen)

        val spec = buildOtpNotificationSpec(
            otpCode = "482915",
            senderDisplayName = "HDFC Bank",
            body = "482915 is your OTP for login. Do not share.",
            showOtpOnLockScreen = prefs.showOtpOnLockScreen
        )
        assertEquals("OTP 482915", spec.title)
        assertEquals("HDFC Bank", spec.subText)
        assertTrue(spec.collapsedText.contains("HDFC Bank"))
        assertEquals("482915 is your OTP for login. Do not share.", spec.bigText)
        assertTrue(spec.isPrivateOnLockScreen)
        assertEquals("OTP received", spec.publicTitle)
        assertFalse("Public lock-screen title must not leak OTP code", spec.publicTitle.contains("482915"))
        assertFalse("Public lock-screen text must not leak OTP code", spec.publicText.contains("482915"))
        assertEquals(
            listOf(
                NotificationActionReceiver.ACTION_COPY_OTP,
                NotificationActionReceiver.ACTION_DELETE_MESSAGE,
                NotificationActionReceiver.ACTION_MARK_READ
            ),
            spec.actions
        )
    }

    @Test
    fun lockScreenVisibilityBecomesPublicWhenUserEnablesToggle() {
        val spec = buildOtpNotificationSpec(
            otpCode = "739204",
            senderDisplayName = "SBI",
            body = "Your SBI OTP is 739204.",
            showOtpOnLockScreen = true
        )
        assertFalse(spec.isPrivateOnLockScreen)
        assertEquals("OTP 739204", spec.title)
    }
}
