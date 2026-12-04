/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import androidx.annotation.RawRes
import androidx.preference.PreferenceFragmentCompat
import com.android.settingslib.widget.IllustrationPreference

fun PreferenceFragmentCompat.bindGlyphAnimation(@RawRes animation: Int) {
    val preference = findPreference<IllustrationPreference>(KEY_ANIMATION) ?: return
    if (resources.openRawResource(animation).use { it.read() != -1 }) {
        preference.lottieAnimationResId = animation
        preference.contentDescription = preferenceScreen.title
    } else {
        preference.isVisible = false
    }
}

private const val KEY_ANIMATION = "glyph_animation"
