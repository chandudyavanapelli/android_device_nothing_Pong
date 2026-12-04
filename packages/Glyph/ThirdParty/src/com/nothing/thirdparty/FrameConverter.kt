/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.nothing.thirdparty

import android.content.Context

class FrameConverter(context: Context) {
    private val zoneCount = context.resources.getInteger(R.integer.config_glyphZoneCount)

    private class FrameMap(val zoneCount: Int, val sources: List<IntRange?>)

    private val maps =
        context.resources.getStringArray(R.array.config_glyphFrameMaps).associate { item ->
            val (model, count, sources) = item.split(':', limit = 3)
            model to
                FrameMap(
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

    fun toNative(colors: IntArray, device: String?): IntArray {
        val map = maps[device]
        if (map == null) {
            require(colors.size == zoneCount) {
                "Frame has ${colors.size} zones, expected $zoneCount"
            }
            return colors
        }
        require(colors.size >= map.zoneCount) {
            "Frame has ${colors.size} zones, expected ${map.zoneCount}"
        }
        return IntArray(zoneCount) { zone ->
            map.sources.getOrNull(zone)?.let { range ->
                range.map { colors[it] }.firstOrNull { it != 0 } ?: 0
            } ?: 0
        }
    }
}
