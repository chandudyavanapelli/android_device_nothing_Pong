/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.preference.Preference
import androidx.preference.TwoStatePreference
import com.android.settingslib.PrimarySwitchPreference
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import com.android.settingslib.widget.SliderPreference

class GlyphSettingsFragment :
    SettingsBasePreferenceFragment(), SharedPreferences.OnSharedPreferenceChangeListener {
    private lateinit var config: GlyphConfig
    private lateinit var settings: GlyphSettings
    private lateinit var manager: GlyphManager
    private lateinit var preview: GlyphPreviewPreference
    private lateinit var brightness: SliderPreference

    private val handler = Handler(Looper.getMainLooper())
    private val clearPreview = Runnable { manager.clear(config.lightBrightness) }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.glyph_settings, rootKey)
        config = GlyphConfig(requireContext())
        settings = GlyphSettings(requireContext())
        manager = GlyphManager.getInstance(requireContext())

        preview = findPreference(KEY_PREVIEW)!!

        brightness = findPreference(GlyphSettings.KEY_BRIGHTNESS)!!
        brightness.isEnabled = !settings.isAutoBrightnessEnabled
        brightness.setOnPreferenceChangeListener { _, value ->
            showBrightness(value as Int)
            true
        }

        findPreference<Preference>(GlyphSettings.KEY_AUTO_BRIGHTNESS)!!.apply {
            isVisible = config.hasAutoBrightness
            setOnPreferenceChangeListener { _, value ->
                brightness.isEnabled = !(value as Boolean)
                true
            }
        }

        hideUnless(config.hasFlip, GlyphSettings.KEY_FLIP)
        hideUnless(config.hasEssential, KEY_ESSENTIAL)
        hideUnless(config.hasVolumeIndicator, GlyphSettings.KEY_VOLUME_INDICATOR)
        hideUnless(config.hasAudio, GlyphSettings.KEY_ASSISTANT, GlyphSettings.KEY_MUSIC)
        hideUnless(config.hasChargingMeter, GlyphSettings.KEY_CHARGING_METER)
        hideUnless(config.hasProgress, GlyphSettings.KEY_PROGRESS)
    }

    override fun onResume() {
        super.onResume()
        settings.prefs.registerOnSharedPreferenceChangeListener(this)
        PRIMARY_SWITCHES.forEach { (key, default) ->
            findPreference<PrimarySwitchPreference>(key)?.isChecked =
                settings.prefs.getBoolean(key, default)
        }
        updateEnabled()
        findPreference<Preference>(GlyphSettings.KEY_BEDTIME)?.summary = bedtimeSummary()
    }

    override fun onPause() {
        super.onPause()
        settings.prefs.unregisterOnSharedPreferenceChangeListener(this)
        handler.removeCallbacks(clearPreview)
        manager.clear(config.lightBrightness)
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
        if (key == GlyphSettings.KEY_ENABLE) updateEnabled()
    }

    private fun updateEnabled() {
        val enabled = settings.isEnabled
        findPreference<TwoStatePreference>(GlyphSettings.KEY_ENABLE)?.isChecked = enabled
        // The switch of a PrimarySwitchPreference ignores its dependency.
        PRIMARY_SWITCHES.keys.forEach {
            findPreference<PrimarySwitchPreference>(it)?.setSwitchEnabled(enabled)
        }
        preview.update()
    }

    private fun showBrightness(value: Int) {
        handler.post { preview.update(animate = false) }
        manager.setBrightness(value)
        manager.setFrame(
            config.lightBrightness,
            IntArray(config.zoneCount) { GlyphManager.MAX_LEVEL },
        )
        handler.removeCallbacks(clearPreview)
        handler.postDelayed(clearPreview, PREVIEW_MS)
    }

    private fun hideUnless(supported: Boolean, vararg keys: String) {
        keys.forEach { findPreference<Preference>(it)?.isVisible = supported }
    }

    private fun bedtimeSummary(): String {
        val days = settings.bedtimeDays
        val dayText =
            if (days.size == 7) {
                getString(R.string.glyph_bedtime_every_day)
            } else {
                BedtimeSettingsFragment.formatDays(days)
            }
        return getString(
            R.string.glyph_bedtime_summary,
            BedtimeSettingsFragment.formatTime(requireContext(), settings.bedtimeStart),
            BedtimeSettingsFragment.formatTime(requireContext(), settings.bedtimeEnd),
            dayText,
        )
    }

    companion object {
        private const val KEY_PREVIEW = "glyph_preview"
        private const val KEY_ESSENTIAL = "glyph_essential"

        private val PRIMARY_SWITCHES =
            mapOf(
                GlyphSettings.KEY_FLIP to false,
                GlyphSettings.KEY_VOLUME_INDICATOR to true,
                GlyphSettings.KEY_ASSISTANT to true,
                GlyphSettings.KEY_CHARGING_METER to true,
                GlyphSettings.KEY_PROGRESS to false,
                GlyphSettings.KEY_MUSIC to false,
                GlyphSettings.KEY_BEDTIME to false,
            )

        private const val PREVIEW_MS = 1000L
    }
}
