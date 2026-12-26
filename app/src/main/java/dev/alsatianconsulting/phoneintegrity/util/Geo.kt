package dev.alsatianconsulting.phoneintegrity.util

import dev.alsatianconsulting.phoneintegrity.data.model.GpsFix
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object Geo {
    /**
     * Distance actually moved. A still phone's fixes wander by their accuracy
     * radius (often 15-100 m indoors), so summing every hop invents travel.
     * A move counts only once the position has left the last counted point by
     * more than both fixes' accuracy (and at least [MIN_STEP_METERS]).
     */
    fun distanceMeters(fixes: List<GpsFix>): Double {
        var anchor = fixes.firstOrNull() ?: return 0.0
        var total = 0.0
        for (fix in fixes.drop(1)) {
            val d = haversineMeters(anchor.latitude, anchor.longitude, fix.latitude, fix.longitude)
            val noise = maxOf(MIN_STEP_METERS, (anchor.accuracyMeters ?: 0f).toDouble(), (fix.accuracyMeters ?: 0f).toDouble())
            if (d > noise) {
                total += d
                anchor = fix
            }
        }
        return total
    }

    const val MIN_STEP_METERS = 10.0

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val earthRadiusMeters = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        return earthRadiusMeters * 2 * atan2(sqrt(a), sqrt(1 - a))
    }
}
