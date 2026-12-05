package dev.bicky.sonicprobe

import android.app.PendingIntent
import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbPermissionIntentTest {
    @Test
    fun android12AndLaterUseMutablePendingIntentForUsbSystemFillInExtras() {
        val flags = usbPermissionPendingIntentFlags(Build.VERSION_CODES.S)

        assertTrue(flags and PendingIntent.FLAG_UPDATE_CURRENT != 0)
        assertTrue(flags and PendingIntent.FLAG_MUTABLE != 0)
        assertFalse(flags and PendingIntent.FLAG_IMMUTABLE != 0)
    }

    @Test
    fun preAndroid12UsesDefaultMutablePendingIntentBehavior() {
        val flags = usbPermissionPendingIntentFlags(Build.VERSION_CODES.R)

        assertTrue(flags and PendingIntent.FLAG_UPDATE_CURRENT != 0)
        assertFalse(flags and PendingIntent.FLAG_MUTABLE != 0)
        assertFalse(flags and PendingIntent.FLAG_IMMUTABLE != 0)
    }
}
