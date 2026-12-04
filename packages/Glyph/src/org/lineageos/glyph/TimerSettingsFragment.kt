/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.os.Bundle
import androidx.preference.ListPreference
import com.android.settingslib.widget.SettingsBasePreferenceFragment

class TimerSettingsFragment : SettingsBasePreferenceFragment() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.glyph_timer_settings, rootKey)
        bindGlyphAnimation(R.raw.nt_glyph_timer)

        findPreference<ListPreference>(GlyphSettings.KEY_TIMER_DURATION)!!.apply {
            entries =
                entryValues
                    .map {
                        getString(
                            R.string.glyph_timer_duration_minutes,
                            it.toString().toLong() / MINUTE_MS,
                        )
                    }
                    .toTypedArray()
        }
    }

    companion object {
        private const val MINUTE_MS = 60 * 1000L
    }
}
