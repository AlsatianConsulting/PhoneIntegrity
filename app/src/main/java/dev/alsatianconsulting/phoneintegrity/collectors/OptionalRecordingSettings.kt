package dev.alsatianconsulting.phoneintegrity.collectors

import android.content.Context

object OptionalRecordingSettings {
    const val PREFS = "optional_recording_settings"
    private const val AUDIO_ENABLED = "audio_enabled"
    private const val SCREEN_ENABLED = "screen_enabled"

    fun isAudioEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(AUDIO_ENABLED, false)

    fun isScreenEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(SCREEN_ENABLED, false)

    fun setAudioEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(AUDIO_ENABLED, enabled)
            .apply()
    }

    fun setScreenEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(SCREEN_ENABLED, enabled)
            .apply()
    }
}
