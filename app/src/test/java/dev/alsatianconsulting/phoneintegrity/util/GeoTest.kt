package dev.alsatianconsulting.phoneintegrity.util

import dev.alsatianconsulting.phoneintegrity.data.model.GpsFix
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoTest {
    @Test
    fun distanceMetersSumsRouteSegments() {
        val distance = Geo.distanceMeters(
            listOf(
                GpsFix("2026-06-05T00:00:00Z", 40.0, -75.0, 5f, "gps"),
                GpsFix("2026-06-05T00:01:00Z", 40.001, -75.0, 5f, "gps"),
                GpsFix("2026-06-05T00:02:00Z", 40.001, -75.001, 5f, "gps")
            )
        )

        assertTrue(distance > 190.0)
        assertTrue(distance < 210.0)
    }

    @Test
    fun aStillPhoneWithWanderingFixesTravelsNowhere() {
        // Indoors: fixes wander ~20 m with 30-100 m accuracy while the phone sits on a desk.
        val distance = Geo.distanceMeters(
            listOf(
                GpsFix("t0", 40.0, -75.0, 30f, "fused"),
                GpsFix("t1", 40.00015, -75.0, 70f, "fused"),
                GpsFix("t2", 40.0, -75.0002, 100f, "fused"),
                GpsFix("t3", 40.0001, -75.0001, 15f, "fused")
            )
        )
        assertTrue(distance == 0.0)
    }
}
