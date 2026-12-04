/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

class GlyphBrightness(
    context: Context,
    private val manager: GlyphManager,
    private val config: GlyphConfig,
    private val settings: GlyphSettings,
) : SensorEventListener {
    private val sensorManager = context.getSystemService(SensorManager::class.java)!!
    private val sensor =
        config.lightSensorType
            .takeIf { it.isNotEmpty() }
            ?.let { type ->
                sensorManager.getSensorList(Sensor.TYPE_ALL).find { it.stringType == type }
            }

    private var listening = false

    fun update(active: Boolean) {
        val auto = settings.isAutoBrightnessEnabled && sensor != null
        if (auto && active) {
            if (!listening) {
                listening =
                    sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            }
            return
        }
        stop()
        if (!auto) manager.setBrightness(settings.brightness)
    }

    fun stop() {
        if (!listening) return
        sensorManager.unregisterListener(this, sensor)
        listening = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        val lux = event.values[0]
        val index = config.autoBrightnessLux.indexOfLast { lux >= it }.coerceAtLeast(0)
        manager.setBrightness(config.autoBrightnessLevels[index])
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}
}
