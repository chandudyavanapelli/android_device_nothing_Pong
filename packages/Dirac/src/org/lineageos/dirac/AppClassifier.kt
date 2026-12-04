/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.dirac

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import org.lineageos.dirac.DiracController.Mode

class AppClassifier(private val context: Context) {
    private val packageManager = context.packageManager
    private val appModes = mutableMapOf<String, Mode?>()
    private var handlerModes: Map<Mode, Set<String>>? = null

    private val packageReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                appModes.clear()
                handlerModes = null
            }
        }

    fun start() {
        context.registerReceiver(
            packageReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            },
        )
    }

    fun stop() {
        context.unregisterReceiver(packageReceiver)
    }

    fun appMode(packageName: String): Mode? =
        if (appModes.containsKey(packageName)) {
            appModes[packageName]
        } else {
            (categoryMode(packageName) ?: nameMode(packageName)).also { appModes[packageName] = it }
        }

    fun handlerMode(packageName: String): Mode? =
        (handlerModes ?: queryHandlers().also { handlerModes = it })
            .entries
            .firstOrNull { packageName in it.value }
            ?.key

    private fun categoryMode(packageName: String): Mode? {
        val category =
            try {
                packageManager.getApplicationInfo(packageName, 0).category
            } catch (e: PackageManager.NameNotFoundException) {
                return null
            }
        return when (category) {
            ApplicationInfo.CATEGORY_AUDIO -> Mode.MUSIC
            ApplicationInfo.CATEGORY_VIDEO -> Mode.MOVIE
            ApplicationInfo.CATEGORY_MAPS -> Mode.NAVIGATION
            ApplicationInfo.CATEGORY_GAME -> Mode.GAME
            else -> null
        }
    }

    private fun nameMode(packageName: String): Mode? =
        Mode.MUSIC.takeIf { MUSIC_NAMES.any { packageName.contains(it) } }

    private fun queryHandlers(): Map<Mode, Set<String>> =
        linkedMapOf(
            Mode.MOVIE to handlers(view(VIDEO_URI, "video/*")),
            Mode.MUSIC to handlers(app(Intent.CATEGORY_APP_MUSIC), view(AUDIO_URI, "audio/*")),
            Mode.NAVIGATION to
                handlers(app(Intent.CATEGORY_APP_MAPS), Intent(Intent.ACTION_VIEW, GEO_URI)),
        )

    private fun handlers(vararg intents: Intent): Set<String> =
        intents
            .flatMap { packageManager.queryIntentActivities(it, MATCH_ANY_ENCRYPTION_STATE) }
            .map { it.activityInfo.packageName }
            .toSet()

    private fun app(category: String) = Intent(Intent.ACTION_MAIN).addCategory(category)

    private fun view(uri: Uri, type: String) = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)

    companion object {
        private const val MATCH_ANY_ENCRYPTION_STATE =
            PackageManager.MATCH_DIRECT_BOOT_AWARE or PackageManager.MATCH_DIRECT_BOOT_UNAWARE

        private val MUSIC_NAMES = listOf("music", "mp3")

        private val VIDEO_URI = Uri.parse("content://media/external/video/media/1")
        private val AUDIO_URI = Uri.parse("content://media/external/audio/media/1")
        private val GEO_URI = Uri.parse("geo:0,0?q=0")
    }
}
