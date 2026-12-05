package dev.bicky.sonicprobe

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.app.PendingIntent
import android.os.Build

/**
 * Creates a USB permission result PendingIntent. Android's USB service must fill in the
 * permission result extras when it sends the PendingIntent, so Android 12+ requires MUTABLE.
 * The caller still scopes the action to its own package and uses a non-exported receiver.
 */
fun usbPermissionPendingIntentFlags(sdkInt: Int): Int {
    var flags = PendingIntent.FLAG_UPDATE_CURRENT
    if (sdkInt >= Build.VERSION_CODES.S) {
        flags = flags or PendingIntent.FLAG_MUTABLE
    }
    return flags
}

/**
 * Read-only USB descriptor access.
 *
 * This class never claims an interface, changes a configuration/alternate setting, or submits
 * endpoint/control transfers. Call [inspect] off the main thread.
 */
class UsbDescriptorRepository(context: Context) {
    private val appContext = context.applicationContext
    private val usbManager = appContext.getSystemService(UsbManager::class.java)
        ?: throw IllegalStateException("Android UsbManager service is unavailable")

    val isUsbHostSupported: Boolean
        get() = appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)

    fun connectedDevices(): List<UsbDevice> {
        if (!isUsbHostSupported) return emptyList()
        return usbManager.deviceList.values.sortedWith(
            compareBy<UsbDevice>({ it.vendorId }, { it.productId }, { it.deviceId })
        )
    }

    fun hasPermission(device: UsbDevice): Boolean = usbManager.hasPermission(device)

    fun requestPermission(device: UsbDevice, pendingIntent: android.app.PendingIntent) {
        usbManager.requestPermission(device, pendingIntent)
    }

    fun inspect(device: UsbDevice): UsbDeviceInspectionReport {
        if (!usbManager.hasPermission(device)) {
            throw SecurityException("USB permission has not been granted for this device.")
        }

        val connection: UsbDeviceConnection = usbManager.openDevice(device)
            ?: throw IllegalStateException("Android could not open the USB device. It may have disconnected or be in use.")

        val rawDescriptors = try {
            connection.getRawDescriptors().clone()
        } finally {
            connection.close()
        }

        return UsbDeviceInspectionReport(
            identity = UsbDeviceIdentityReport(
                vendorId = device.vendorId,
                productId = device.productId,
                manufacturerName = device.manufacturerName,
                productName = device.productName,
                deviceClass = device.deviceClass,
                deviceSubclass = device.deviceSubclass,
                deviceProtocol = device.deviceProtocol
            ),
            descriptors = parseUsbDescriptors(rawDescriptors)
        )
    }
}
