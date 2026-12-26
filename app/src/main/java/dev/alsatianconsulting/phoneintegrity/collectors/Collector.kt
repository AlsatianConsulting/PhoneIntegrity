package dev.alsatianconsulting.phoneintegrity.collectors

import kotlinx.coroutines.CoroutineScope

interface Collector {
    val name: String
    fun start(scope: CoroutineScope)
    fun stop()
}
