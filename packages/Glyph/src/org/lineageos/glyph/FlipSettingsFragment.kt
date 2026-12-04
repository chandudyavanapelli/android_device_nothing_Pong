/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.os.Bundle
import com.android.settingslib.widget.SettingsBasePreferenceFragment

class FlipSettingsFragment : SettingsBasePreferenceFragment() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.glyph_flip_settings, rootKey)
        bindGlyphAnimation(R.raw.nt_glyph_flip_to_glyph)
    }
}
