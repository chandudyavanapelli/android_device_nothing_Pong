/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.os.Bundle
import com.android.settingslib.widget.SettingsBasePreferenceFragment

abstract class AnimationSettingsFragment(private val xml: Int, private val animation: Int) :
    SettingsBasePreferenceFragment() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(xml, rootKey)
        bindGlyphAnimation(animation)
    }
}

class VolumeIndicatorSettingsFragment :
    AnimationSettingsFragment(
        R.xml.glyph_volume_indicator_settings,
        R.raw.nt_glyph_volume_indicator,
    )

class AssistantSettingsFragment :
    AnimationSettingsFragment(R.xml.glyph_assistant_settings, R.raw.nt_glyph_google_assistant)

class ChargingMeterSettingsFragment :
    AnimationSettingsFragment(R.xml.glyph_charging_meter_settings, R.raw.nt_glyph_charging_meter)

class MusicSettingsFragment :
    AnimationSettingsFragment(R.xml.glyph_music_settings, R.raw.nt_glyph_music_visualisation)
