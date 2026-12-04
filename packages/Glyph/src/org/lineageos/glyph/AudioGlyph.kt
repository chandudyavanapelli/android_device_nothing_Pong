/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.ComponentName
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.RingtoneManager
import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.util.Log

class AudioGlyph(
    context: Context,
    private val manager: GlyphManager,
    private val config: GlyphConfig,
    private val settings: GlyphSettings,
    private val compositions: CompositionStore,
) {
    private val audioManager = context.getSystemService(AudioManager::class.java)!!
    private val contentResolver = context.contentResolver
    private val mainExecutor = context.mainExecutor
    private val handler = Handler(Looper.getMainLooper())
    private val reactive = AudioReactive(config)
    private val player = CompositionPlayer(manager, config)
    private val assistant = AssistantAnimation(manager, config)

    private var visualizer: Visualizer? = null
    private var session = 0
    private var light = 0
    private var listening = false
    private var pulsing = false

    private val playbackCallback =
        object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) {
                update(configs)
            }
        }

    private val recordingCallback =
        object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
                listening = isAssistantListening(configs)
                update(audioManager.activePlaybackConfigurations)
            }
        }

    private val serverStateCallback =
        object : AudioManager.AudioServerStateCallback() {
            override fun onAudioServerDown() {
                release()
            }

            override fun onAudioServerUp() {
                refresh()
            }
        }

    private val captureListener =
        object : Visualizer.OnDataCaptureListener {
            override fun onWaveFormDataCapture(v: Visualizer, waveform: ByteArray, rate: Int) {}

            // SDK clients like the Composer drive the lights from their own audio, so keep no
            // stale music frame to flash once their session ends.
            override fun onFftDataCapture(v: Visualizer, fft: ByteArray, rate: Int) {
                if (v !== visualizer) return
                if (light == config.lightMusic && manager.isActive(config.lightSdk)) {
                    manager.clear(light)
                    return
                }
                val frame = reactive.process(fft)
                if (light == config.lightAssistant) {
                    assistant.show(frame.max().toFloat() / config.audioBrightnessMax)
                } else {
                    manager.setFrame(light, frame)
                }
            }
        }

    fun start() {
        audioManager.registerAudioPlaybackCallback(playbackCallback, handler)
        audioManager.registerAudioRecordingCallback(recordingCallback, handler)
        audioManager.setAudioServerStateCallback(mainExecutor, serverStateCallback)
        refresh()
    }

    fun stop() {
        audioManager.clearAudioServerStateCallback()
        audioManager.unregisterAudioRecordingCallback(recordingCallback)
        audioManager.unregisterAudioPlaybackCallback(playbackCallback)
        listening = false
        showListening(false)
        release()
    }

    fun refresh() {
        listening = isAssistantListening(audioManager.activeRecordingConfigurations)
        update(audioManager.activePlaybackConfigurations)
    }

    private fun update(configs: List<AudioPlaybackConfiguration>) {
        val target =
            configs
                .filter {
                    it.isActive &&
                        it.sessionId != AudioManager.AUDIO_SESSION_ID_GENERATE &&
                        it.clientUid != Process.myUid()
                }
                .mapNotNull { playback ->
                    lightFor(playback.audioAttributes)?.let { playback to it }
                }
                .minByOrNull { (_, light) -> config.lightPriority.indexOf(light) }
        val targetLight = target?.second ?: 0
        // Media plays through the output carrying the global effects (e.g. Dirac), which
        // enabling an effect on its session would suspend, so capture its output mix instead.
        val targetSession =
            when (target?.first?.audioAttributes?.usage) {
                null -> 0
                AudioAttributes.USAGE_MEDIA,
                AudioAttributes.USAGE_GAME -> AUDIO_SESSION_OUTPUT_MIX
                else -> target.first.sessionId
            }
        if (targetSession == session && targetLight == light) {
            showListening(target == null && listening)
            return
        }

        release()
        showListening(target == null && listening)
        if (target == null) return
        val composition = compositionFor(targetLight)
        if (composition == null) {
            attach(targetSession, targetLight)
            return
        }
        player.start(targetLight, composition, targetLight == config.lightRingtone)
        session = targetSession
        light = targetLight
    }

    // Hotword detection records all the time, so only count the assistant's own capture.
    private fun isAssistantListening(configs: List<AudioRecordingConfiguration>): Boolean {
        if (!settings.isAssistantEnabled) return false
        val assistant =
            Settings.Secure.getString(contentResolver, Settings.Secure.ASSISTANT)?.let {
                ComponentName.unflattenFromString(it)?.packageName
            } ?: return false
        return configs.any {
            it.clientPackageName == assistant &&
                it.clientAudioSource != MediaRecorder.AudioSource.HOTWORD &&
                !it.isClientSilenced
        }
    }

    private fun showListening(show: Boolean) {
        if (show == pulsing) return
        pulsing = show
        if (show) assistant.start() else assistant.stop()
    }

    private fun compositionFor(light: Int): GlyphComposition? =
        when (light) {
            config.lightRingtone -> compositions.get(RingtoneManager.TYPE_RINGTONE)
            config.lightNotification -> compositions.get(RingtoneManager.TYPE_NOTIFICATION)
            else -> null
        }

    private fun lightFor(attributes: AudioAttributes): Int? =
        when (attributes.usage) {
            AudioAttributes.USAGE_NOTIFICATION_RINGTONE -> config.lightRingtone
            AudioAttributes.USAGE_NOTIFICATION,
            AudioAttributes.USAGE_NOTIFICATION_EVENT -> config.lightNotification
            AudioAttributes.USAGE_ALARM -> config.lightTimer
            AudioAttributes.USAGE_ASSISTANT ->
                config.lightAssistant.takeIf { settings.isAssistantEnabled }
            AudioAttributes.USAGE_MEDIA,
            AudioAttributes.USAGE_GAME -> config.lightMusic.takeIf { settings.isMusicEnabled }
            else -> null
        }

    private fun attach(targetSession: Int, targetLight: Int) {
        var created: Visualizer? = null
        try {
            created = Visualizer(targetSession)
            created.apply {
                enabled = false
                captureSize = Visualizer.getCaptureSizeRange()[1]
                setDataCaptureListener(captureListener, Visualizer.getMaxCaptureRate(), false, true)
            }
            if (created.setEnabled(true) != Visualizer.SUCCESS) {
                Log.e(TAG, "Failed to enable the visualizer on session $targetSession")
                created.release()
                return
            }
            visualizer = created
            session = targetSession
            light = targetLight
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to attach a visualizer to session $targetSession", e)
            created?.release()
        }
    }

    private fun release() {
        visualizer?.let {
            it.enabled = false
            it.release()
        }
        visualizer = null
        player.stop()
        if (light != 0) manager.clear(light)
        session = 0
        light = 0
        reactive.reset()
    }

    companion object {
        private const val TAG = "AudioGlyph"

        private const val AUDIO_SESSION_OUTPUT_MIX = 0
    }
}
