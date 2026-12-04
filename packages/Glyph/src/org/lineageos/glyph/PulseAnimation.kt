/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.math.PI
import kotlin.math.sin

class PulseAnimation(
    private val manager: GlyphManager,
    private val config: GlyphConfig,
    private val light: Int,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var startTime = 0L
    private var endTime = 0L

    private val tick =
        object : Runnable {
            override fun run() {
                val now = SystemClock.uptimeMillis()
                if (now >= endTime) {
                    stop()
                    return
                }
                val phase = ((now - startTime) % PERIOD_MS).toDouble() / PERIOD_MS
                val level = (sin(2 * PI * phase - PI / 2) + 1) / 2
                manager.setFrame(light, IntArray(config.zoneCount) { (level * MAX_LEVEL).toInt() })
                handler.postDelayed(this, FRAME_MS)
            }
        }

    val isRunning
        get() = handler.hasCallbacks(tick)

    fun start(pulses: Int) {
        handler.removeCallbacks(tick)
        startTime = SystemClock.uptimeMillis()
        endTime = if (pulses > 0) startTime + pulses * PERIOD_MS else Long.MAX_VALUE
        tick.run()
    }

    fun stop() {
        handler.removeCallbacks(tick)
        manager.clear(light)
    }

    companion object {
        private const val PERIOD_MS = 1000L
        private const val FRAME_MS = 33L
        private const val MAX_LEVEL = 4095
    }
}
