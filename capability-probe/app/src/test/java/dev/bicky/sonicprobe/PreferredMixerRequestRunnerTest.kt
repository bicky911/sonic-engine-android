package dev.bicky.sonicprobe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PreferredMixerRequestRunnerTest {
    private val requested = MixerProfileSignature(
        sampleRate = 96000,
        encoding = 2,
        channelMask = 3,
        channelIndexMask = 0,
        behavior = 1
    )

    @Test
    fun aStaleProfileIsNotSubstitutedByItsFormerListIndex() {
        val currentlySupported = listOf(requested.copy(sampleRate = 48000))

        assertNull(findCurrentProfileIndex(currentlySupported, requested))
    }

    @Test
    fun aMatchingProfileCanBeFoundAfterItsListIndexChanges() {
        val currentlySupported = listOf(requested.copy(sampleRate = 48000), requested)

        assertEquals(1, findCurrentProfileIndex(currentlySupported, requested))
    }

    @Test
    fun existingPreferenceIsNeverOverwrittenOrCleared() {
        val existing = requested.copy(sampleRate = 48000)
        val access = FakeAccess(initialPreference = existing)

        val result = runPreferredMixerRequestCheck(7, 2, requested, access)

        assertNull(result.requestAccepted)
        assertNull(result.readBackMatched)
        assertNull(result.cleared)
        assertEquals(0, access.setCalls)
        assertEquals(0, access.clearCalls)
        assertTrue(result.message.contains("not overwritten"))
    }

    @Test
    fun rejectedRequestIsNotReportedAsApplied() {
        val access = FakeAccess(setAccepted = false)

        val result = runPreferredMixerRequestCheck(7, 2, requested, access)

        assertEquals(false, result.requestAccepted)
        assertNull(result.readBackMatched)
        assertNull(result.cleared)
        assertEquals(0, access.clearCalls)
    }

    @Test
    fun acceptedRequestIsReadBackAndThenCleared() {
        val access = FakeAccess()

        val result = runPreferredMixerRequestCheck(7, 2, requested, access)

        assertEquals(true, result.requestAccepted)
        assertEquals(true, result.readBackMatched)
        assertEquals(true, result.cleared)
        assertNull(access.currentPreference)
    }

    @Test
    fun readBackMismatchIsReportedAndPreferenceStillCleared() {
        val access = FakeAccess(readBackValue = requested.copy(sampleRate = 44100))

        val result = runPreferredMixerRequestCheck(7, 2, requested, access)

        assertEquals(true, result.requestAccepted)
        assertEquals(false, result.readBackMatched)
        assertEquals(true, result.cleared)
        assertTrue(result.message.contains("did not match"))
    }

    @Test
    fun failedCleanupRemainsVisibleForManualRecovery() {
        val access = FakeAccess(clearAccepted = false)

        val result = runPreferredMixerRequestCheck(7, 2, requested, access)

        assertEquals(true, result.requestAccepted)
        assertEquals(false, result.cleared)
        assertTrue(result.message.contains("manual clear"))
    }

    @Test
    fun setExceptionStillAttemptsCleanup() {
        val access = FakeAccess(throwOnSet = true)

        val result = runPreferredMixerRequestCheck(7, 2, requested, access)

        assertNull(result.requestAccepted)
        assertEquals(true, result.cleared)
        assertEquals(1, access.clearCalls)
        assertTrue(result.message.contains("set request failed"))
    }

    private class FakeAccess(
        initialPreference: MixerProfileSignature? = null,
        private val setAccepted: Boolean = true,
        private val readBackValue: MixerProfileSignature? = null,
        private val clearAccepted: Boolean = true,
        private val throwOnSet: Boolean = false
    ) : MixerPreferenceAccess {
        var setCalls = 0
        var clearCalls = 0
        var currentPreference: MixerProfileSignature? = initialPreference

        override fun getPreferred(): MixerProfileSignature? = currentPreference

        override fun setPreferred(): Boolean {
            setCalls += 1
            if (throwOnSet) throw IllegalStateException("injected set failure")
            if (setAccepted) currentPreference = readBackValue ?: requestedSignature
            return setAccepted
        }

        override fun clearPreferred(): Boolean {
            clearCalls += 1
            if (clearAccepted) currentPreference = null
            return clearAccepted
        }

        private val requestedSignature: MixerProfileSignature
            get() = MixerProfileSignature(96000, 2, 3, 0, 1)
    }
}
