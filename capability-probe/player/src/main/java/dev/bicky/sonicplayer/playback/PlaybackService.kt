package dev.bicky.sonicplayer.playback

import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import dev.bicky.sonicplayer.audio.output.AndroidPreferredMixerMedia3OutputProvider

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var preferredUsbDeviceId: Int? = null

    override fun onCreate() {
        super.onCreate()

        val audioManager = requireNotNull(getSystemService(AudioManager::class.java)) {
            "AudioManager is unavailable."
        }
        val preferredUsbDevice = findPreferredUsbOutput(audioManager)
        preferredUsbDeviceId = preferredUsbDevice?.id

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
                setHandleAudioBecomingNoisy(true)
                setPreferredAudioDevice(preferredUsbDevice)
            }

        player = exoPlayer
        mediaSession = MediaSession.Builder(this, exoPlayer).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onDestroy() {
        mediaSession?.release()
        player?.release()
        mediaSession = null
        player = null
        preferredUsbDeviceId = null
        super.onDestroy()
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
