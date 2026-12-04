/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.text.format.DateUtils

class GlyphTimerTileService : TileService() {
    private lateinit var timer: GlyphTimer
    private lateinit var settings: GlyphSettings

    override fun onCreate() {
        super.onCreate()
        timer = GlyphTimer.getInstance(this)
        settings = GlyphSettings(this)
    }

    override fun onStartListening() {
        updateTile()
    }

    override fun onClick() {
        if (timer.state == GlyphTimer.State.IDLE) {
            timer.start(settings.timerDurationMs)
        } else {
            timer.stop()
        }
        updateTile()
    }

    private fun updateTile() {
        qsTile?.apply {
            if (timer.state == GlyphTimer.State.IDLE) {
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
