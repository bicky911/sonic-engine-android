package dev.bicky.sonicprobe

import android.app.Activity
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
    private lateinit var statusText: TextView
    private lateinit var reportText: TextView

    private var scanInProgress = false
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

        val heading = TextView(this).apply {
            text = "Sonic Probe"
            textSize = 26f
        }
        page.addView(heading)

        val description = TextView(this).apply {
            text = "Android USB audio capability diagnostic"
            textSize = 14f
            setPadding(0, 4, 0, 16)
        }
        page.addView(description)

        refreshButton = Button(this).apply {
            text = "Refresh audio devices"
            setOnClickListener { refresh() }
        }
        page.addView(refreshButton)

        statusText = TextView(this).apply {
            text = "Waiting for first scan…"
            textSize = 14f
            setPadding(0, 12, 0, 12)
        }
        page.addView(statusText)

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

        val scrollView = ScrollView(this).apply {
            addView(page)
            isFillViewport = true
        }
        setContentView(scrollView)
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
        if (scanInProgress || isFinishing || isDestroyed) return

        scanInProgress = true
        refreshButton.isEnabled = false
        statusText.text = "Scanning connected audio outputs…"

        try {
            worker.execute {
                val result = runCatching { repository.scan() }
                mainHandler.post {
                    scanInProgress = false
                    if (isFinishing || isDestroyed) return@post

                    refreshButton.isEnabled = true
                    result.onSuccess { snapshot ->
                        latestSnapshot = snapshot
                        latestRequestResult = null
                        val usbCount = snapshot.outputs.count { isUsbAudioOutputType(it.type) }
                        statusText.text = if (usbCount == 0) {
                            "Scan complete: Android did not identify a USB audio output."
                        } else {
                            "Scan complete: Android identified $usbCount USB audio output(s)."
                        }
                        reportText.text = formatCapabilityReport(snapshot)
                    }.onFailure { error ->
                        latestSnapshot = null
                        statusText.text = "Audio capability scan failed."
                        reportText.text = buildString {
                            appendLine(error.javaClass.simpleName)
                            appendLine(error.message ?: "No additional error detail.")
                            appendLine()
                            appendLine("No capability conclusion was produced.")
                        }
                    }
                }
            }
        } catch (error: RuntimeException) {
            scanInProgress = false
            refreshButton.isEnabled = true
            statusText.text = "Unable to schedule the audio scan."
            reportText.text = error.message ?: error.javaClass.simpleName
        }
    }
}
