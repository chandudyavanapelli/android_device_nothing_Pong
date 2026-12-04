/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class TorchTileService : TileService() {
    private lateinit var manager: GlyphManager
    private lateinit var config: GlyphConfig

    override fun onCreate() {
        super.onCreate()
        manager = GlyphManager.getInstance(this)
        config = GlyphConfig(this)
    }

    override fun onStartListening() {
        updateTile()
    }

    override fun onClick() {
        if (manager.isActive(config.lightTorch)) {
            manager.clear(config.lightTorch)
        } else {
            manager.setEffect(config.lightTorch)
        }
        updateTile()
    }

    private fun updateTile() {
        qsTile?.apply {
            state =
                if (manager.isActive(config.lightTorch)) Tile.STATE_ACTIVE
                else Tile.STATE_INACTIVE
            updateTile()
        }
    }
}
