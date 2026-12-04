/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.math.roundToInt

class AssistantAnimation(private val manager: GlyphManager, private val config: GlyphConfig) {
    private val handler = Handler(Looper.getMainLooper())
    private var startTime = 0L
    private var running = false

    private val tick =
        object : Runnable {
            override fun run() {
                show(levelAt((SystemClock.uptimeMillis() - startTime) % LOOP_MS))
                handler.postDelayed(this, FRAME_MS)
            }
        }

    fun start() {
        if (running) return
        running = true
        startTime = SystemClock.uptimeMillis()
        tick.run()
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(tick)
        manager.clear(config.lightAssistant)
    }

    fun show(level: Float) {
        val frame = IntArray(config.zoneCount)
        val zones = config.assistantZones
        if (zones.isEmpty()) {
            frame.fill((level * GlyphManager.MAX_LEVEL).roundToInt())
        } else {
            val lit = level * zones.size
            zones.forEachIndexed { i, zone ->
                frame[zone] = ((lit - i).coerceIn(0f, 1f) * GlyphManager.MAX_LEVEL).roundToInt()
            }
            config.assistantIndicatorZones.forEach { frame[it] = GlyphManager.MAX_LEVEL }
        }
        manager.setFrame(config.lightAssistant, frame)
    }

    // Follow the level keyframes of the stock animation, eased in and out.
    private fun levelAt(timeMs: Long): Float {
        val frame = timeMs * FRAME_RATE / 1000f
        val i = KEY_FRAMES.indexOfLast { it <= frame }.coerceAtMost(KEY_FRAMES.size - 2)
        val progress = (frame - KEY_FRAMES[i]) / (KEY_FRAMES[i + 1] - KEY_FRAMES[i])
        val eased = progress * progress * (3 - 2 * progress)
        return KEY_LEVELS[i] + (KEY_LEVELS[i + 1] - KEY_LEVELS[i]) * eased
    }

    companion object {
        private const val FRAME_MS = 16L
        private const val FRAME_RATE = 60
        private val KEY_FRAMES = floatArrayOf(0f, 7f, 47f, 56f, 107f, 115f, 158f, 166f, 210f)
        private val KEY_LEVELS =
            floatArrayOf(0.14f, 0.77f, 0.47f, 0.77f, 0.14f, 0.48f, 0.37f, 0.78f, 0.14f)
        private val LOOP_MS = (KEY_FRAMES.last() * 1000 / FRAME_RATE).toLong()
    }
}
