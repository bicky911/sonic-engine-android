package dev.bicky.sonicplayer.audio.pcm

enum class PcmSampleEncoding { SIGNED_INTEGER, UNSIGNED_INTEGER, FLOAT }
enum class PcmSampleAlignment { LEAST_SIGNIFICANT, MOST_SIGNIFICANT, NOT_APPLICABLE }
enum class PcmByteOrder { LITTLE_ENDIAN, BIG_ENDIAN }
enum class PcmInterleaving { INTERLEAVED, PLANAR }

enum class PcmChannelPosition {
    FRONT_LEFT, FRONT_RIGHT, FRONT_CENTER, LOW_FREQUENCY,
    BACK_LEFT, BACK_RIGHT, BACK_CENTER, SIDE_LEFT, SIDE_RIGHT,
    TOP_CENTER, TOP_FRONT_LEFT, TOP_FRONT_CENTER, TOP_FRONT_RIGHT,
    TOP_BACK_LEFT, TOP_BACK_CENTER, TOP_BACK_RIGHT
}

/**
 * A layout is either explicitly positioned or has a known count with
 * unspecified speaker mapping. Never guess channel positions from count.
 */
sealed interface PcmChannelLayout {
    val channelCount: Int

    data class Positioned(
        val positions: List<PcmChannelPosition>
    ) : PcmChannelLayout {
        init {
            require(positions.isNotEmpty()) { "A positioned layout must contain at least one channel." }
            require(positions.distinct().size == positions.size) {
                "A channel position may appear only once in a layout."
            }
        }

        override val channelCount: Int
            get() = positions.size
    }

    data class Unspecified(
        override val channelCount: Int
    ) : PcmChannelLayout {
        init {
            require(channelCount > 0) { "Channel count must be positive." }
        }
    }

    companion object {
        val MONO = Positioned(listOf(PcmChannelPosition.FRONT_CENTER))
        val STEREO = Positioned(
            listOf(PcmChannelPosition.FRONT_LEFT, PcmChannelPosition.FRONT_RIGHT)
        )
    }
}

/**
 * Describes PCM representation independently of decoder/device support.
 * Valid bits and container bits are deliberately separate.
 */
data class PcmFormat(
    val sampleRateHz: Int,
    val channelLayout: PcmChannelLayout,
    val encoding: PcmSampleEncoding,
    val validBitsPerSample: Int,
    val containerBitsPerSample: Int,
    val sampleAlignment: PcmSampleAlignment = PcmSampleAlignment.LEAST_SIGNIFICANT,
    val byteOrder: PcmByteOrder = PcmByteOrder.LITTLE_ENDIAN,
    val interleaving: PcmInterleaving = PcmInterleaving.INTERLEAVED
) {
    init {
        require(sampleRateHz > 0) { "Sample rate must be positive." }
        require(containerBitsPerSample > 0 && containerBitsPerSample % 8 == 0) {
            "Container size must be a positive whole number of bytes."
        }
        require(validBitsPerSample in 1..containerBitsPerSample) {
            "Valid sample bits must fit inside the sample container."
        }
        require(channelLayout.channelCount > 0) { "Channel count must be positive." }

        if (encoding == PcmSampleEncoding.FLOAT) {
            require(validBitsPerSample == containerBitsPerSample) {
                "Floating-point PCM must describe the full floating-point container."
            }
            require(sampleAlignment == PcmSampleAlignment.NOT_APPLICABLE) {
                "Integer sample alignment does not apply to floating-point PCM."
            }
        } else {
            require(sampleAlignment != PcmSampleAlignment.NOT_APPLICABLE) {
                "Integer PCM must specify valid-bit alignment."
            }
        }
    }

    val channelCount: Int
        get() = channelLayout.channelCount

    val bytesPerSample: Int
        get() = containerBitsPerSample / 8

    val bytesPerFrame: Int
        get() = Math.multiplyExact(bytesPerSample, channelCount)

    fun byteCountForFrames(frameCount: Int): Int {
        require(frameCount >= 0) { "Frame count cannot be negative." }
        return Math.multiplyExact(frameCount, bytesPerFrame)
    }
}
