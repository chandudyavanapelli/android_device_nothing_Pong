/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper

class ChargingMeter(
    private val context: Context,
    private val manager: GlyphManager,
    private val config: GlyphConfig,
) : SensorEventListener {
    private val sensorManager = context.getSystemService(SensorManager::class.java)!!
    private val handler = Handler(Looper.getMainLooper())
    private val sensor =
        config.chargingSensorType
            .takeIf { it.isNotEmpty() }
            ?.let { type ->
                sensorManager.getSensorList(Sensor.TYPE_ALL).find {
                    it.stringType == type && it.isWakeUpSensor
                }
            }

    private var started = false
    private var plugged = false
    private var level = 0
    private var listening = false

    private val clearMeter = Runnable { manager.clear(config.lightBattery) }
    private val rearmSensor = Runnable { registerSensor() }

    private val batteryReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / scale
                val nowPlugged =
                    (intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) and WIRED_PLUG_TYPES) != 0
                if (nowPlugged == plugged) return
                plugged = nowPlugged
                if (plugged) {
                    if (!isInitialStickyBroadcast) show()
                    registerSensor()
                } else {
                    unregisterSensor()
                    handler.removeCallbacks(rearmSensor)
                    handler.removeCallbacks(clearMeter)
                    manager.clear(config.lightBattery)
                }
            }
        }

    fun start() {
        if (started) return
        started = true
        context.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }

    fun stop() {
        if (!started) return
        started = false
        context.unregisterReceiver(batteryReceiver)
        unregisterSensor()
        handler.removeCallbacks(rearmSensor)
        handler.removeCallbacks(clearMeter)
        manager.clear(config.lightBattery)
        plugged = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.values[0] != 1f) return
        show()
        unregisterSensor()
        handler.postDelayed(rearmSensor, SENSOR_REARM_DELAY_MS)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}

    private fun show() {
        manager.setEffect(config.lightBattery, step(level), builtIn = true)
        manager.stayAwake(config.chargingDurationMs)
        handler.removeCallbacks(clearMeter)
        handler.postDelayed(clearMeter, config.chargingDurationMs)
    }

    private fun step(level: Int): Int {
        val steps = config.chargingSteps
        if (level >= 100) return steps
        return ((level - 1) * (steps - 1) / 100.0).toInt().coerceIn(0, steps - 2) + 1
    }

    private fun registerSensor() {
        if (listening || sensor == null) return
        listening = sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
    }

    private fun unregisterSensor() {
        if (!listening) return
        sensorManager.unregisterListener(this, sensor)
        listening = false
    }

    companion object {
        private const val SENSOR_REARM_DELAY_MS = 3000L
        private const val WIRED_PLUG_TYPES =
            BatteryManager.BATTERY_PLUGGED_AC or BatteryManager.BATTERY_PLUGGED_USB
    }
}
