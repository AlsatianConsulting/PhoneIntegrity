package dev.alsatianconsulting.phoneintegrity.collectors

/**
 * Settings a session watches for changes, chosen because someone with the
 * phone could use them to watch the owner, keep the phone open, or reach it
 * from a computer. Values Android won't let an app read are skipped.
 */
object WatchedSettings {
    enum class Namespace { GLOBAL, SECURE, SYSTEM }
    data class Key(val namespace: Namespace, val name: String)

    val KEYS: List<Key> = listOf(
        Key(Namespace.GLOBAL, "development_settings_enabled"),
        Key(Namespace.GLOBAL, "adb_enabled"),
        Key(Namespace.GLOBAL, "adb_wifi_enabled"),
        Key(Namespace.GLOBAL, "airplane_mode_on"),
        Key(Namespace.GLOBAL, "auto_time"),
        Key(Namespace.GLOBAL, "auto_time_zone"),
        Key(Namespace.GLOBAL, "private_dns_mode"),
        Key(Namespace.GLOBAL, "private_dns_specifier"),
        Key(Namespace.GLOBAL, "http_proxy"),
        Key(Namespace.GLOBAL, "stay_on_while_plugged_in"),
        Key(Namespace.GLOBAL, "wifi_on"),
        Key(Namespace.GLOBAL, "bluetooth_on"),
        Key(Namespace.SECURE, "default_input_method"),
        Key(Namespace.SECURE, "enabled_input_methods"),
        Key(Namespace.SECURE, "enabled_accessibility_services"),
        Key(Namespace.SECURE, "enabled_notification_listeners"),
        Key(Namespace.SECURE, "location_mode"),
        Key(Namespace.SYSTEM, "screen_off_timeout"),
        Key(Namespace.SYSTEM, "screen_brightness_mode"),
    )

    data class Change(val key: Key, val from: String?, val to: String?)

    /** Changes between two readings; a key missing from either reading was unreadable and is skipped. */
    fun diff(before: Map<Key, String?>, after: Map<Key, String?>): List<Change> =
        after.keys.filter { it in before && before[it] != after[it] }.map { Change(it, before[it], after[it]) }
}
