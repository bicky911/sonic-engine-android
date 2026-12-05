package dev.bicky.sonicplayer.audio.pcm

import java.nio.ByteBuffer

/**
 * A read-only view of timestamped PCM frames crossing an engine boundary.
 * The producer retains ownership and must keep memory alive until consumption ends.
 */
class PcmBuffer(
    val format: PcmFormat,
    val frameCount: Int,
    val presentationTimeUs: Long?,
    data: ByteBuffer
) {
    private val dataView: ByteBuffer = data.slice().asReadOnlyBuffer()
    private val requiredByteCount: Int = format.byteCountForFrames(frameCount)

    init {
        require(frameCount > 0) { "A PCM buffer must contain at least one frame." }
        require(dataView.remaining() >= requiredByteCount) {
            "PCM buffer is shorter than the declared frame count."
        }
    }

    fun dataForRead(): ByteBuffer =
        dataView.asReadOnlyBuffer().apply { limit(requiredByteCount) }

    val byteCount: Int
        get() = requiredByteCount
}
