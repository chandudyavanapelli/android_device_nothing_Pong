/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager

class GlyphSettings(context: Context) {
    val prefs: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)
    private val config = GlyphConfig(context)

    val isEnabled
        get() = prefs.getBoolean(KEY_ENABLE, true)

    val brightness
        get() = prefs.getInt(KEY_BRIGHTNESS, config.brightnessDefault)

    val isAutoBrightnessEnabled
        get() = config.hasAutoBrightness && prefs.getBoolean(KEY_AUTO_BRIGHTNESS, true)

    val isFlipEnabled
        get() = config.hasFlip && prefs.getBoolean(KEY_FLIP, false)

    val flipRingerMode
        get() = prefs.getString(KEY_FLIP_RINGER_MODE, null)?.toInt() ?: DEFAULT_FLIP_RINGER_MODE

    val isVolumeIndicatorEnabled
        get() = config.hasVolumeIndicator && prefs.getBoolean(KEY_VOLUME_INDICATOR, true)

    val isAssistantEnabled
        get() = config.hasAudio && prefs.getBoolean(KEY_ASSISTANT, true)

    val isChargingMeterEnabled
        get() = config.hasChargingMeter && prefs.getBoolean(KEY_CHARGING_METER, true)

    val isMusicEnabled
        get() = config.hasAudio && prefs.getBoolean(KEY_MUSIC, false)

    val isProgressEnabled
        get() = config.hasProgress && prefs.getBoolean(KEY_PROGRESS, false)

    val progressPackages: Set<String>
        get() = prefs.getStringSet(KEY_PROGRESS_PACKAGES, null) ?: emptySet()

    val essentialPackages: Set<String>
        get() =
            if (config.hasEssential) prefs.getStringSet(KEY_ESSENTIAL_PACKAGES, null) ?: emptySet()
            else emptySet()

    val timerDurationMs
        get() = prefs.getString(KEY_TIMER_DURATION, null)?.toLong() ?: DEFAULT_TIMER_DURATION_MS

    val isTimerAlarmMuted
        get() = prefs.getBoolean(KEY_TIMER_MUTE_ALARM, false)

    val isBedtimeEnabled
        get() = prefs.getBoolean(KEY_BEDTIME, false)

    val bedtimeStart
        get() = prefs.getInt(KEY_BEDTIME_START, DEFAULT_BEDTIME_START)

    val bedtimeEnd
        get() = prefs.getInt(KEY_BEDTIME_END, DEFAULT_BEDTIME_END)

    val bedtimeDays: Set<String>
        get() = prefs.getStringSet(KEY_BEDTIME_DAYS, null) ?: ALL_DAYS

    companion object {
        const val KEY_ENABLE = "glyph_enable"
        const val KEY_BRIGHTNESS = "glyph_brightness"
        const val KEY_AUTO_BRIGHTNESS = "glyph_auto_brightness"
        const val KEY_FLIP = "glyph_flip"
        const val KEY_FLIP_RINGER_MODE = "glyph_flip_ringer_mode"
        const val KEY_VOLUME_INDICATOR = "glyph_volume_indicator"
        const val KEY_ASSISTANT = "glyph_assistant"
        const val KEY_CHARGING_METER = "glyph_charging_meter"
        const val KEY_MUSIC = "glyph_music"
        const val KEY_PROGRESS = "glyph_progress"
        const val KEY_PROGRESS_PACKAGES = "glyph_progress_packages"
        const val KEY_ESSENTIAL_PACKAGES = "glyph_essential_packages"
        const val KEY_TIMER_DURATION = "glyph_timer_duration"
        const val KEY_TIMER_MUTE_ALARM = "glyph_timer_mute_alarm"
        const val KEY_BEDTIME = "glyph_bedtime"
        const val KEY_BEDTIME_START = "glyph_bedtime_start"
        const val KEY_BEDTIME_END = "glyph_bedtime_end"
        const val KEY_BEDTIME_DAYS = "glyph_bedtime_days"

        private const val DEFAULT_FLIP_RINGER_MODE = 0
        private const val DEFAULT_TIMER_DURATION_MS = 5 * 60 * 1000L
        private const val DEFAULT_BEDTIME_START = 22 * 60
        private const val DEFAULT_BEDTIME_END = 7 * 60
        private val ALL_DAYS = (1..7).map { it.toString() }.toSet()
    }
}
