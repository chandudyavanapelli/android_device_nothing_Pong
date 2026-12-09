/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.dirac

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.util.Log
import androidx.preference.PreferenceManager

class DiracController(private val context: Context) :
    SharedPreferences.OnSharedPreferenceChangeListener {
    private val audioManager = context.getSystemService(AudioManager::class.java)!!
    private val packageManager = context.packageManager
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)

    private val classifier = AppClassifier(context)

    private var effect: DiracEffect? = null
    private var appliedConfig: String? = null
    private var appliedEnabled: Boolean? = null
    private var mode = Mode.MUSIC

    private enum class Output {
        SPEAKER,
        HEADSET,
        OTHER,
    }

    // Ordered by priority when several players are active, as on stock.
    enum class Mode(val speakerConfig: String, val headsetConfig: String) {
        MUSIC("MUSIC", "EXT_1"),
        MOVIE("MOVIE", "EXT_2"),
        NAVIGATION("SPEECH", "EXT_4"),
        GAME("GAME", "EXT_3"),
    }

    private val volumeReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (
                    intent.getIntExtra(AudioManager.EXTRA_VOLUME_STREAM_TYPE, -1) ==
                        AudioManager.STREAM_MUSIC
                ) {
                    update()
                }
            }
        }

    private val routingListener =
        AudioManager.OnDevicesForAttributesChangedListener { _, _ -> update() }

    // Routing for media can settle after the routing listener fires on connection.
    private val deviceCallback =
        object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) = update()

            override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) = update()
        }

    private val playbackCallback =
        object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) {
                updateMode(configs)
            }
        }

    private val serverStateCallback =
        object : AudioManager.AudioServerStateCallback() {
            override fun onAudioServerDown() {
                releaseEffect()
            }

            override fun onAudioServerUp() {
                createEffect()
                update()
            }
        }

    fun start() {
        context.registerReceiver(
            volumeReceiver,
            IntentFilter(AudioManager.VOLUME_CHANGED_ACTION),
            Context.RECEIVER_NOT_EXPORTED,
        )
        audioManager.addOnDevicesForAttributesChangedListener(
            MEDIA_ATTRIBUTES,
            context.mainExecutor,
            routingListener,
        )
        audioManager.registerAudioDeviceCallback(deviceCallback, null)
        audioManager.registerAudioPlaybackCallback(playbackCallback, null)
        audioManager.setAudioServerStateCallback(context.mainExecutor, serverStateCallback)
        prefs.registerOnSharedPreferenceChangeListener(this)
        classifier.start()
        updateMode(audioManager.activePlaybackConfigurations)
        createEffect()
        update()
    }

    fun stop() {
        classifier.stop()
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        audioManager.clearAudioServerStateCallback()
        audioManager.unregisterAudioPlaybackCallback(playbackCallback)
        audioManager.unregisterAudioDeviceCallback(deviceCallback)
        audioManager.removeOnDevicesForAttributesChangedListener(routingListener)
        context.unregisterReceiver(volumeReceiver)
        releaseEffect()
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
        if (key == KEY_HEADSET) update()
    }

    private fun createEffect() {
        if (effect != null) return
        try {
            effect = DiracEffect().apply { checkStatus(setEnabled(true)) }
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to create Dirac effect", e)
        }
    }

    private fun releaseEffect() {
        effect?.release()
        effect = null
        appliedConfig = null
        appliedEnabled = null
    }

    // Players are recreated on seeks and ads, so keep the mode while nothing is playing.
    private fun updateMode(configs: List<AudioPlaybackConfiguration>) {
        val newMode = configs.filter { it.isActive }.mapNotNull { modeOf(it) }.minOrNull() ?: return
        if (newMode != mode) {
            mode = newMode
            update()
        }
    }

    private fun update() {
        val effect = effect ?: return
        val output = currentOutput()
        val config =
            when (output) {
                Output.SPEAKER -> mode.speakerConfig
                Output.HEADSET -> mode.headsetConfig.takeIf { prefs.getBoolean(KEY_HEADSET, true) }
                Output.OTHER -> null
            }
        try {
            if (config != null && config != appliedConfig) {
                effect.setConfig(config)
                appliedConfig = config
            }
            val enabled = config != null
            if (enabled != appliedEnabled) {
                effect.setParam(DiracEffect.PARAM_ENABLE, if (enabled) 1f else 0f)
                appliedEnabled = enabled
            }
            if (output == Output.SPEAKER) {
                effect.setParam(DiracEffect.PARAM_VOLUME, normalizedVolume())
            }
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to update Dirac effect", e)
            releaseEffect()
        }
    }

    private fun currentOutput(): Output {
        val types = audioManager.getAudioDevicesForAttributes(MEDIA_ATTRIBUTES).map { it.type }
        return when {
            types.isEmpty() -> Output.OTHER
            types.all { it in SPEAKER_TYPES } -> Output.SPEAKER
            types.all { it in HEADSET_TYPES } -> Output.HEADSET
            else -> Output.OTHER
        }
    }

    // Apps often mislabel their audio, so what they are takes precedence, as on stock.
    private fun modeOf(config: AudioPlaybackConfiguration): Mode? {
        val packages = packageManager.getPackagesForUid(config.clientUid) ?: emptyArray()
        val appMode = packages.firstNotNullOfOrNull { classifier.appMode(it) }
        if (appMode != null) return appMode
        val attributes = config.audioAttributes
        when (attributes.usage) {
            AudioAttributes.USAGE_GAME -> return Mode.GAME
            AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE -> return Mode.NAVIGATION
            AudioAttributes.USAGE_MEDIA -> {}
            else -> return null
        }
        when (attributes.contentType) {
            AudioAttributes.CONTENT_TYPE_MUSIC -> return Mode.MUSIC
            AudioAttributes.CONTENT_TYPE_MOVIE -> return Mode.MOVIE
        }
        return packages.firstNotNullOfOrNull { classifier.handlerMode(it) }
    }

    // Dirac is tuned for stock's 16 media steps with 10 as the default, normalized to -1..1
    // with 0 at the default, so map the current volume onto that scale.
    private fun normalizedVolume(): Float {
        val stream = AudioManager.STREAM_MUSIC
        val max = audioManager.getStreamMaxVolume(stream)
        if (max <= 0) return 0f
        val index = audioManager.getStreamVolume(stream).toFloat() / max * TUNED_MAX_VOLUME
        val range =
            if (index > TUNED_DEFAULT_VOLUME) TUNED_MAX_VOLUME - TUNED_DEFAULT_VOLUME
            else TUNED_DEFAULT_VOLUME
        return ((index - TUNED_DEFAULT_VOLUME) / range).coerceIn(-1f, 1f)
    }

    companion object {
        private const val TAG = "DiracController"

        private const val KEY_HEADSET = "dirac_headset"

        private const val TUNED_MAX_VOLUME = 16f
        private const val TUNED_DEFAULT_VOLUME = 10f

        private val MEDIA_ATTRIBUTES =
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()

        private val SPEAKER_TYPES =
            setOf(
                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE,
            )

        private val HEADSET_TYPES =
            setOf(
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
            )
    }
}
