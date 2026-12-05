package dev.bicky.sonicplayer

import dev.bicky.sonicplayer.library.TrackTitleFormatter
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackTitleFormatterTest {
    @Test
    fun removesCommonAudioExtension() {
        assertEquals("Ambient Session", TrackTitleFormatter.fromDisplayName("Ambient_Session.flac"))
    }

    @Test
    fun keepsNamesWithoutAnExtension() {
        assertEquals("Live recording", TrackTitleFormatter.fromDisplayName("Live recording"))
    }

    @Test
    fun usesFallbackForBlankNames() {
        assertEquals("Audio file", TrackTitleFormatter.fromDisplayName("   "))
    }
}
