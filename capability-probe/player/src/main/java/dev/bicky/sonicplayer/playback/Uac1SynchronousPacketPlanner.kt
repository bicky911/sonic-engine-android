package dev.bicky.sonicplayer.playback

/**
 * Plans PCM payload sizes for a UAC1 synchronous isochronous endpoint serviced
 * at a full-speed USB frame interval.
 *
 * This class does not submit USB transfers or prove the endpoint clock is stable.
 * It only distributes the integer number of PCM frames across fixed-duration
 * USB frames while preserving the exact long-term sample rate.
 */
data class SynchronousIsochronousPacketPlan(
    val pcmFrames: Int,
    val payloadBytes: Int
)

class Uac1SynchronousPacketPlanner(
    private val sampleRateHz: Int,
    private val channelCount: Int,
    private val subframeSizeBytes: Int,
    private val maxPacketSizeBytes: Int,
    private val intervalMilliseconds: Int = 1
) {
    private val bytesPerPcmFrame: Int
    private val maxPcmFramesPerPacket: Long
    private var fractionalFrameRemainder = 0L

    init {
        require(sampleRateHz > 0) { "sampleRateHz must be positive." }
        require(channelCount > 0) { "channelCount must be positive." }
        require(subframeSizeBytes > 0) { "subframeSizeBytes must be positive." }
        require(maxPacketSizeBytes > 0) { "maxPacketSizeBytes must be positive." }
        require(intervalMilliseconds > 0) { "intervalMilliseconds must be positive." }

        bytesPerPcmFrame = Math.multiplyExact(channelCount, subframeSizeBytes)
        maxPcmFramesPerPacket =
            (sampleRateHz.toLong() * intervalMilliseconds + 999L) / 1_000L
        val largestPayload = Math.multiplyExact(maxPcmFramesPerPacket, bytesPerPcmFrame.toLong())
        require(largestPayload <= maxPacketSizeBytes.toLong()) {
            "The advertised packet capacity is too small for this PCM format and interval."
        }
    }

    /**
     * Returns the next packet's PCM frame count and payload size.
     *
     * The fractional remainder is carried forward. For 44.1 kHz at 1 ms this
     * produces nine 44-frame packets and one 45-frame packet per ten frames.
     */
    fun nextPacket(): SynchronousIsochronousPacketPlan {
        val scaledFrames =
            sampleRateHz.toLong() * intervalMilliseconds + fractionalFrameRemainder
        val pcmFrames = (scaledFrames / 1_000L).toInt()
        fractionalFrameRemainder = scaledFrames % 1_000L
        val payloadBytes = Math.multiplyExact(pcmFrames, bytesPerPcmFrame)

        check(payloadBytes <= maxPacketSizeBytes) {
            "Planned payload exceeds the endpoint's advertised maximum packet size."
        }

        return SynchronousIsochronousPacketPlan(
            pcmFrames = pcmFrames,
            payloadBytes = payloadBytes
        )
    }

    fun reset() {
        fractionalFrameRemainder = 0L
    }
}
