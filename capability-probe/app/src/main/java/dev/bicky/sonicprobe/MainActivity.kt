package dev.bicky.sonicprobe

import android.app.Activity
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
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

    private lateinit var repository: AudioCapabilityRepository
    private lateinit var audioManager: AudioManager
    private lateinit var refreshButton: Button
    private lateinit var shareButton: Button
    private lateinit var statusText: TextView
    private lateinit var profileActions: LinearLayout
    private lateinit var reportText: TextView

    private var operationInProgress = false
    private var refreshPending = false
    private var callbackRegistered = false
    private var latestSnapshot: CapabilitySnapshot? = null
    private var latestRequestResult: PreferenceProbeResult? = null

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
            text = "Refresh audio devices"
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
            text = "Waiting for first scan…"
            textSize = 14f
            setPadding(0, 12, 0, 12)
        }
        page.addView(statusText)

        profileActions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        page.addView(profileActions)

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
        worker.shutdownNow()
        super.onDestroy()
    }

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
                        shareButton.isEnabled = false
                        profileActions.removeAllViews()
                        statusText.text = "Audio capability scan failed."
                        reportText.text = buildString {
                            appendLine(error.javaClass.simpleName)
                            appendLine(error.message ?: "No additional error detail.")
                            appendLine()
                            appendLine("No capability conclusion was produced.")
                        }
                    }
                    runPendingRefresh()
                }
            }
        } catch (error: RuntimeException) {
            operationInProgress = false
            refreshButton.isEnabled = true
            statusText.text = "Unable to schedule the audio scan."
            reportText.text = error.message ?: error.javaClass.simpleName
        }
    }

    private fun renderSnapshot(snapshot: CapabilitySnapshot) {
        val usbCount = snapshot.outputs.count { isUsbAudioOutputType(it.type) }
        statusText.text = if (usbCount == 0) {
            "Scan complete: Android did not identify a USB audio output."
        } else {
            "Scan complete: Android identified $usbCount USB audio output(s)."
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
                    text = "Check profile ${profile.index + 1}: ${profile.sampleRate} Hz • " +
                        "${formatAudioEncoding(profile.encoding)} • ${mixerBehaviorLabel(profile.behavior)}"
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
                text = "Try manual clear for device ${result.deviceId}"
                setOnClickListener { runManualClear(result.deviceId) }
            })
        }

        reportText.text = formatCapabilityReport(snapshot, latestRequestResult)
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
                        message = "Request check failed before cleanup status could be established: ${error.message ?: error.javaClass.simpleName}"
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
                        statusText.text = "Request check finished: ${requestResult.message}"
                    } else {
                        statusText.text = "Request check finished, but a fresh device scan failed."
                    }
                    runPendingRefresh()
                }
            }
        } catch (error: RuntimeException) {
            operationInProgress = false
            refreshButton.isEnabled = true
            statusText.text = "Unable to schedule the preference check."
        }
    }

    private fun runPendingRefresh() {
        if (refreshPending && !operationInProgress && !isFinishing && !isDestroyed) {
            refreshPending = false
            refresh()
        }
    }

    private fun shareReport() {
        val snapshot = latestSnapshot ?: return
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Sonic Probe audio capability report")
            putExtra(Intent.EXTRA_TEXT, formatCapabilityReport(snapshot, latestRequestResult))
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
                    runPendingRefresh()
                }
            }
        } catch (error: RuntimeException) {
            operationInProgress = false
            refreshButton.isEnabled = true
            statusText.text = "Unable to schedule manual clear."
        }
    }
}
