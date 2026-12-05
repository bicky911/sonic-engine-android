package dev.bicky.sonicplayer

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackTextFormatterTest {
    @Test
    fun formatsZeroDuration() {
        assertEquals("0:00", PlaybackTextFormatter.formatTime(0L))
    }

    @Test
    fun formatsMinutesAndSeconds() {
        assertEquals("3:07", PlaybackTextFormatter.formatTime(187_000L))
    }

    @Test
    fun clampsNegativeDurationToZero() {
        assertEquals("0:00", PlaybackTextFormatter.formatTime(-1L))
    }

    @Test
    fun supportsDurationsLongerThanOneHour() {
        assertEquals("61:02", PlaybackTextFormatter.formatTime(3_662_000L))
    }
}
