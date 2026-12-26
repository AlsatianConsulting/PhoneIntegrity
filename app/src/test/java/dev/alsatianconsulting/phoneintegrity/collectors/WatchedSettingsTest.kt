package dev.alsatianconsulting.phoneintegrity.collectors

import dev.alsatianconsulting.phoneintegrity.collectors.WatchedSettings.Key
import dev.alsatianconsulting.phoneintegrity.collectors.WatchedSettings.Namespace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchedSettingsTest {
    private val adb = Key(Namespace.GLOBAL, "adb_enabled")
    private val dns = Key(Namespace.GLOBAL, "private_dns_mode")
    private val ime = Key(Namespace.SECURE, "default_input_method")

    @Test fun reportsEachChangedSettingWithBothValues() {
        val changes = WatchedSettings.diff(mapOf(adb to "1", dns to null, ime to "a"), mapOf(adb to "0", dns to "hostname", ime to "a"))
        assertEquals(setOf(WatchedSettings.Change(adb, "1", "0"), WatchedSettings.Change(dns, null, "hostname")), changes.toSet())
    }

    @Test fun unreadableSettingsAreSkipped() {
        assertTrue(WatchedSettings.diff(mapOf(adb to "1"), mapOf(ime to "x")).isEmpty())
    }

    @Test fun watchesTheSettingsThatMatterForTampering() {
        val names = WatchedSettings.KEYS.map { it.name }
        listOf("adb_enabled", "adb_wifi_enabled", "private_dns_specifier", "http_proxy", "enabled_accessibility_services", "default_input_method")
            .forEach { assertTrue(it, it in names) }
    }
}
