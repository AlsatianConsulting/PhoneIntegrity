package dev.alsatianconsulting.phoneintegrity.collectors

import dev.alsatianconsulting.phoneintegrity.collectors.LocationPermissionAvailability.State
import org.junit.Assert.assertEquals
import org.junit.Test

class LocationPermissionAvailabilityTest {
    @Test
    fun missingFineLocationMakesRouteCollectionUnavailable() {
        assertEquals(
            State.MISSING_FINE,
            LocationPermissionAvailability.classify(fineLocation = false, backgroundLocation = false)
        )
        assertEquals(
            State.MISSING_FINE,
            LocationPermissionAvailability.classify(fineLocation = false, backgroundLocation = true)
        )
    }

    @Test
    fun missingBackgroundLocationMarksCollectionLimited() {
        assertEquals(
            State.MISSING_BACKGROUND,
            LocationPermissionAvailability.classify(fineLocation = true, backgroundLocation = false)
        )
    }

    @Test
    fun grantedFineAndBackgroundLocationAreAvailable() {
        assertEquals(
            State.AVAILABLE,
            LocationPermissionAvailability.classify(fineLocation = true, backgroundLocation = true)
        )
    }
}
