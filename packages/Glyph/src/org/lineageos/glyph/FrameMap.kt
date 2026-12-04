/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

class FrameMap(val model: String, val zoneCount: Int, private val sources: List<IntRange?>) {
    fun toNative(colors: IntArray, nativeZoneCount: Int) =
        IntArray(nativeZoneCount) { zone ->
            sources.getOrNull(zone)?.map { colors[it] }?.firstOrNull { it != 0 } ?: 0
        }

    companion object {
        fun parse(value: String): FrameMap {
            val (model, count, sources) = value.split(':', limit = 3)
            return FrameMap(
                model,
                count.toInt(),
                sources.split(';').map { source ->
                    source
                        .trim()
                        .takeIf { it.isNotEmpty() }
                        ?.split('-')
                        ?.map { it.toInt() }
                        ?.let { it.first()..it.last() }
                },
            )
        }
    }
}
