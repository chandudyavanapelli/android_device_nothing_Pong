/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.preference.Preference
import androidx.preference.TwoStatePreference
import com.android.settingslib.PrimarySwitchPreference
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import com.android.settingslib.widget.SliderPreference
import java.text.DateFormatSymbols
import java.util.Calendar

class GlyphSettingsFragment :
    SettingsBasePreferenceFragment(), SharedPreferences.OnSharedPreferenceChangeListener {
    private lateinit var config: GlyphConfig
    private lateinit var settings: GlyphSettings
    private lateinit var manager: GlyphManager
    private lateinit var preview: GlyphPreviewPreference
    private lateinit var brightness: SliderPreference

    private val handler = Handler(Looper.getMainLooper())
    private val clearPreview = Runnable { manager.clear(config.lightBrightness) }

    private var pickerType = RingtoneManager.TYPE_RINGTONE
    private val ringtonePicker =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
            val uri =
                result.data?.getParcelableExtra(
                    RingtoneManager.EXTRA_RINGTONE_PICKED_URI,
                    Uri::class.java,
                )
            RingtoneManager.setActualDefaultRingtoneUri(requireContext(), pickerType, uri)
            updateSounds()
        }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.glyph_settings, rootKey)
        config = GlyphConfig(requireContext())
        settings = GlyphSettings(requireContext())
        manager = GlyphManager.getInstance(requireContext())

        preview = findPreference(KEY_PREVIEW)!!

        brightness = findPreference(GlyphSettings.KEY_BRIGHTNESS)!!
        brightness.min = config.brightnessMin
        brightness.max = config.brightnessMax
        brightness.value = settings.brightness.coerceIn(config.brightnessMin, config.brightnessMax)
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

        soundPreference(KEY_RINGTONE, RingtoneManager.TYPE_RINGTONE)
        soundPreference(KEY_NOTIFICATION_SOUND, RingtoneManager.TYPE_NOTIFICATION)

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
        PRIMARY_SWITCHES.forEach { key ->
            findPreference<PrimarySwitchPreference>(key)?.isChecked =
                settings.prefs.getBoolean(key, false)
        }
        updateEnabled()
        findPreference<Preference>(GlyphSettings.KEY_BEDTIME)?.summary = bedtimeSummary()
        updateSounds()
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
        PRIMARY_SWITCHES.forEach {
            findPreference<PrimarySwitchPreference>(it)?.setSwitchEnabled(enabled)
        }
        preview.update()
    }

    private fun showBrightness(value: Int) {
        handler.post { preview.update() }
        manager.setBrightness(value)
        manager.setFrame(config.lightBrightness, IntArray(config.zoneCount) { MAX_LEVEL })
        handler.removeCallbacks(clearPreview)
        handler.postDelayed(clearPreview, PREVIEW_MS)
    }

    private fun hideUnless(supported: Boolean, vararg keys: String) {
        keys.forEach { findPreference<Preference>(it)?.isVisible = supported }
    }

    private fun soundPreference(key: String, type: Int) {
        findPreference<Preference>(key)!!.setOnPreferenceClickListener {
            pickerType = type
            ringtonePicker.launch(
                Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, type)
                    .putExtra(
                        RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                        RingtoneManager.getActualDefaultRingtoneUri(requireContext(), type),
                    )
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            )
            true
        }
    }

    private fun updateSounds() {
        findPreference<Preference>(KEY_RINGTONE)?.summary =
            soundTitle(RingtoneManager.TYPE_RINGTONE)
        findPreference<Preference>(KEY_NOTIFICATION_SOUND)?.summary =
            soundTitle(RingtoneManager.TYPE_NOTIFICATION)
    }

    private fun soundTitle(type: Int): CharSequence? {
        val context = requireContext()
        val uri = RingtoneManager.getActualDefaultRingtoneUri(context, type) ?: return null
        return Ringtone.getTitle(context, uri, false, true)
    }

    private fun bedtimeSummary(): String {
        val days = settings.bedtimeDays
        val dayText =
            if (days.size == 7) {
                getString(R.string.glyph_bedtime_every_day)
            } else {
                val firstDay = Calendar.getInstance().firstDayOfWeek
                val names = DateFormatSymbols.getInstance().shortWeekdays
                (0 until 7)
                    .map { (firstDay - 1 + it) % 7 + 1 }
                    .filter { it.toString() in days }
                    .joinToString { names[it] }
            }
        return getString(
            R.string.glyph_bedtime_summary,
            formatTime(settings.bedtimeStart),
            formatTime(settings.bedtimeEnd),
            dayText,
        )
    }

    private fun formatTime(minutes: Int): String {
        val calendar = Calendar.getInstance()
        calendar.set(Calendar.HOUR_OF_DAY, minutes / 60)
        calendar.set(Calendar.MINUTE, minutes % 60)
        return DateFormat.getTimeFormat(requireContext()).format(calendar.time)
    }

    companion object {
        private const val KEY_PREVIEW = "glyph_preview"
        private const val KEY_RINGTONE = "glyph_ringtone"
        private const val KEY_NOTIFICATION_SOUND = "glyph_notification_sound"
        private const val KEY_ESSENTIAL = "glyph_essential"

        private val PRIMARY_SWITCHES =
            listOf(GlyphSettings.KEY_FLIP, GlyphSettings.KEY_PROGRESS, GlyphSettings.KEY_BEDTIME)

        private const val PREVIEW_MS = 1000L
        private const val MAX_LEVEL = 4095
    }
}
