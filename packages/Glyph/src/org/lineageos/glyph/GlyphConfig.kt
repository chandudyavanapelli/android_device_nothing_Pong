/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.Context

class GlyphConfig(context: Context) {
    private val res = context.resources

    val zoneCount = res.getInteger(R.integer.config_glyphZoneCount)
    val isSupported = zoneCount > 0

    val lightBattery = res.getInteger(R.integer.config_glyphLightBattery)
    val lightMusic = res.getInteger(R.integer.config_glyphLightMusic)
    val lightNotification = res.getInteger(R.integer.config_glyphLightNotification)
    val lightRingtone = res.getInteger(R.integer.config_glyphLightRingtone)
    val lightAssistant = res.getInteger(R.integer.config_glyphLightAssistant)
    val lightFlip = res.getInteger(R.integer.config_glyphLightFlip)
    val lightBrightness = res.getInteger(R.integer.config_glyphLightBrightness)
    val lightTimer = res.getInteger(R.integer.config_glyphLightTimer)
    val lightVolume = res.getInteger(R.integer.config_glyphLightVolume)
    val lightEssential = res.getInteger(R.integer.config_glyphLightEssential)
    val lightTorch = res.getInteger(R.integer.config_glyphLightTorch)
    val lightThirdParty = res.getInteger(R.integer.config_glyphLightThirdParty)
    val lightSdk = res.getInteger(R.integer.config_glyphLightSdk)
    val lightNfc = res.getInteger(R.integer.config_glyphLightNfc)
    val lightReverseCharging = res.getInteger(R.integer.config_glyphLightReverseCharging)
    val lightRecording = res.getInteger(R.integer.config_glyphLightRecording)

    val lightPriority = res.getIntArray(R.array.config_glyphLightPriority)

    val brightnessMin = res.getInteger(R.integer.config_glyphBrightnessMin)
    val brightnessMax = res.getInteger(R.integer.config_glyphBrightnessMax)
    val brightnessDefault = res.getInteger(R.integer.config_glyphBrightnessDefault)

    val lightSensorType = res.getString(R.string.config_glyphLightSensorType)
    val autoBrightnessLux = res.getIntArray(R.array.config_glyphAutoBrightnessLux)
    val autoBrightnessLevels = res.getIntArray(R.array.config_glyphAutoBrightnessLevels)
    val hasAutoBrightness =
        lightSensorType.isNotEmpty() &&
            autoBrightnessLux.isNotEmpty() &&
            autoBrightnessLux.size == autoBrightnessLevels.size

    val flipSensorType = res.getString(R.string.config_glyphFlipSensorType)
    val flipSensorFaceDownValue = res.getInteger(R.integer.config_glyphFlipSensorFaceDownValue)
    val flipEffectDurationMs = res.getInteger(R.integer.config_glyphFlipEffectDurationMs).toLong()
    val hasFlip = flipSensorType.isNotEmpty()

    val chargingSteps = res.getInteger(R.integer.config_glyphChargingSteps)
    val chargingSensorType = res.getString(R.string.config_glyphChargingSensorType)
    val chargingDurationMs = res.getInteger(R.integer.config_glyphChargingDurationMs).toLong()
    val hasChargingMeter = chargingSteps > 0

    val volumeZoneCount = res.getInteger(R.integer.config_glyphVolumeZoneCount)
    val hasVolumeIndicator = volumeZoneCount > 0

    val nfcDurationMs = res.getInteger(R.integer.config_glyphNfcDurationMs).toLong()
    val nfcTagEffect = res.getInteger(R.integer.config_glyphNfcTagEffect)
    val nfcPayEffect = res.getInteger(R.integer.config_glyphNfcPayEffect)
    val hasNfc = nfcDurationMs > 0

    val reverseChargingStatusPath = res.getString(R.string.config_glyphReverseChargingStatusPath)
    val hasReverseCharging = reverseChargingStatusPath.isNotEmpty()

    val recordingBrightness = res.getInteger(R.integer.config_glyphRecordingBrightness)
    val hasRecording = recordingBrightness > 0

    val essentialFrame = res.getIntArray(R.array.config_glyphEssentialFrame)
    val hasEssential = essentialFrame.isNotEmpty()

    val progressZones = parseZones(res.getString(R.string.config_glyphProgressZones))
    val progressIndicatorZones =
        parseZones(res.getString(R.string.config_glyphProgressIndicatorZones))
    val hasProgress = progressZones.isNotEmpty()

    val assistantZones = parseZones(res.getString(R.string.config_glyphAssistantZones))
    val assistantIndicatorZones =
        parseZones(res.getString(R.string.config_glyphAssistantIndicatorZones))

    val frameMaps = res.getStringArray(R.array.config_glyphFrameMaps).map { FrameMap.parse(it) }

    val compositionZoneCounts = res.getIntArray(R.array.config_glyphCompositionZoneCounts)
    val compositionOffsetMs = res.getInteger(R.integer.config_glyphCompositionOffsetMs).toLong()

    val audioSegments =
        res.getStringArray(R.array.config_glyphAudioSegments).map { AudioSegment.parse(it) }
    val audioBrightnessMin = res.getInteger(R.integer.config_glyphAudioBrightnessMin)
    val audioBrightnessMax = res.getInteger(R.integer.config_glyphAudioBrightnessMax)
    val hasAudio = audioSegments.isNotEmpty()

    class AudioSegment(
        val firstBand: Int,
        val bandCount: Int,
        val holdMs: Long,
        val attack: Double,
        val decay: Double,
        val release: Double,
        val zones: IntArray,
    ) {
        companion object {
            fun parse(value: String): AudioSegment {
                val fields = value.split(',', limit = 7).map { it.trim() }
                require(fields.size == 7) { "Invalid audio segment: $value" }
                return AudioSegment(
                    fields[0].toInt(),
                    fields[1].toInt(),
                    fields[2].toLong(),
                    fields[3].toDouble(),
                    fields[4].toDouble(),
                    fields[5].toDouble(),
                    parseZones(fields[6]),
                )
            }
        }
    }

    companion object {
        fun parseZones(value: String): IntArray =
            value
                .split(',', ' ')
                .filter { it.isNotBlank() }
                .flatMap { item ->
                    val bounds = item.split('-').map { it.trim().toInt() }
                    when (bounds.size) {
                        1 -> listOf(bounds[0])
                        2 ->
                            if (bounds[0] <= bounds[1]) (bounds[0]..bounds[1]).toList()
                            else (bounds[0] downTo bounds[1]).toList()
                        else -> throw IllegalArgumentException("Invalid zone range: $item")
                    }
                }
                .toIntArray()
    }
}
