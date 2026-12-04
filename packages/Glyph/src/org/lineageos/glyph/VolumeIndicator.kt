/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.math.roundToInt

class VolumeIndicator(
    private val context: Context,
    private val manager: GlyphManager,
    private val config: GlyphConfig,
) {
    private val audioManager = context.getSystemService(AudioManager::class.java)!!
    private val handler = Handler(Looper.getMainLooper())
    private val zones = IntArray(config.volumeZoneCount)

    private var started = false
    private var litZones = 0
    private var hideTime = 0L

    private val tick =
        object : Runnable {
            override fun run() {
                val fading = SystemClock.uptimeMillis() >= hideTime
                var changed = false
                for (i in zones.indices) {
                    val target = if (!fading && i < litZones) GlyphManager.MAX_LEVEL else 0
                    val value =
                        when {
                            zones[i] < target ->
                                minOf(
                                    target,
                                    zones[i] +
                                        maxOf(1, (GlyphManager.MAX_LEVEL - zones[i]) / STEPS),
                                )
                            zones[i] > target -> maxOf(target, zones[i] - FADE_STEP)
                            else -> zones[i]
                        }
                    changed = changed || value != zones[i]
                    zones[i] = value
                }
                if (fading && zones.all { it == 0 }) {
                    manager.clear(config.lightVolume)
                    return
                }
                if (changed) manager.setFrame(config.lightVolume, zones.copyOf())
                handler.postDelayed(this, FRAME_MS)
            }
        }

    private val volumeReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val stream = intent.getIntExtra(AudioManager.EXTRA_VOLUME_STREAM_TYPE, -1)
                if (stream !in STREAMS) return
                show(stream, intent.getIntExtra(AudioManager.EXTRA_VOLUME_STREAM_VALUE, 0))
            }
        }

    fun start() {
        if (started) return
        started = true
        context.registerReceiver(volumeReceiver, IntentFilter(AudioManager.VOLUME_CHANGED_ACTION))
    }

    fun stop() {
        if (!started) return
        started = false
        context.unregisterReceiver(volumeReceiver)
        handler.removeCallbacks(tick)
        zones.fill(0)
        manager.clear(config.lightVolume)
    }

    private fun show(stream: Int, volume: Int) {
        val min = audioManager.getStreamMinVolume(stream)
        val max = audioManager.getStreamMaxVolume(stream)
        if (max <= min) return
        litZones = ((volume - min) * zones.size.toFloat() / (max - min)).roundToInt()
        hideTime = SystemClock.uptimeMillis() + SHOW_MS
        handler.removeCallbacks(tick)
        tick.run()
    }

    companion object {
        private val STREAMS =
            setOf(
                AudioManager.STREAM_VOICE_CALL,
                AudioManager.STREAM_RING,
                AudioManager.STREAM_MUSIC,
                AudioManager.STREAM_ALARM,
                AudioManager.STREAM_NOTIFICATION,
            )

        private const val STEPS = 10
        private const val FADE_STEP = GlyphManager.MAX_LEVEL / STEPS
        private const val FRAME_MS = 16L
        private const val SHOW_MS = 1500L
    }
}
