package dev.bicky.sonicplayer.playback

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import dev.bicky.sonicplayer.audio.output.AndroidPreferredMixerMedia3OutputProvider

/**
 * Keeps Media3's standard decoders/renderers while injecting Sonic's USB-aware
 * AudioOutputProvider into DefaultAudioSink.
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
    ): AudioSink =
        DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
            .setAudioOutputProvider(audioOutputProvider)
            .build()
}
