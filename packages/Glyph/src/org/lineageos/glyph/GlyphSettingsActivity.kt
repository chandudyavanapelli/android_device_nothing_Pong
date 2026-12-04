/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.Intent
import android.os.Bundle
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity
import com.android.settingslib.collapsingtoolbar.R

class GlyphSettingsActivity :
    CollapsingToolbarBaseActivity(), PreferenceFragmentCompat.OnPreferenceStartFragmentCallback {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportFragmentManager.registerFragmentLifecycleCallbacks(
            object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentResumed(fm: FragmentManager, f: Fragment) {
                    if (f is PreferenceFragmentCompat) title = f.preferenceScreen?.title
                }
            },
            false,
        )
        if (savedInstanceState == null) {
            val fragment =
                intent.getStringExtra(EXTRA_FRAGMENT)?.let {
                    supportFragmentManager.fragmentFactory.instantiate(classLoader, it)
                } ?: GlyphSettingsFragment()
            supportFragmentManager.beginTransaction().replace(R.id.content_frame, fragment).commit()
        }
    }

    override fun onPreferenceStartFragment(
        caller: PreferenceFragmentCompat,
        pref: Preference,
    ): Boolean {
        startActivity(
            Intent(this, GlyphSettingsActivity::class.java).putExtra(EXTRA_FRAGMENT, pref.fragment),
        )
        return true
    }

    companion object {
        private const val EXTRA_FRAGMENT = "fragment"
    }
}
