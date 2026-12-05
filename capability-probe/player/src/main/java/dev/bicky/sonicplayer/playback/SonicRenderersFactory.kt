package dev.bicky.sonicplayer.playback

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import dev.bicky.sonicplayer.audio.output.AndroidPreferredMixerMedia3OutputProvider

/**
 * Keeps Media3's standard decoders/renderers while routing decoded PCM through
 * Sonic's PCM-only sink. The sink bypasses DefaultAudioSink's app-side startup
 * ramp; it does not claim Android/HAL/USB/DAC bit-perfect verification.
 */
@OptIn(UnstableApi::class)
class SonicRenderersFactory(
    context: Context,
    private val audioOutputProvider: AndroidPreferredMixerMedia3OutputProvider
) : DefaultRenderersFactory(context) {

    @Suppress("UNUSED_PARAMETER")
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean
    ): AudioSink = SamplePreservingPcmAudioSink(audioOutputProvider)
}
