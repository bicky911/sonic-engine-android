package dev.bicky.sonicplayer

import dev.bicky.sonicplayer.playback.Uac1SynchronousPacketPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Uac1SynchronousPacketPlannerTest {
    @Test
    fun distributes44100HzFramesAcrossTenMillisecondPackets() {
        val planner = Uac1SynchronousPacketPlanner(
            sampleRateHz = 44_100,
            channelCount = 2,
            subframeSizeBytes = 3,
            maxPacketSizeBytes = 288
        )

        val packets = (0 until 10).map { planner.nextPacket() }

        assertEquals(
            listOf(44, 44, 44, 44, 44, 44, 44, 44, 44, 45),
            packets.map { it.pcmFrames }
        )
        assertEquals(
            listOf(264, 264, 264, 264, 264, 264, 264, 264, 264, 270),
            packets.map { it.payloadBytes }
        )
    }

    @Test
    fun producesExactly44100FramesAcrossOneSecond() {
        val planner = Uac1SynchronousPacketPlanner(
            sampleRateHz = 44_100,
            channelCount = 2,
            subframeSizeBytes = 3,
            maxPacketSizeBytes = 288
        )

        val packets = (0 until 1_000).map { planner.nextPacket() }

        assertEquals(44_100, packets.sumOf { it.pcmFrames })
        assertTrue(packets.all { it.payloadBytes <= 288 })
    }

    @Test
    fun producesFixed48kHzPcm16Packets() {
        val planner = Uac1SynchronousPacketPlanner(
            sampleRateHz = 48_000,
            channelCount = 2,
            subframeSizeBytes = 2,
            maxPacketSizeBytes = 192
        )

        val packet = planner.nextPacket()

        assertEquals(48, packet.pcmFrames)
        assertEquals(192, packet.payloadBytes)
    }

    @Test
    fun producesFixed48kHzPcm24PacketsAtEndpointCapacity() {
        val planner = Uac1SynchronousPacketPlanner(
            sampleRateHz = 48_000,
            channelCount = 2,
            subframeSizeBytes = 3,
            maxPacketSizeBytes = 288
        )

        val packet = planner.nextPacket()

        assertEquals(48, packet.pcmFrames)
        assertEquals(288, packet.payloadBytes)
    }

    @Test
    fun resetRestartsTheFractionalPacketPattern() {
        val planner = Uac1SynchronousPacketPlanner(
            sampleRateHz = 44_100,
            channelCount = 2,
            subframeSizeBytes = 2,
            maxPacketSizeBytes = 192
        )

        val firstTen = (0 until 10).map { planner.nextPacket().pcmFrames }
        planner.reset()
        val secondTen = (0 until 10).map { planner.nextPacket().pcmFrames }

        assertEquals(firstTen, secondTen)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsPacketCapacityTooSmallForTheAdvertisedFormat() {
        Uac1SynchronousPacketPlanner(
            sampleRateHz = 44_100,
            channelCount = 2,
            subframeSizeBytes = 3,
            maxPacketSizeBytes = 269
        )
    }
}
