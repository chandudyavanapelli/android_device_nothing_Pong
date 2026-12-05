/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.display

import android.app.Service
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.Display
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

class DisplayService : Service() {
    private lateinit var displayManager: DisplayManager
    private lateinit var lightSensorFeed: LightSensorFeed

    private var skipFrameMode: String? = null

    private val displayListener =
        object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {}

            override fun onDisplayRemoved(displayId: Int) {}

            override fun onDisplayChanged(displayId: Int) {
                if (displayId == Display.DEFAULT_DISPLAY) {
                    updateLightSensorFeed()
                    updateSkipFrameMode()
                }
            }
        }

    override fun onCreate() {
        displayManager = getSystemService(DisplayManager::class.java)!!
        lightSensorFeed = LightSensorFeed(this)
        lightSensorFeed.start()
        displayManager.registerDisplayListener(
            displayListener,
            Handler(Looper.getMainLooper()),
            DisplayManager.EVENT_TYPE_DISPLAY_BRIGHTNESS or
                DisplayManager.EVENT_TYPE_DISPLAY_REFRESH_RATE or
                DisplayManager.EVENT_TYPE_DISPLAY_STATE,
        )
        updateLightSensorFeed()
        updateSkipFrameMode()
    }

    override fun onDestroy() {
        displayManager.unregisterDisplayListener(displayListener)
        lightSensorFeed.stop()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun updateLightSensorFeed() {
        val display = displayManager.getDisplay(Display.DEFAULT_DISPLAY) ?: return
        lightSensorFeed.setScreenOn(display.state == Display.STATE_ON)
    }

    private fun updateSkipFrameMode() {
        val display = displayManager.getDisplay(Display.DEFAULT_DISPLAY) ?: return

        // The panel forgets the mode when it powers off, so start over from the default.
        if (display.state != Display.STATE_ON) {
            setSkipFrameMode(SKIP_FRAME_MODE_DISABLED)
            return
        }

        // The panel only skips frames at 120 Hz.
        if (display.refreshRate.roundToInt() != 120) {
            return
        }

        val brightness = display.brightnessInfo?.brightness ?: return
        setSkipFrameMode(
            when {
                brightness <= DIMMING_10HZ_MIN_BRIGHTNESS -> SKIP_FRAME_MODE_DISABLED
                brightness <= DIMMING_1HZ_MIN_BRIGHTNESS -> SKIP_FRAME_MODE_DIMMING_10HZ
                else -> SKIP_FRAME_MODE_DIMMING_1HZ
            }
        )
    }

    private fun setSkipFrameMode(mode: String) {
        if (mode != skipFrameMode) {
            try {
                File(SKIP_FRAME_MODE_PATH).writeText(mode)
                skipFrameMode = mode
            } catch (e: IOException) {
                Log.e(TAG, "Failed to set skip frame mode to $mode", e)
            }
        }
    }

    companion object {
        private const val TAG = "DisplayService"

        private const val SKIP_FRAME_MODE_PATH = "/sys/panel_feature/skip_frame_mode"

        private const val SKIP_FRAME_MODE_DIMMING_10HZ = "1"
        private const val SKIP_FRAME_MODE_DIMMING_1HZ = "2"
        private const val SKIP_FRAME_MODE_DISABLED = "16"

        // Stock thresholds
        private const val DIMMING_10HZ_MIN_BRIGHTNESS = 0.39f
        private const val DIMMING_1HZ_MIN_BRIGHTNESS = 0.68f
    }
}
