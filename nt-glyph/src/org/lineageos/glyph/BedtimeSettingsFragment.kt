/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.app.TimePickerDialog
import android.os.Bundle
import android.text.format.DateFormat
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import java.text.DateFormatSymbols
import java.util.Calendar

class BedtimeSettingsFragment : SettingsBasePreferenceFragment() {
    private lateinit var settings: GlyphSettings

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.glyph_bedtime_settings, rootKey)
        settings = GlyphSettings(requireContext())

        setUpTime(GlyphSettings.KEY_BEDTIME_START) { settings.bedtimeStart }
        setUpTime(GlyphSettings.KEY_BEDTIME_END) { settings.bedtimeEnd }

        val firstDay = Calendar.getInstance().firstDayOfWeek
        val days = (0 until 7).map { (firstDay - 1 + it) % 7 + 1 }
        val names = DateFormatSymbols.getInstance().weekdays
        findPreference<MultiSelectListPreference>(GlyphSettings.KEY_BEDTIME_DAYS)!!.apply {
            entries = days.map { names[it] }.toTypedArray()
            entryValues = days.map { it.toString() }.toTypedArray()
            if (!sharedPreferences!!.contains(key)) values = settings.bedtimeDays
            summaryProvider =
                Preference.SummaryProvider<MultiSelectListPreference> { pref ->
                    days
                        .filter { it.toString() in pref.values }
                        .joinToString { DateFormatSymbols.getInstance().shortWeekdays[it] }
                }
        }
    }

    private fun setUpTime(key: String, current: () -> Int) {
        val pref = findPreference<Preference>(key)!!
        pref.summary = format(current())
        pref.setOnPreferenceClickListener {
            val minutes = current()
            TimePickerDialog(
                    requireContext(),
                    { _, hour, minute ->
                        val value = hour * 60 + minute
                        settings.prefs.edit().putInt(key, value).apply()
                        pref.summary = format(value)
                    },
                    minutes / 60,
                    minutes % 60,
                    DateFormat.is24HourFormat(requireContext()),
                )
                .show()
            true
        }
    }

    private fun format(minutes: Int): String {
        val calendar = Calendar.getInstance()
        calendar.set(Calendar.HOUR_OF_DAY, minutes / 60)
        calendar.set(Calendar.MINUTE, minutes % 60)
        return DateFormat.getTimeFormat(requireContext()).format(calendar.time)
    }
}
