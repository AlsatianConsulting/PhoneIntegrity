package dev.alsatianconsulting.phoneintegrity.session

import dev.alsatianconsulting.phoneintegrity.session.ForegroundTypePolicy.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundTypePolicyTest {
    private val all = ForegroundTypePolicy.Inputs(
        sdk = 36, backgroundStart = false, fineLocationGranted = true, backgroundLocationGranted = false,
        audioWanted = true, microphoneGranted = true, screenRecordingReady = true
    )

    @Test fun backgroundStartsAreTheSystemOnes() {
        assertTrue(ForegroundTypePolicy.isBackgroundStart(null))
        assertTrue(ForegroundTypePolicy.isBackgroundStart("boot_android.intent.action.BOOT_COMPLETED"))
        assertTrue(ForegroundTypePolicy.isBackgroundStart("boot_android.intent.action.LOCKED_BOOT_COMPLETED"))
        assertTrue(ForegroundTypePolicy.isBackgroundStart("user_unlocked"))
        assertFalse(ForegroundTypePolicy.isBackgroundStart(IntegritySessionService.ACTION_START))
        assertFalse(ForegroundTypePolicy.isBackgroundStart(IntegritySessionService.ACTION_FOREGROUND_RESUME))
    }

    @Test fun foregroundStartClaimsEverythingGranted() {
        assertEquals(setOf(Kind.SPECIAL_USE, Kind.LOCATION, Kind.MICROPHONE, Kind.MEDIA_PROJECTION), ForegroundTypePolicy.kinds(all))
    }

    @Test fun bootNeverUsesDataSyncMicrophoneOrProjectionOnAndroid14Plus() {
        val k = ForegroundTypePolicy.kinds(all.copy(backgroundStart = true))
        assertEquals(setOf(Kind.SPECIAL_USE), k)
        val withBgLocation = ForegroundTypePolicy.kinds(all.copy(backgroundStart = true, backgroundLocationGranted = true))
        assertEquals(setOf(Kind.SPECIAL_USE, Kind.LOCATION), withBgLocation)
    }

    @Test fun olderAndroidUsesDataSync() {
        assertEquals(Kind.DATA_SYNC, ForegroundTypePolicy.base(33))
        assertTrue(Kind.DATA_SYNC in ForegroundTypePolicy.kinds(all.copy(sdk = 29, backgroundStart = true)))
    }

    @Test fun nothingOptionalWithoutConsent() {
        val k = ForegroundTypePolicy.kinds(all.copy(audioWanted = false, screenRecordingReady = false, fineLocationGranted = false))
        assertEquals(setOf(Kind.SPECIAL_USE), k)
    }
}
