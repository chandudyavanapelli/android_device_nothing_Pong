/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

class GlyphTimer private constructor(private val context: Context) {
    private val manager = GlyphManager.getInstance(context)
    private val config = GlyphConfig(context)
    private val settings = GlyphSettings(context)
    private val alarmManager = context.getSystemService(AlarmManager::class.java)!!
    private val notificationManager = context.getSystemService(NotificationManager::class.java)!!
    private val handler = Handler(Looper.getMainLooper())

    private var duration = 0L
    private var endTime = 0L
    private var ringtone: Ringtone? = null

    var state = State.IDLE
        private set

    enum class State {
        IDLE,
        RUNNING,
        RINGING,
    }

    private val tick =
        object : Runnable {
            override fun run() {
                val remaining = endTime - SystemClock.elapsedRealtime()
                if (remaining <= 0) return
                manager.setEffect(
                    config.lightTimer,
                    (remaining * PROGRESS_SCALE / duration).toInt(),
                )
                handler.postDelayed(this, TICK_MS)
            }
        }

    // Like stock, the finished timer blinks full progress by toggling the on bit.
    private var blinkOn = false
    private val blink =
        object : Runnable {
            override fun run() {
                manager.setEffect(config.lightTimer, PROGRESS_SCALE.toInt(), on = blinkOn)
                blinkOn = !blinkOn
                handler.postDelayed(this, BLINK_MS)
            }
        }

    private val alarmListener = AlarmManager.OnAlarmListener { ring() }

    private val timeout = Runnable { stop() }

    fun start(durationMs: Long) {
        stop()
        duration = durationMs
        endTime = SystemClock.elapsedRealtime() + durationMs
        state = State.RUNNING
        notificationManager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.glyph_timer_title),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        notify(
            context.getString(R.string.glyph_timer_running),
            System.currentTimeMillis() + durationMs,
            R.string.glyph_timer_cancel,
        )
        alarmManager.setExactAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            endTime,
            TAG,
            context.mainExecutor,
            alarmListener,
        )
        manager.setEffect(config.lightTimer, START_EFFECT, builtIn = true)
        handler.postDelayed(tick, START_EFFECT_MS)
    }

    fun stop() {
        alarmManager.cancel(alarmListener)
        handler.removeCallbacks(tick)
        handler.removeCallbacks(blink)
        handler.removeCallbacks(timeout)
        ringtone?.stop()
        ringtone = null
        manager.clear(config.lightTimer)
        notificationManager.cancel(NOTIFICATION_ID)
        state = State.IDLE
    }

    private fun ring() {
        state = State.RINGING
        handler.removeCallbacks(tick)
        blinkOn = false
        blink.run()
        if (!settings.isTimerAlarmMuted) {
            ringtone =
                RingtoneManager.getRingtone(
                        context,
                        RingtoneManager.getActualDefaultRingtoneUri(
                            context,
                            RingtoneManager.TYPE_ALARM,
                        ),
                    )
                    ?.apply {
                        audioAttributes =
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ALARM)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        isLooping = true
                        play()
                    }
        }
        notify(context.getString(R.string.glyph_timer_finished), null, R.string.glyph_timer_dismiss)
        manager.stayAwake(RING_TIMEOUT_MS)
        handler.postDelayed(timeout, RING_TIMEOUT_MS)
    }

    private fun notify(text: String, countdownTo: Long?, actionLabel: Int) {
        val stopIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, StopReceiver::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val builder =
            Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_glyph_timer)
                .setContentTitle(context.getString(R.string.glyph_timer_title))
                .setContentText(text)
                .setOngoing(true)
                .setCategory(Notification.CATEGORY_ALARM)
                .addAction(
                    Notification.Action.Builder(null, context.getString(actionLabel), stopIntent)
                        .build(),
                )
        if (countdownTo != null) {
            builder.setWhen(countdownTo).setUsesChronometer(true).setChronometerCountDown(true)
        }
        notificationManager.notify(NOTIFICATION_ID, builder.build())
    }

    class StopReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            getInstance(context).stop()
        }
    }

    companion object {
        private const val TAG = "GlyphTimer"

        private const val CHANNEL_ID = "glyph_timer"
        private const val NOTIFICATION_ID = 1

        private const val PROGRESS_SCALE = 10000.0
        private const val START_EFFECT = 1
        private const val START_EFFECT_MS = 400L
        private const val TICK_MS = 1000L
        private const val BLINK_MS = 500L
        private const val RING_TIMEOUT_MS = 60 * 1000L

        @Volatile private var instance: GlyphTimer? = null

        fun getInstance(context: Context): GlyphTimer =
            instance
                ?: synchronized(this) {
                    instance ?: GlyphTimer(context.applicationContext).also { instance = it }
                }
    }
}
