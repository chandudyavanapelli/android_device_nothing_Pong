/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.Intent
import android.content.SharedPreferences
import android.graphics.drawable.Drawable
import android.os.Bundle
import androidx.annotation.RawRes
import androidx.preference.PreferenceCategory
import androidx.preference.SwitchPreferenceCompat
import com.android.settingslib.widget.SettingsBasePreferenceFragment

abstract class AppSelectionFragment(
    private val xml: Int,
    private val packagesKey: String,
    @RawRes private val animation: Int,
) : SettingsBasePreferenceFragment() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(xml, rootKey)
        bindGlyphAnimation(animation)
        val context = requireContext().applicationContext
        Thread {
            val pm = context.packageManager
            val apps =
                pm.queryIntentActivities(
                        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                        0,
                    )
                    .map { it.activityInfo.applicationInfo }
                    .distinctBy { it.packageName }
                    .map { App(it.packageName, it.loadLabel(pm).toString(), it.loadIcon(pm)) }
                    .sortedBy { it.label.lowercase() }
            activity?.runOnUiThread { if (isAdded) addApps(apps) }
        }
            .start()
    }

    private fun addApps(apps: List<App>) {
        val prefs = preferenceManager.sharedPreferences!!
        val category = findPreference<PreferenceCategory>(KEY_APPS)!!
        apps.forEach { app ->
            category.addPreference(
                SwitchPreferenceCompat(requireContext()).apply {
                    title = app.label
                    icon = app.icon
                    isPersistent = false
                    isChecked = app.packageName in selected(prefs)
                    setOnPreferenceChangeListener { _, newValue ->
                        val packages = selected(prefs).toMutableSet()
                        if (newValue as Boolean) packages.add(app.packageName)
                        else packages.remove(app.packageName)
                        prefs.edit().putStringSet(packagesKey, packages).apply()
                        true
                    }
                },
            )
        }
    }

    private fun selected(prefs: SharedPreferences) =
        prefs.getStringSet(packagesKey, null) ?: emptySet()

    private data class App(val packageName: String, val label: String, val icon: Drawable)

    companion object {
        private const val KEY_APPS = "apps"
    }
}

class EssentialSettingsFragment :
    AppSelectionFragment(
        R.xml.glyph_essential_settings,
        GlyphSettings.KEY_ESSENTIAL_PACKAGES,
        R.raw.nt_glyph_essential,
    )

class ProgressSettingsFragment :
    AppSelectionFragment(
        R.xml.glyph_progress_settings,
        GlyphSettings.KEY_PROGRESS_PACKAGES,
        R.raw.nt_glyph_progress,
    )
