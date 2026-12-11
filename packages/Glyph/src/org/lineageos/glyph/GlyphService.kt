/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.Manifest
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.media.AudioManager
import android.os.IBinder
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import java.util.Calendar

class GlyphService : Service(), SharedPreferences.OnSharedPreferenceChangeListener {
    private lateinit var manager: GlyphManager
    private lateinit var config: GlyphConfig
    private lateinit var settings: GlyphSettings
    private lateinit var audioManager: AudioManager
    private lateinit var telephonyManager: TelephonyManager

    private lateinit var audioGlyph: AudioGlyph
    private lateinit var brightness: GlyphBrightness
    private lateinit var chargingMeter: ChargingMeter
    private lateinit var flipToGlyph: FlipToGlyph
    private lateinit var volumeIndicator: VolumeIndicator
    private lateinit var nfcGlyph: NfcGlyph
    private lateinit var callPulse: PulseAnimation
    private lateinit var haptics: GlyphHaptics
    private lateinit var recordingLight: RecordingLight

    private var active = false

    private val callStateCallback =
        object : TelephonyCallback(), TelephonyCallback.CallStateListener {
            override fun onCallStateChanged(state: Int) {
                if (state == TelephonyManager.CALL_STATE_RINGING && active && isRingerSilent()) {
                    callPulse.start(0)
                } else {
                    callPulse.stop()
                }
            }
        }

    private val timeTickReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                update()
            }
        }

    private val controller =
        object : IGlyphController.Stub() {
            override fun setFrame(colors: IntArray) {
                if (active) manager.setFrame(config.lightThirdParty, colors)
            }

            override fun clearFrame() {
                manager.clear(config.lightThirdParty)
            }
        }

    override fun onCreate() {
        super.onCreate()
        manager = GlyphManager.getInstance(this)
        config = GlyphConfig(this)
        settings = GlyphSettings(this)
        audioManager = getSystemService(AudioManager::class.java)!!
        telephonyManager = getSystemService(TelephonyManager::class.java)!!

        audioGlyph = AudioGlyph(this, manager, config, settings)
        brightness = GlyphBrightness(this, manager, config, settings)
        chargingMeter = ChargingMeter(this, manager, config)
        flipToGlyph = FlipToGlyph(this, manager, config, settings)
        volumeIndicator = VolumeIndicator(this, manager, config)
        nfcGlyph = NfcGlyph(this, manager, config)
        callPulse = PulseAnimation(manager, config, config.lightRingtone)
        recordingLight = RecordingLight(this, manager, config)
        haptics = GlyphHaptics(this)

        settings.prefs.registerOnSharedPreferenceChangeListener(this)
        registerReceiver(timeTickReceiver, IntentFilter(Intent.ACTION_TIME_TICK))
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PERMISSION_GRANTED) {
            telephonyManager.registerTelephonyCallback(mainExecutor, callStateCallback)
        }
        if (config.hasRecording) recordingLight.start()
        haptics.start()
        update()
    }

    override fun onDestroy() {
        haptics.stop()
        if (config.hasRecording) recordingLight.stop()
        telephonyManager.unregisterTelephonyCallback(callStateCallback)
        unregisterReceiver(timeTickReceiver)
        settings.prefs.unregisterOnSharedPreferenceChangeListener(this)
        setActive(false)
        brightness.stop()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onBind(intent: Intent?): IBinder = controller

    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
        update()
    }

    private fun update() {
        brightness.update()
        setActive(settings.isEnabled && !isBedtime())
        if (!active) return

        audioGlyph.refresh()
        if (settings.isFlipEnabled) flipToGlyph.start() else flipToGlyph.stop()
        if (settings.isChargingMeterEnabled) chargingMeter.start() else chargingMeter.stop()
        if (settings.isVolumeIndicatorEnabled) volumeIndicator.start() else volumeIndicator.stop()
        if (config.hasNfc) nfcGlyph.start()
    }

    private fun setActive(value: Boolean) {
        if (active == value) return
        active = value
        manager.setSuppressed(!value)
        if (value) {
            audioGlyph.start()
        } else {
            audioGlyph.stop()
            flipToGlyph.stop()
            chargingMeter.stop()
            volumeIndicator.stop()
            nfcGlyph.stop()
            callPulse.stop()
        }
    }

    private fun isBedtime(): Boolean {
        if (!settings.isBedtimeEnabled) return false
        val now = Calendar.getInstance()
        val minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val start = settings.bedtimeStart
        val end = settings.bedtimeEnd
        // Overnight schedules belong to the day they start on.
        val startDay =
            if (start > end && minutes < end) {
                (now.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1
            } else {
                now.get(Calendar.DAY_OF_WEEK)
            }
        val inWindow =
            if (start <= end) minutes in start until end else minutes >= start || minutes < end
        return inWindow && startDay.toString() in settings.bedtimeDays
    }

    private fun isRingerSilent() =
        audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL ||
            audioManager.getStreamVolume(AudioManager.STREAM_RING) == 0
}
