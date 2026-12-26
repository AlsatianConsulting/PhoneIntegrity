package dev.alsatianconsulting.phoneintegrity.util

import java.time.Instant

object Time {
    fun utcNow(): String = Instant.now().toString()
}
