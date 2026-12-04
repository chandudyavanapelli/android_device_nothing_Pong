/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.Manifest
import android.app.AlarmManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.IBinder
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import java.util.Calendar

class GlyphService : Service(), SharedPreferences.OnSharedPreferenceChangeListener {
    private lateinit var manager: GlyphManager
    private lateinit var config: GlyphConfig
    private lateinit var settings: GlyphSettings
    private lateinit var alarmManager: AlarmManager
    private lateinit var audioManager: AudioManager
    private lateinit var telephonyManager: TelephonyManager

    private lateinit var audioGlyph: AudioGlyph
    private lateinit var brightness: GlyphBrightness
    private lateinit var chargingMeter: ChargingMeter
    private lateinit var flipToGlyph: FlipToGlyph
    private lateinit var volumeIndicator: VolumeIndicator
    private lateinit var nfcGlyph: NfcGlyph
    private lateinit var callPulse: PulseAnimation
    private lateinit var callPlayer: CompositionPlayer
    private lateinit var compositions: CompositionStore
    private lateinit var recordingLight: RecordingLight

    @Volatile private var active = false

    private val callStateCallback =
        object : TelephonyCallback(), TelephonyCallback.CallStateListener {
            override fun onCallStateChanged(state: Int) {
                if (state == TelephonyManager.CALL_STATE_RINGING && active && isRingerSilent()) {
                    startSilentRing()
                } else {
                    stopSilentRing()
                }
            }
        }

    private var bedtimeScheduled = false
    private val bedtimeListener = AlarmManager.OnAlarmListener {
        bedtimeScheduled = false
        update()
        scheduleBedtime()
    }

    private val timeTickReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                update()
            }
        }

    private val controller =
        object : IGlyphController.Stub() {
            override fun setFrame(colors: IntArray, device: String?) {
                val frame = nativeFrame(colors, device) ?: return
                if (active) manager.setFrame(config.lightSdk, frame, this)
            }

            override fun clearFrame() {
                manager.clear(config.lightSdk, this)
            }
        }

    override fun onCreate() {
        super.onCreate()
        manager = GlyphManager.getInstance(this)
        config = GlyphConfig(this)
        settings = GlyphSettings(this)
        alarmManager = getSystemService(AlarmManager::class.java)!!
        audioManager = getSystemService(AudioManager::class.java)!!
        telephonyManager = getSystemService(TelephonyManager::class.java)!!

        compositions = CompositionStore(this, config)
        audioGlyph = AudioGlyph(this, manager, config, settings, compositions)
        brightness = GlyphBrightness(this, manager, config, settings)
        chargingMeter = ChargingMeter(this, manager, config)
        flipToGlyph = FlipToGlyph(this, manager, config, settings)
        volumeIndicator = VolumeIndicator(this, manager, config)
        nfcGlyph = NfcGlyph(this, manager, config)
        callPulse = PulseAnimation(manager, config, config.lightRingtone)
        callPlayer = CompositionPlayer(manager, config)
        recordingLight = RecordingLight(this, manager, config)

        settings.prefs.registerOnSharedPreferenceChangeListener(this)
        registerReceiver(timeTickReceiver, IntentFilter(Intent.ACTION_TIME_TICK))
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PERMISSION_GRANTED) {
            telephonyManager.registerTelephonyCallback(mainExecutor, callStateCallback)
        }
        if (config.hasRecording) recordingLight.start()
        update()
        scheduleBedtime()
    }

    override fun onDestroy() {
        if (config.hasRecording) recordingLight.stop()
        cancelBedtime()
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
        if (key == GlyphSettings.KEY_ENABLE && !settings.isEnabled) {
            GlyphTimer.getInstance(this).stop()
        }
        update()
        scheduleBedtime()
    }

    private fun update() {
        setActive(settings.isEnabled && !isBedtime())
        brightness.update(active)
        if (!active) return

        audioGlyph.refresh()
        if (settings.isFlipEnabled) flipToGlyph.start() else flipToGlyph.stop()
        if (settings.isChargingMeterEnabled) chargingMeter.start() else chargingMeter.stop()
        if (settings.isVolumeIndicatorEnabled) volumeIndicator.start() else volumeIndicator.stop()
        if (config.hasNfc) nfcGlyph.start()
    }

    private fun setActive(value: Boolean) {
        manager.setSuppressed(!value)
        if (active == value) return
        active = value
        if (value) {
            compositions.start()
            audioGlyph.start()
        } else {
            audioGlyph.stop()
            compositions.stop()
            flipToGlyph.stop()
            chargingMeter.stop()
            volumeIndicator.stop()
            nfcGlyph.stop()
            stopSilentRing()
        }
    }

    private fun startSilentRing() {
        val composition = compositions.get(RingtoneManager.TYPE_RINGTONE)
        if (composition != null) {
            callPlayer.start(config.lightRingtone, composition, true)
        } else {
            callPulse.start(0)
        }
    }

    private fun stopSilentRing() {
        callPulse.stop()
        callPlayer.stop()
    }

    // Time ticks are not delivered while suspended, so wake up for the bedtime boundaries.
    private fun scheduleBedtime() {
        cancelBedtime()
        if (!settings.isEnabled || !settings.isBedtimeEnabled) return
        val now = Calendar.getInstance()
        val next =
            listOf(settings.bedtimeStart, settings.bedtimeEnd).minOf { minutes ->
                (now.clone() as Calendar)
                    .apply {
                        set(Calendar.HOUR_OF_DAY, minutes / 60)
                        set(Calendar.MINUTE, minutes % 60)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                        if (!after(now)) add(Calendar.DAY_OF_YEAR, 1)
                    }
                    .timeInMillis
            }
        alarmManager.setExactAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            next,
            TAG,
            mainExecutor,
            bedtimeListener,
        )
        bedtimeScheduled = true
    }

    private fun cancelBedtime() {
        if (!bedtimeScheduled) return
        alarmManager.cancel(bedtimeListener)
        bedtimeScheduled = false
    }

    private fun isBedtime(): Boolean {
        if (!settings.isBedtimeEnabled) return false
        val now = Calendar.getInstance()
        val minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val start = settings.bedtimeStart
        val end = settings.bedtimeEnd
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

    private fun nativeFrame(colors: IntArray, device: String?): IntArray? {
        val map =
            config.frameMaps.firstOrNull { it.model == device }
                ?: return colors.takeIf {
                    it.size == config.zoneCount || it.size in config.compositionZoneCounts
                }
        return map.takeIf { colors.size >= it.zoneCount }?.toNative(colors, config.zoneCount)
    }

    private fun isRingerSilent() = audioManager.isStreamSilent(AudioManager.STREAM_RING)

    companion object {
        private const val TAG = "GlyphService"
    }
}
