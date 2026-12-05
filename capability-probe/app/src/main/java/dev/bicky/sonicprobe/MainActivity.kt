package dev.bicky.sonicprobe

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val usbPermissionAction by lazy { packageName + ".USB_PERMISSION" }

    private lateinit var repository: AudioCapabilityRepository
    private lateinit var usbRepository: UsbDescriptorRepository
    private lateinit var audioManager: AudioManager
    private lateinit var refreshButton: Button
    private lateinit var shareButton: Button
    private lateinit var statusText: TextView
    private lateinit var profileActions: LinearLayout
    private lateinit var usbStatusText: TextView
    private lateinit var usbActions: LinearLayout
    private lateinit var reportText: TextView

    private var operationInProgress = false
    private var refreshPending = false
    private var callbackRegistered = false
    private var usbPermissionReceiverRegistered = false
    private var pendingUsbDevice: UsbDevice? = null
    private var latestSnapshot: CapabilitySnapshot? = null
    private var latestRequestResult: PreferenceProbeResult? = null
    private var latestUsbInspection: UsbDeviceInspectionReport? = null

    private val usbPermissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != usbPermissionAction) return
            val grantedDevice = extractUsbDevice(intent)
            val expectedDevice = pendingUsbDevice
            if (expectedDevice == null || grantedDevice == null) return
            if (!sameUsbDevice(expectedDevice, grantedDevice)) return

            pendingUsbDevice = null
            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            if (granted) {
                runUsbInspection(grantedDevice)
            } else {
                renderUsbDevices()
                usbStatusText.text = "USB permission was denied. No descriptor access was attempted."
            }
        }
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            refresh()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            refresh()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        repository = AudioCapabilityRepository(this)
        usbRepository = UsbDescriptorRepository(this)
        audioManager = getSystemService(AudioManager::class.java)
            ?: throw IllegalStateException("Android AudioManager service is unavailable")

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }

        page.addView(TextView(this).apply {
            text = "Sonic Probe"
            textSize = 26f
        })
        page.addView(TextView(this).apply {
            text = "Android USB audio capability diagnostic"
            textSize = 14f
            setPadding(0, 4, 0, 16)
        })

        refreshButton = Button(this).apply {
            text = "Refresh devices"
            setOnClickListener { refresh() }
        }
        page.addView(refreshButton)

        shareButton = Button(this).apply {
            text = "Share diagnostic report"
            isEnabled = false
            setOnClickListener { shareReport() }
        }
        page.addView(shareButton)

        statusText = TextView(this).apply {
            text = "Waiting for first audio scan…"
            textSize = 14f
            setPadding(0, 12, 0, 8)
        }
        page.addView(statusText)

        profileActions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        page.addView(profileActions)

        page.addView(TextView(this).apply {
            text = "USB Host devices — read-only descriptor inspection"
            textSize = 18f
            setPadding(0, 20, 0, 4)
        })

        usbStatusText = TextView(this).apply {
            textSize = 13f
            setPadding(0, 4, 0, 8)
        }
        page.addView(usbStatusText)

        usbActions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        page.addView(usbActions)

        reportText = TextView(this).apply {
            textSize = 13f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextIsSelectable(true)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        page.addView(reportText)

        setContentView(ScrollView(this).apply {
            addView(page)
            isFillViewport = true
        })

        registerUsbPermissionReceiver()
        renderUsbDevices()
    }

    override fun onStart() {
        super.onStart()
        if (!callbackRegistered) {
            audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler)
            callbackRegistered = true
        }
        refresh()
    }

    override fun onStop() {
        if (callbackRegistered) {
            audioManager.unregisterAudioDeviceCallback(deviceCallback)
            callbackRegistered = false
        }
        super.onStop()
    }

    override fun onDestroy() {
        if (usbPermissionReceiverRegistered) {
            runCatching { unregisterReceiver(usbPermissionReceiver) }
            usbPermissionReceiverRegistered = false
        }
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun registerUsbPermissionReceiver() {
        val filter = IntentFilter(usbPermissionAction)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(usbPermissionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(usbPermissionReceiver, filter)
        }
        usbPermissionReceiverRegistered = true
    }

    private fun extractUsbDevice(intent: Intent): UsbDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE) as? UsbDevice
        }
    }

    private fun sameUsbDevice(first: UsbDevice, second: UsbDevice): Boolean =
        first.deviceId == second.deviceId &&
            first.vendorId == second.vendorId &&
            first.productId == second.productId

    private fun refresh() {
        if (operationInProgress) {
            refreshPending = true
            return
        }
        if (isFinishing || isDestroyed) return

        operationInProgress = true
        refreshButton.isEnabled = false
        statusText.text = "Scanning connected audio outputs…"

        try {
            worker.execute {
                val result = runCatching { repository.scan() }
                mainHandler.post {
                    operationInProgress = false
                    if (isFinishing || isDestroyed) return@post

                    refreshButton.isEnabled = true
                    result.onSuccess { snapshot ->
                        latestSnapshot = snapshot
                        latestRequestResult = null
                        shareButton.isEnabled = true
                        renderSnapshot(snapshot)
                    }.onFailure { error ->
                        latestSnapshot = null
                        shareButton.isEnabled = latestUsbInspection != null
                        profileActions.removeAllViews()
                        statusText.text = "Audio capability scan failed."
                        reportText.text = latestUsbInspection?.let(::formatUsbDeviceInspectionReport)
                            ?: buildString {
                                appendLine(error.javaClass.simpleName)
                                appendLine(error.message ?: "No additional error detail.")
                                appendLine()
                                appendLine("No audio capability conclusion was produced.")
                            }
                    }
                    renderUsbDevices()
                    runPendingRefresh()
                }
            }
        } catch (error: RuntimeException) {
            operationInProgress = false
            refreshButton.isEnabled = true
            statusText.text = "Unable to schedule the audio scan."
            reportText.text = error.message ?: error.javaClass.simpleName
            renderUsbDevices()
        }
    }

    private fun renderSnapshot(snapshot: CapabilitySnapshot) {
        val usbCount = snapshot.outputs.count { isUsbAudioOutputType(it.type) }
        statusText.text = if (usbCount == 0) {
            "Audio scan complete: Android did not identify a USB audio output."
        } else {
            "Audio scan complete: Android identified $usbCount USB audio output(s)."
        }

        profileActions.removeAllViews()
        val profiles = snapshot.outputs
            .filter { isUsbAudioOutputType(it.type) }
            .flatMap { output -> output.mixerProfiles.map { output to it } }

        if (profiles.isEmpty()) {
            profileActions.addView(TextView(this).apply {
                text = "No request-testable mixer profiles were returned for the connected USB outputs."
                textSize = 13f
                setPadding(0, 4, 0, 8)
            })
        } else {
            profileActions.addView(TextView(this).apply {
                text = "OPTIONAL REQUEST CHECK — temporarily requests this app's media mixer profile, reads it back, then attempts to clear it. It does not play audio."
                textSize = 14f
                setPadding(0, 8, 0, 4)
            })
            profiles.forEach { (output, profile) ->
                profileActions.addView(Button(this).apply {
                    text = "Check profile " + profile.index.plus(1) + ": " +
                        profile.sampleRate + " Hz • " + formatAudioEncoding(profile.encoding) +
                        " • " + mixerBehaviorLabel(profile.behavior)
                    setOnClickListener {
                        runProfileCheck(output.id, MixerProfileSignature.from(profile))
                    }
                })
            }
        }

        latestRequestResult?.takeIf { it.cleared == false }?.let { result ->
            profileActions.addView(TextView(this).apply {
                text = "WARNING: preference cleanup was not confirmed. Use manual clear."
                textSize = 14f
                setPadding(0, 8, 0, 4)
            })
            profileActions.addView(Button(this).apply {
                text = "Try manual clear for device " + result.deviceId
                setOnClickListener { runManualClear(result.deviceId) }
            })
        }

        reportText.text = formatCapabilityReport(snapshot, latestRequestResult, latestUsbInspection)
    }

    private fun renderUsbDevices() {
        usbActions.removeAllViews()

        if (!usbRepository.isUsbHostSupported) {
            usbStatusText.text = "This Android device does not report USB Host support."
            return
        }

        val devices = runCatching { usbRepository.connectedDevices() }.getOrElse { error ->
            usbStatusText.text = "USB device enumeration failed: " +
                (error.message ?: error.javaClass.simpleName)
            return
        }

        if (devices.isEmpty()) {
            usbStatusText.text = "No USB Host devices are currently attached. Connect a USB device, then tap Refresh devices."
            return
        }

        usbStatusText.text = "Found " + devices.size +
            " attached USB device(s). Permission is requested only when you tap Inspect."
        devices.forEach { device ->
            val displayName = listOfNotNull(
                device.manufacturerName?.takeIf { it.isNotBlank() },
                device.productName?.takeIf { it.isNotBlank() }
            ).joinToString(" ").ifBlank { "USB device" }

            usbActions.addView(TextView(this).apply {
                text = displayName + " — VID:PID %04X:%04X".format(device.vendorId, device.productId)
                textSize = 14f
                setPadding(0, 6, 0, 2)
            })
            usbActions.addView(Button(this).apply {
                text = "Inspect USB descriptors"
                isEnabled = !operationInProgress && pendingUsbDevice == null
                setOnClickListener { requestUsbInspection(device) }
            })
        }
    }

    private fun requestUsbInspection(device: UsbDevice) {
        if (operationInProgress || pendingUsbDevice != null || isFinishing || isDestroyed) return

        if (usbRepository.hasPermission(device)) {
            runUsbInspection(device)
            return
        }

        pendingUsbDevice = device
        renderUsbDevices()
        usbStatusText.text = "Waiting for Android's USB permission prompt…"

        try {
            val permissionIntent = Intent(usbPermissionAction).setPackage(packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val pendingIntent = PendingIntent.getBroadcast(this, device.deviceId, permissionIntent, flags)
            usbRepository.requestPermission(device, pendingIntent)
        } catch (error: RuntimeException) {
            pendingUsbDevice = null
            renderUsbDevices()
            usbStatusText.text = "Could not request USB permission: " +
                (error.message ?: error.javaClass.simpleName)
        }
    }

    private fun runUsbInspection(device: UsbDevice) {
        if (operationInProgress || isFinishing || isDestroyed) return
        operationInProgress = true
        latestUsbInspection = null
        refreshButton.isEnabled = false
        usbStatusText.text = "Reading USB descriptors; no interface will be claimed and no transfer will be sent."
        latestSnapshot?.let { reportText.text = formatCapabilityReport(it, latestRequestResult) }

        try {
            worker.execute {
                val result = runCatching { usbRepository.inspect(device) }
                mainHandler.post {
                    operationInProgress = false
                    if (isFinishing || isDestroyed) return@post
                    refreshButton.isEnabled = true

                    result.onSuccess { inspection ->
                        latestUsbInspection = inspection
                        shareButton.isEnabled = true
                        reportText.text = latestSnapshot?.let {
                            formatCapabilityReport(it, latestRequestResult, inspection)
                        } ?: formatUsbDeviceInspectionReport(inspection)
                        usbStatusText.text = "USB descriptor inspection finished. Review the report below."
                    }.onFailure { error ->
                        usbStatusText.text = "USB descriptor inspection failed: " +
                            (error.message ?: error.javaClass.simpleName)
                        if (latestSnapshot != null) {
                            reportText.text = formatCapabilityReport(latestSnapshot!!, latestRequestResult)
                        }
                    }
                    renderUsbDevices()
                    usbStatusText.text = if (result.isSuccess) {
                        "USB descriptor inspection finished. Review the report below."
                    } else {
                        "USB descriptor inspection failed: " +
                            (result.exceptionOrNull()?.message ?: result.exceptionOrNull()?.javaClass?.simpleName ?: "unknown error")
                    }
                    runPendingRefresh()
                }
            }
        } catch (error: RuntimeException) {
            operationInProgress = false
            refreshButton.isEnabled = true
            renderUsbDevices()
            usbStatusText.text = "Could not schedule USB inspection: " +
                (error.message ?: error.javaClass.simpleName)
        }
    }

    private fun runProfileCheck(deviceId: Int, expectedProfile: MixerProfileSignature) {
        if (operationInProgress || isFinishing || isDestroyed) return
        operationInProgress = true
        refreshButton.isEnabled = false
        statusText.text = "Checking the Android preference API; no audio will play…"

        try {
            worker.execute {
                val requestResult = runCatching {
                    repository.requestAndClearProfile(deviceId, expectedProfile)
                }.getOrElse { error ->
                    PreferenceProbeResult(
                        deviceId = deviceId,
                        profileIndex = -1,
                        requestAccepted = null,
                        readBackMatched = null,
                        cleared = null,
                        message = "Request check failed before cleanup status could be established: " +
                            (error.message ?: error.javaClass.simpleName)
                    )
                }
                val refreshed = runCatching { repository.scan() }

                mainHandler.post {
                    operationInProgress = false
                    if (isFinishing || isDestroyed) return@post
                    refreshButton.isEnabled = true
                    latestRequestResult = requestResult
                    refreshed.onSuccess { latestSnapshot = it }
                    val snapshot = latestSnapshot
                    if (snapshot != null) {
                        shareButton.isEnabled = true
                        renderSnapshot(snapshot)
                        statusText.text = "Request check finished: " + requestResult.message
                    } else {
                        statusText.text = "Request check finished, but a fresh device scan failed."
                    }
                    renderUsbDevices()
                    runPendingRefresh()
                }
            }
        } catch (error: RuntimeException) {
            operationInProgress = false
            refreshButton.isEnabled = true
            statusText.text = "Unable to schedule the preference check."
            renderUsbDevices()
        }
    }

    private fun runPendingRefresh() {
        if (refreshPending && !operationInProgress && !isFinishing && !isDestroyed) {
            refreshPending = false
            refresh()
        }
    }

    private fun shareReport() {
        val report = latestSnapshot?.let {
            formatCapabilityReport(it, latestRequestResult, latestUsbInspection)
        } ?: latestUsbInspection?.let(::formatUsbDeviceInspectionReport) ?: return

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Sonic Probe audio and USB descriptor report")
            putExtra(Intent.EXTRA_TEXT, report)
        }
        startActivity(Intent.createChooser(shareIntent, "Share Sonic Probe report"))
    }

    private fun runManualClear(deviceId: Int) {
        if (operationInProgress || isFinishing || isDestroyed) return
        operationInProgress = true
        refreshButton.isEnabled = false
        statusText.text = "Attempting to clear the app's preferred mixer setting…"

        try {
            worker.execute {
                val cleared = runCatching {
                    repository.clearPreferredMixerPreference(deviceId)
                }.getOrDefault(false)
                val refreshed = runCatching { repository.scan() }

                mainHandler.post {
                    operationInProgress = false
                    if (isFinishing || isDestroyed) return@post
                    refreshButton.isEnabled = true
                    latestRequestResult = latestRequestResult?.let { previous ->
                        previous.copy(
                            cleared = cleared,
                            message = previous.message + if (cleared) {
                                " Manual clear succeeded and read-back is empty."
                            } else {
                                " Manual clear was not confirmed."
                            }
                        )
                    }
                    refreshed.onSuccess {
                        latestSnapshot = it
                        shareButton.isEnabled = true
                    }
                    latestSnapshot?.let { renderSnapshot(it) }
                    statusText.text = if (cleared) {
                        "Manual clear succeeded and no preferred mixer setting remains."
                    } else {
                        "Manual clear was not confirmed. Reconnect the device and inspect the report."
                    }
                    renderUsbDevices()
                    runPendingRefresh()
                }
            }
        } catch (error: RuntimeException) {
            operationInProgress = false
            refreshButton.isEnabled = true
            statusText.text = "Unable to schedule manual clear."
            renderUsbDevices()
        }
    }

}
