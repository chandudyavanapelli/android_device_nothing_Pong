/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import androidx.preference.PreferenceCategory
import androidx.preference.SwitchPreferenceCompat
import com.android.settingslib.widget.SettingsBasePreferenceFragment

abstract class AppSelectionFragment(private val xml: Int, private val packagesKey: String) :
    SettingsBasePreferenceFragment() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(xml, rootKey)
        val prefs = preferenceManager.sharedPreferences!!
        val category = findPreference<PreferenceCategory>(KEY_APPS)!!
        val pm = requireContext().packageManager

        pm.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                0,
            )
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .map { it to it.loadLabel(pm).toString() }
            .sortedBy { (_, label) -> label.lowercase() }
            .forEach { (app, label) ->
                category.addPreference(
                    SwitchPreferenceCompat(requireContext()).apply {
                        title = label
                        icon = app.loadIcon(pm)
                        isPersistent = false
                        isChecked = app.packageName in selected(prefs)
                        setOnPreferenceChangeListener { _, newValue ->
                            val packages = selected(prefs).toMutableSet()
                            if (newValue as Boolean) packages.add(app.packageName)
                            else packages.remove(app.packageName)
                            prefs.edit().putStringSet(packagesKey, packages).apply()
                            true
                        }
                    }
                )
            }
    }

    private fun selected(prefs: SharedPreferences) =
        prefs.getStringSet(packagesKey, null) ?: emptySet()

    companion object {
        private const val KEY_APPS = "apps"
    }
}

class EssentialSettingsFragment :
    AppSelectionFragment(R.xml.glyph_essential_settings, GlyphSettings.KEY_ESSENTIAL_PACKAGES)

class ProgressSettingsFragment :
    AppSelectionFragment(R.xml.glyph_progress_settings, GlyphSettings.KEY_PROGRESS_PACKAGES)
