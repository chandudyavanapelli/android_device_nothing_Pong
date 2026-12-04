/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!Process.myUserHandle().isSystem) {
            disableComponents(context)
            return
        }
        if (GlyphConfig(context).isSupported) {
            context.startService(Intent(context, GlyphService::class.java))
        }
    }

    // The lights are shared by all users, so only the system user drives them.
    private fun disableComponents(context: Context) {
        val pm = context.packageManager
        val flags =
            PackageManager.GET_ACTIVITIES or
                PackageManager.GET_SERVICES or
                PackageManager.GET_RECEIVERS or
                PackageManager.MATCH_DISABLED_COMPONENTS
        val info = pm.getPackageInfo(context.packageName, flags)
        val keep = setOf(javaClass.name, GlyphService::class.java.name)
        listOfNotNull(info.activities, info.services, info.receivers)
            .flatMap { it.asList() }
            .map { it.name }
            .filter { it !in keep }
            .forEach {
                pm.setComponentEnabledSetting(
                    ComponentName(context, it),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
    }
}
