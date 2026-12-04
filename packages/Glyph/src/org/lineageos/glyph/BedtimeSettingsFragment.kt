/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.Context
import android.os.Bundle
import android.text.format.DateFormat
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import java.text.DateFormatSymbols
import java.util.Calendar

class BedtimeSettingsFragment : SettingsBasePreferenceFragment() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.glyph_bedtime_settings, rootKey)
    }

    companion object {
        fun formatTime(context: Context, minutes: Int): String {
            val calendar = Calendar.getInstance()
            calendar.set(Calendar.HOUR_OF_DAY, minutes / 60)
            calendar.set(Calendar.MINUTE, minutes % 60)
            return DateFormat.getTimeFormat(context).format(calendar.time)
        }

        fun formatDays(days: Set<String>): String {
            val names = DateFormatSymbols.getInstance().shortWeekdays
            return weekDays().filter { it.toString() in days }.joinToString { names[it] }
        }

        fun weekDays(): List<Int> {
            val firstDay = Calendar.getInstance().firstDayOfWeek
            return (0 until 7).map { (firstDay - 1 + it) % 7 + 1 }
        }
    }
}
