/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class GlyphTileService : TileService() {
    private lateinit var settings: GlyphSettings

    override fun onCreate() {
        super.onCreate()
        settings = GlyphSettings(this)
    }

    override fun onStartListening() {
        updateTile()
    }

    override fun onClick() {
        settings.prefs.edit().putBoolean(GlyphSettings.KEY_ENABLE, !settings.isEnabled).apply()
        updateTile()
    }

    private fun updateTile() {
        qsTile?.apply {
            state = if (settings.isEnabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }
}
