/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.os.SystemClock
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class AudioReactive(private val config: GlyphConfig) {
    private val segments = config.audioSegments
    private val peaks = DoubleArray(segments.size)
    private val levels = DoubleArray(segments.size)
    private val lastHits = LongArray(segments.size)
    private var silent = true

    fun process(fft: ByteArray): IntArray {
        val frame = IntArray(config.zoneCount)
        if (fft.all { it.toInt() == 0 }) {
            if (!silent) reset()
            silent = true
            return frame
        }
        silent = false

        val bands = bands(fft)
        val now = SystemClock.uptimeMillis()
        segments.forEachIndexed { i, segment ->
            var sum = 0.0
            for (band in segment.firstBand until segment.firstBand + segment.bandCount) {
                sum += bands[band]
            }
            val value = sum / segment.bandCount

            peaks[i] = max(peaks[i], value)
            if (value >= peaks[i] * segment.attack) {
                levels[i] = 1.0
                lastHits[i] = now
            } else {
                levels[i] *= segment.decay
            }
            if (levels[i] < MIN_LEVEL) levels[i] = 0.0
            if (now - lastHits[i] > segment.holdMs) peaks[i] *= segment.release

            val brightness = brightnessOf(levels[i])
            segment.zones.forEach { zone -> if (zone < frame.size) frame[zone] = brightness }
        }
        return frame
    }

    fun reset() {
        peaks.fill(0.0)
        levels.fill(0.0)
        lastHits.fill(0)
    }

    private fun brightnessOf(level: Double): Int {
        val value = min((level * config.audioBrightnessMax).toInt(), config.audioBrightnessMax)
        return if (value == 0) 0 else max(value, config.audioBrightnessMin)
    }

    private fun bands(fft: ByteArray): DoubleArray {
        val length = fft.size / 2 - 2
        val bandSize = length / BAND_COUNT
        return DoubleArray(BAND_COUNT) { band ->
            var sum = 0f
            for (i in 0 until bandSize step 2) {
                val index = 2 + band * bandSize + i
                val re = fft[index].toFloat()
                val im = fft[index + 1].toFloat()
                sum += max(sqrt(re * re + im * im) - NOISE_FLOOR, 0f)
            }
            max(sum / (bandSize / 2f), 0f) / MAGNITUDE_SCALE * MAGNITUDE_GAIN
        }
    }

    companion object {
        private const val BAND_COUNT = 100
        private const val NOISE_FLOOR = 10f
        private const val MAGNITUDE_SCALE = 195.0
        private const val MAGNITUDE_GAIN = 2.5
        private const val MIN_LEVEL = 0.05
    }
}
