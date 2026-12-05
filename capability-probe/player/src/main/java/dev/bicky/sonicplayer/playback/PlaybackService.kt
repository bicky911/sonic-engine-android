package dev.bicky.sonicplayer.playback

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import dev.bicky.sonicplayer.audio.output.AndroidPreferredMixerMedia3OutputProvider
import dev.bicky.sonicplayer.audio.output.AudioDiagnosticsStore

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    companion object {
        // Conservative app-level starting gain while USB output behavior is being validated.
        const val INITIAL_TEST_VOLUME = 0.08f
    }

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var preferredUsbDeviceId: Int? = null
    private var audioManager: AudioManager? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null

    private val audioDeviceCallbackHandler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()

        val manager = requireNotNull(getSystemService(AudioManager::class.java)) {
            "AudioManager is unavailable."
        }
        audioManager = manager

        val preferredUsbDevice = findPreferredUsbOutput(manager)
        preferredUsbDeviceId = preferredUsbDevice?.id
        AudioDiagnosticsStore.recordUsbSelection(
            preferredUsbDevice,
            "USB output inventory checked when playback service started."
        )

        val outputProvider = AndroidPreferredMixerMedia3OutputProvider(this) {
            preferredUsbDeviceId
        }
        val renderersFactory = SonicRenderersFactory(this, outputProvider)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val exoPlayer = ExoPlayer.Builder(this, renderersFactory)
            .build()
            .apply {
                setAudioAttributes(audioAttributes, true)
                setVolume(INITIAL_TEST_VOLUME)
                AudioDiagnosticsStore.recordPlayerVolume(INITIAL_TEST_VOLUME)
                setHandleAudioBecomingNoisy(true)
                setPreferredAudioDevice(preferredUsbDevice)
            }

        player = exoPlayer
        mediaSession = MediaSession.Builder(this, exoPlayer).build()
        registerUsbDeviceMonitoring(manager)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onDestroy() {
        audioDeviceCallback?.let { callback ->
            audioManager?.unregisterAudioDeviceCallback(callback)
        }
        audioDeviceCallback = null

        mediaSession?.release()
        player?.release()
        mediaSession = null
        player = null
        preferredUsbDeviceId = null
        audioManager = null
        super.onDestroy()
    }

    private fun registerUsbDeviceMonitoring(manager: AudioManager) {
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                refreshPreferredUsbOutput(manager)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                refreshPreferredUsbOutput(manager)
            }
        }
        audioDeviceCallback = callback
        manager.registerAudioDeviceCallback(callback, audioDeviceCallbackHandler)

        // Re-read after registering to close the small race between initial
        // discovery and callback registration.
        refreshPreferredUsbOutput(manager)
    }

    private fun refreshPreferredUsbOutput(manager: AudioManager) {
        val preferredUsbDevice = findPreferredUsbOutput(manager)
        AudioDiagnosticsStore.recordUsbSelection(
            preferredUsbDevice,
            "USB output inventory refreshed after an Android audio-device callback."
        )
        val nextId = preferredUsbDevice?.id
        if (nextId == preferredUsbDeviceId) return

        preferredUsbDeviceId = nextId
        // Ask ExoPlayer to prefer the newly discovered USB output.
        // A preferred route is a request, not proof of the active route.
        player?.setPreferredAudioDevice(preferredUsbDevice)
    }

    private fun findPreferredUsbOutput(audioManager: AudioManager): AudioDeviceInfo? =
        audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.isSink && it.isUsbAudioDevice() }
            .sortedWith(
                compareBy<AudioDeviceInfo>(
                    { if (it.type == AudioDeviceInfo.TYPE_USB_HEADSET) 0 else 1 },
                    { it.id }
                )
            )
            .firstOrNull()

    private fun AudioDeviceInfo.isUsbAudioDevice(): Boolean =
        type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_ACCESSORY
}
