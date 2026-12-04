/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.SharedPreferences
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.text.format.DateUtils

class GlyphTimerTileService : TileService() {
    private lateinit var timer: GlyphTimer
    private lateinit var settings: GlyphSettings

    private val enableListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == GlyphSettings.KEY_ENABLE) updateTile()
    }

    override fun onCreate() {
        super.onCreate()
        timer = GlyphTimer.getInstance(this)
        settings = GlyphSettings(this)
    }

    override fun onStartListening() {
        settings.prefs.registerOnSharedPreferenceChangeListener(enableListener)
        updateTile()
    }

    override fun onStopListening() {
        settings.prefs.unregisterOnSharedPreferenceChangeListener(enableListener)
    }

    override fun onClick() {
        if (!settings.isEnabled) return
        if (timer.state == GlyphTimer.State.IDLE) {
            timer.start(settings.timerDurationMs)
        } else {
            timer.stop()
        }
        updateTile()
    }

    private fun updateTile() {
        qsTile?.apply {
            if (!settings.isEnabled) {
                state = Tile.STATE_UNAVAILABLE
                subtitle = null
            } else if (timer.state == GlyphTimer.State.IDLE) {
                state = Tile.STATE_INACTIVE
                subtitle = DateUtils.formatElapsedTime(settings.timerDurationMs / 1000)
            } else {
                state = Tile.STATE_ACTIVE
                subtitle = null
            }
            updateTile()
        }
    }
}
