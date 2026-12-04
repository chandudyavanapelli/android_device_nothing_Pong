/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.Context
import android.database.ContentObserver
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

class CompositionStore(private val context: Context, private val config: GlyphConfig) {
    private val executor = Executors.newSingleThreadExecutor()
    private val entries = ConcurrentHashMap<Int, Entry>()

    private class Entry(val uri: Uri, val composition: GlyphComposition?)

    private val observer =
        object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                refresh()
            }
        }

    fun start() {
        SETTINGS.values.forEach {
            context.contentResolver.registerContentObserver(
                Settings.System.getUriFor(it),
                false,
                observer,
            )
        }
        refresh()
    }

    fun stop() {
        context.contentResolver.unregisterContentObserver(observer)
    }

    fun get(type: Int): GlyphComposition? {
        val entry = entries[type]
        if (entry == null) refresh()
        return entry?.composition
    }

    private fun refresh() {
        SETTINGS.keys.forEach { type ->
            val uri = RingtoneManager.getActualDefaultRingtoneUri(context, type)
            if (entries[type]?.uri == uri) return@forEach
            entries.remove(type)
            if (uri != null) executor.execute { load(type, uri) }
        }
    }

    private fun load(type: Int, uri: Uri) {
        try {
            entries[type] = Entry(uri, GlyphComposition.load(context, uri, config))
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to read $uri", e)
        }
    }

    companion object {
        private const val TAG = "CompositionStore"

        private val SETTINGS =
            mapOf(
                RingtoneManager.TYPE_RINGTONE to Settings.System.RINGTONE,
                RingtoneManager.TYPE_NOTIFICATION to Settings.System.NOTIFICATION_SOUND,
            )
    }
}
