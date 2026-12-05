package dev.bicky.sonicplayer.playback

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import dev.bicky.sonicplayer.audio.output.AndroidPreferredMixerMedia3OutputProvider

/**
 * Uses Media3's maintained AudioSink path while Sonic's custom PCM sink remains
 * under investigation. The USB-aware AudioOutputProvider is retained, but the
 * standard Media3 processing and volume behavior are restored for safer playback.
 *
 * This configuration does not claim application-side sample preservation or
 * end-to-end bit-perfect output.
 */
@OptIn(UnstableApi::class)
class SonicRenderersFactory(
    context: Context,
    private val audioOutputProvider: AndroidPreferredMixerMedia3OutputProvider
) : DefaultRenderersFactory(context) {

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean
    ): AudioSink = DefaultAudioSink.Builder(context)
        .setEnableFloatOutput(enableFloatOutput)
        .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
        .setAudioOutputProvider(audioOutputProvider)
        .build()
}
