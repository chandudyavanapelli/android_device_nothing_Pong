/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.display

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.RemoteException
import android.os.ServiceManager
import android.provider.Settings
import android.util.Log
import java.io.File
import java.io.IOException
import vendor.noth.hardware.sensor.sensor_extension.ISensorExtension

class LightSensorFeed(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())

    private val sensorExtension by lazy {
        ISensorExtension.Stub.asInterface(
            ServiceManager.waitForDeclaredService("${ISensorExtension.DESCRIPTOR}/default")
        )
    }

    private var screenOn = false
    private var backlight = -1

    private val settingsObserver =
        object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                updatePolling()
            }
        }

    private val pollBacklight =
        object : Runnable {
            override fun run() {
                val level =
                    try {
                        File(BACKLIGHT_PATH).readText().trim().toInt()
                    } catch (e: IOException) {
                        Log.e(TAG, "Failed to read backlight, stopping", e)
                        return
                    }
                if (level != backlight) {
                    backlight = level
                    send(CMD_BACKLIGHT, level)
                }
                handler.postDelayed(this, BACKLIGHT_POLL_INTERVAL_MS)
            }
        }

    fun start() {
        context.contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE),
            false,
            settingsObserver,
        )
    }

    fun stop() {
        context.contentResolver.unregisterContentObserver(settingsObserver)
        handler.removeCallbacks(pollBacklight)
    }

    fun setScreenOn(on: Boolean) {
        if (on != screenOn) {
            screenOn = on
            send(CMD_SCREEN_STATE, if (on) 1 else 0)
            updatePolling()
        }
    }

    private fun updatePolling() {
        handler.removeCallbacks(pollBacklight)
        val autoBrightness =
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            ) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        if (screenOn && autoBrightness) {
            backlight = -1
            handler.post(pollBacklight)
        }
    }

    private fun send(cmd: Int, value: Int) {
        val data = IntArray(DATA_SIZE)
        data[0] = cmd
        data[1] = value
        try {
            sensorExtension?.execSyncIntInt(SENSOR_LIGHT, OP_SET, 0, data)
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to send $cmd", e)
        }
    }

    companion object {
        private const val TAG = "LightSensorFeed"

        private const val BACKLIGHT_PATH = "/sys/class/backlight/panel0-backlight/brightness"
        private const val BACKLIGHT_POLL_INTERVAL_MS = 100L

        private const val SENSOR_LIGHT = 5
        private const val OP_SET = 1
        private const val DATA_SIZE = 15
        private const val CMD_BACKLIGHT = 0x11171
        private const val CMD_SCREEN_STATE = 0x11174
    }
}
