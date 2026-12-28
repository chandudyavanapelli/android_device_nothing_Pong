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
import android.os.SystemProperties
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
        SPEECH("SPEECH", "EXT_4"),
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

    private val routingListener = AudioManager.OnDevicesForAttributesChangedListener { _, _ ->
        update()
    }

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
        if (key == KEY_SPEAKER || key == KEY_HEADSET || key == KEY_TUNING) update()
    }

    private fun createEffect() {
        if (effect != null) return
        var created: DiracEffect? = null
        try {
            created = DiracEffect()
            created.checkStatus(created.setEnabled(true))
            effect = created
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to create Dirac effect", e)
            created?.release()
        }
    }

    private fun releaseEffect() {
        effect?.release()
        effect = null
        appliedConfig = null
        appliedEnabled = null
    }

    private fun updateMode(configs: List<AudioPlaybackConfiguration>) {
        val newMode =
            configs.filter { it.isActive }.mapNotNull { modeOf(it) }.minOrNull() ?: Mode.MUSIC
        if (newMode != mode) {
            mode = newMode
            update()
        }
    }

    private fun update() {
        createEffect()
        val effect = effect ?: return
        val output = currentOutput()
        val tuning = selectedMode() ?: mode
        val config =
            when (output) {
                Output.SPEAKER ->
                    tuning.speakerConfig.takeIf { prefs.getBoolean(KEY_SPEAKER, true) }
                Output.HEADSET ->
                    tuning.headsetConfig.takeIf { prefs.getBoolean(KEY_HEADSET, true) }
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

    private fun selectedMode(): Mode? =
        Mode.entries.find { it.name.lowercase() == prefs.getString(KEY_TUNING, null) }

    private fun currentOutput(): Output {
        val types = audioManager.getAudioDevicesForAttributes(MEDIA_ATTRIBUTES).map { it.type }
        return when {
            types.isEmpty() -> Output.OTHER
            types.all { it in SPEAKER_TYPES } -> Output.SPEAKER
            types.all { it in HEADSET_TYPES } -> Output.HEADSET
            else -> Output.OTHER
        }
    }

    private fun modeOf(config: AudioPlaybackConfiguration): Mode? {
        val packages = packageManager.getPackagesForUid(config.clientUid) ?: emptyArray()
        val appMode = packages.firstNotNullOfOrNull { classifier.appMode(it) }
        if (appMode != null) return appMode
        val attributes = config.audioAttributes
        when (attributes.usage) {
            AudioAttributes.USAGE_GAME -> return Mode.GAME
            AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE -> return Mode.SPEECH
            AudioAttributes.USAGE_MEDIA -> {}
            else -> return null
        }
        when (attributes.contentType) {
            AudioAttributes.CONTENT_TYPE_MUSIC -> return Mode.MUSIC
            AudioAttributes.CONTENT_TYPE_MOVIE -> return Mode.MOVIE
        }
        return packages.firstNotNullOfOrNull { classifier.handlerMode(it) }
    }

    // Dirac expects -1..1 with 0 at the default music volume, which AudioService takes from
    // ro.config.media_vol_default or a third of the range.
    private fun normalizedVolume(): Float {
        val stream = AudioManager.STREAM_MUSIC
        val index = audioManager.getStreamVolume(stream)
        val min = audioManager.getStreamMinVolume(stream)
        val max = audioManager.getStreamMaxVolume(stream)
        val default =
            SystemProperties.getInt(PROP_DEFAULT_VOLUME, -1).takeIf { it in min..max } ?: (max / 3)
        val range = if (index > default) max - default else default - min
        if (range <= 0) return 0f
        return ((index - default).toFloat() / range).coerceIn(-1f, 1f)
    }

    companion object {
        private const val TAG = "DiracController"

        private const val KEY_SPEAKER = "dirac_speaker"
        private const val KEY_HEADSET = "dirac_headset"
        private const val KEY_TUNING = "dirac_tuning"

        private const val PROP_DEFAULT_VOLUME = "ro.config.media_vol_default"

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
