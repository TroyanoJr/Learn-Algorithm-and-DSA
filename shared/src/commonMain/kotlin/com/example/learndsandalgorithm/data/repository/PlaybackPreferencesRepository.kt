package com.example.learndsandalgorithm.data.repository

import com.russhwolf.settings.Settings

class PlaybackPreferencesRepository(private val settings: Settings = Settings()) {
    companion object {
        val supportedSpeeds = listOf(0.5f, 1f, 1.5f, 2f)
        private const val KEY = "default_playback_speed"
    }
    fun getDefaultSpeed(): Float = runCatching {
        settings.getString(KEY, "1").toFloatOrNull()?.takeIf { it in supportedSpeeds } ?: 1f
    }.getOrDefault(1f)
    fun setDefaultSpeed(speed: Float) {
        require(speed in supportedSpeeds)
        settings.putString(KEY, speed.toString())
    }
}
