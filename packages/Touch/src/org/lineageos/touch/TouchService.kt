/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.touch

import android.app.Service
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.Surface
import java.io.File
import java.io.IOException

class TouchService : Service() {
    private lateinit var displayManager: DisplayManager

    private var edgeMode: String? = null

    private val displayListener =
        object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {}

            override fun onDisplayRemoved(displayId: Int) {}

            override fun onDisplayChanged(displayId: Int) {
                if (displayId == Display.DEFAULT_DISPLAY) {
                    updateEdgeMode()
                }
            }
        }

    override fun onCreate() {
        displayManager = getSystemService(DisplayManager::class.java)!!
        displayManager.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        updateEdgeMode()
    }

    override fun onDestroy() {
        displayManager.unregisterDisplayListener(displayListener)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun updateEdgeMode() {
        // The touch firmware takes the side of the USB port in landscape.
        val mode =
            when (displayManager.getDisplay(Display.DEFAULT_DISPLAY)?.rotation) {
                Surface.ROTATION_90 -> EDGE_MODE_USB_RIGHT
                Surface.ROTATION_270 -> EDGE_MODE_USB_LEFT
                else -> EDGE_MODE_PORTRAIT
            }
        if (mode != edgeMode) {
            try {
                File(EDGE_MODE_PATH).writeText(mode)
                edgeMode = mode
            } catch (e: IOException) {
                Log.e(TAG, "Failed to set edge mode to $mode", e)
            }
        }
    }

    companion object {
        private const val TAG = "TouchService"

        private const val EDGE_MODE_PATH = "/sys/devices/platform/goodix_ts.0/edge_mode"

        private const val EDGE_MODE_PORTRAIT = "0"
        private const val EDGE_MODE_USB_LEFT = "2"
        private const val EDGE_MODE_USB_RIGHT = "3"
    }
}
