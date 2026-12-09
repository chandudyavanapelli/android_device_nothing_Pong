/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.Context
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper

// Lit while an app records audio with a camera open, i.e. records video.
class RecordingLight(
    context: Context,
    private val manager: GlyphManager,
    private val config: GlyphConfig,
) {
    private val audioManager = context.getSystemService(AudioManager::class.java)!!
    private val cameraManager = context.getSystemService(CameraManager::class.java)!!
    private val handler = Handler(Looper.getMainLooper())

    private val cameraPackages = mutableMapOf<String, String>()
    private var recordingPackages = emptySet<String>()

    private val cameraCallback =
        object : CameraManager.AvailabilityCallback() {
            override fun onCameraOpened(cameraId: String, packageId: String) {
                cameraPackages[cameraId] = packageId
                update()
            }

            override fun onCameraClosed(cameraId: String) {
                cameraPackages.remove(cameraId)
                update()
            }
        }

    private val recordingCallback =
        object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
                updateRecording(configs)
            }
        }

    fun start() {
        cameraManager.registerAvailabilityCallback(cameraCallback, handler)
        audioManager.registerAudioRecordingCallback(recordingCallback, handler)
        updateRecording(audioManager.activeRecordingConfigurations)
    }

    fun stop() {
        audioManager.unregisterAudioRecordingCallback(recordingCallback)
        cameraManager.unregisterAvailabilityCallback(cameraCallback)
        cameraPackages.clear()
        recordingPackages = emptySet()
        manager.clearStandalone(config.lightRecording)
    }

    // Calls also use the camera and microphone, but are not recordings.
    private fun updateRecording(configs: List<AudioRecordingConfiguration>) {
        recordingPackages =
            configs
                .filter { it.clientAudioSource != MediaRecorder.AudioSource.VOICE_COMMUNICATION }
                .map { it.clientPackageName }
                .toSet()
        update()
    }

    private fun update() {
        if (cameraPackages.values.any { it in recordingPackages }) {
            manager.setStandalone(config.lightRecording, config.recordingBrightness)
        } else {
            manager.clearStandalone(config.lightRecording)
        }
    }
}
