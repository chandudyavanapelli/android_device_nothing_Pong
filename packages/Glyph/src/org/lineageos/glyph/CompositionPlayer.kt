/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.math.ceil

class CompositionPlayer(private val manager: GlyphManager, private val config: GlyphConfig) {
    private val handler = Handler(Looper.getMainLooper())
    private var composition: GlyphComposition? = null
    private var light = 0
    private var loop = false
    private var startTime = 0L

    private val tick =
        object : Runnable {
            override fun run() {
                val composition = composition ?: return
                val elapsed = SystemClock.uptimeMillis() - startTime
                if (!loop && elapsed >= composition.durationMs) {
                    stop()
                    return
                }
                manager.setFrame(light, composition.frameAt(elapsed % composition.durationMs))
                val frame = (elapsed / GlyphComposition.FRAME_MS).toInt()
                val next = ceil((frame + 1) * GlyphComposition.FRAME_MS).toLong()
                handler.postAtTime(this, startTime + next)
            }
        }

    fun start(light: Int, composition: GlyphComposition, loop: Boolean) {
        stop()
        this.composition = composition
        this.light = light
        this.loop = loop
        startTime = SystemClock.uptimeMillis() + config.compositionOffsetMs
        handler.postAtTime(tick, startTime)
    }

    fun stop() {
        if (composition == null) return
        composition = null
        handler.removeCallbacks(tick)
        manager.clear(light)
    }
}
