/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import java.io.IOException

class ReverseChargingGlyph(private val manager: GlyphManager, private val config: GlyphConfig) {
    private val handler = Handler(Looper.getMainLooper())
    private val statusFile = File(config.reverseChargingStatusPath)
    private var charging = false
    private var shown = false

    private val clearLight = Runnable {
        if (shown) manager.clear(config.lightReverseCharging)
        shown = false
    }

    private val poll =
        object : Runnable {
            override fun run() {
                val nowCharging =
                    readStatus()
                        ?: run {
                            stop()
                            return
                        }
                if (nowCharging && !charging && (shown || !isLightBusy())) {
                    manager.setEffect(config.lightReverseCharging, builtIn = true)
                    shown = true
                    handler.removeCallbacks(clearLight)
                    handler.postDelayed(clearLight, EFFECT_MS)
                }
                charging = nowCharging
                handler.postDelayed(this, POLL_MS)
            }
        }

    fun start() {
        if (handler.hasCallbacks(poll)) return
        charging = false
        handler.post(poll)
    }

    fun stop() {
        handler.removeCallbacks(poll)
        handler.removeCallbacks(clearLight)
        clearLight.run()
    }

    private fun isLightBusy() = manager.isActive(config.lightReverseCharging)

    private fun readStatus(): Boolean? =
        try {
            statusFile.readText().trim().removePrefix("0x").toInt(16) == 1
        } catch (e: IOException) {
            Log.e(TAG, "Failed to read ${statusFile.path}", e)
            null
        } catch (e: NumberFormatException) {
            Log.e(TAG, "Unexpected status in ${statusFile.path}", e)
            null
        }

    companion object {
        private const val TAG = "ReverseChargingGlyph"
        private const val POLL_MS = 500L
        private const val EFFECT_MS = 500L
    }
}
