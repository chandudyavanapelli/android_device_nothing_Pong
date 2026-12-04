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
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import kotlin.math.roundToInt

class FlipToGlyph(
    context: Context,
    private val manager: GlyphManager,
    private val config: GlyphConfig,
    private val settings: GlyphSettings,
) : SensorEventListener {
    private val audioManager = context.getSystemService(AudioManager::class.java)!!
    private val sensorManager = context.getSystemService(SensorManager::class.java)!!
    private val vibrator = context.getSystemService(Vibrator::class.java)!!
    private val handler = Handler(Looper.getMainLooper())
    private val sensor =
        sensorManager.getSensorList(Sensor.TYPE_ALL).find {
            it.stringType == config.flipSensorType && it.isWakeUpSensor
        }

    private var listening = false
    private var faceDown = false
    private var savedRingerMode: Int? = null
    private var appliedRingerMode: Int? = null

    private val clearEffect = Runnable { manager.clear(config.lightFlip) }

    fun start() {
        if (listening || sensor == null) return
        listening = sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
    }

    fun stop() {
        if (!listening) return
        sensorManager.unregisterListener(this, sensor)
        listening = false
        if (faceDown) onFaceUp()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val down = event.values[0].roundToInt() == config.flipSensorFaceDownValue
        if (down == faceDown) return
        if (down) onFaceDown() else onFaceUp()
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}

    private fun onFaceDown() {
        faceDown = true
        val mode = settings.flipRingerMode
        if (audioManager.ringerModeInternal == AudioManager.RINGER_MODE_NORMAL) {
            try {
                audioManager.ringerModeInternal = mode
                savedRingerMode = AudioManager.RINGER_MODE_NORMAL
                appliedRingerMode = mode
            } catch (e: SecurityException) {
                Log.e(TAG, "Not allowed to change the ringer mode", e)
            }
        }
        vibrator.vibrate(VibrationEffect.get(VibrationEffect.EFFECT_HEAVY_CLICK))
        manager.setEffect(config.lightFlip)
        handler.removeCallbacks(clearEffect)
        handler.postDelayed(clearEffect, config.flipEffectDurationMs)
        manager.stayAwake(config.flipEffectDurationMs)
    }

    private fun onFaceUp() {
        faceDown = false
        val saved = savedRingerMode
        if (saved != null && audioManager.ringerModeInternal == appliedRingerMode) {
            try {
                audioManager.ringerModeInternal = saved
            } catch (e: SecurityException) {
                Log.e(TAG, "Not allowed to change the ringer mode", e)
            }
        }
        savedRingerMode = null
        appliedRingerMode = null
    }

    companion object {
        private const val TAG = "FlipToGlyph"
    }
}
