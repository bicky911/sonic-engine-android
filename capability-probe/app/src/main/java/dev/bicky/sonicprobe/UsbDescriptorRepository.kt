package dev.bicky.sonicprobe

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager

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
