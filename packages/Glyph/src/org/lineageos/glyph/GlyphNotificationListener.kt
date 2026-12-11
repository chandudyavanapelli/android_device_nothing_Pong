/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.SharedPreferences
import android.media.AudioManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class GlyphNotificationListener :
    NotificationListenerService(), SharedPreferences.OnSharedPreferenceChangeListener {
    private lateinit var manager: GlyphManager
    private lateinit var config: GlyphConfig
    private lateinit var settings: GlyphSettings
    private lateinit var audioManager: AudioManager
    private lateinit var pulse: PulseAnimation
    private lateinit var reverseCharging: ReverseChargingGlyph
    private lateinit var haptics: GlyphHaptics

    private val essentialKeys = mutableSetOf<String>()
    private var progressKey: String? = null

    override fun onListenerConnected() {
        manager = GlyphManager.getInstance(this)
        config = GlyphConfig(this)
        settings = GlyphSettings(this)
        audioManager = getSystemService(AudioManager::class.java)!!
        pulse = PulseAnimation(manager, config, config.lightNotification)
        reverseCharging = ReverseChargingGlyph(manager, config)
        haptics = GlyphHaptics(this)
        settings.prefs.registerOnSharedPreferenceChangeListener(this)
        activeNotifications?.forEach { update(it, alert = false) }
    }

    override fun onListenerDisconnected() {
        settings.prefs.unregisterOnSharedPreferenceChangeListener(this)
        pulse.stop()
        reverseCharging.stop()
        essentialKeys.clear()
        manager.clear(config.lightEssential)
        progressKey = null
        manager.clear(config.lightThirdParty)
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
        when (key) {
            GlyphSettings.KEY_ESSENTIAL_PACKAGES -> {
                val packages = settings.essentialPackages
                val active = activeNotifications.orEmpty().associateBy { it.key }
                essentialKeys.removeAll { active[it]?.packageName !in packages }
                if (essentialKeys.isEmpty()) manager.clear(config.lightEssential)
            }
            GlyphSettings.KEY_ENABLE,
            GlyphSettings.KEY_PROGRESS,
            GlyphSettings.KEY_PROGRESS_PACKAGES ->
                activeNotifications?.forEach { update(it, alert = false) }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) {
        val ranking = Ranking()
        val alerting =
            rankingMap.getRanking(sbn.key, ranking) &&
                ranking.matchesInterruptionFilter() &&
                ranking.importance >= NotificationManager.IMPORTANCE_DEFAULT
        if (alerting && isNewAlert(sbn) && vibratesByDefault(ranking.channel)) {
            haptics.playNotification(ranking.channel.sound)
        }
        update(sbn, alerting)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (isPowerShare(sbn)) reverseCharging.stop()
        if (essentialKeys.remove(sbn.key) && essentialKeys.isEmpty()) {
            manager.clear(config.lightEssential)
        }
        if (sbn.key == progressKey) clearProgress()
    }

    private fun update(sbn: StatusBarNotification, alert: Boolean) {
        if (isPowerShare(sbn) && config.hasReverseCharging) reverseCharging.start()
        if (!settings.isEnabled) return

        if (alert && isNewAlert(sbn)) {
            if (sbn.packageName in settings.essentialPackages && essentialKeys.add(sbn.key)) {
                manager.setFrame(config.lightEssential, config.essentialFrame)
            }
            if (isSilent()) pulse.start(NOTIFICATION_PULSES)
        }

        if (settings.isProgressEnabled && sbn.packageName in settings.progressPackages) {
            showProgress(sbn)
        } else if (sbn.key == progressKey) {
            clearProgress()
        }
    }

    private fun showProgress(sbn: StatusBarNotification) {
        val extras = sbn.notification.extras
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX)
        if (max <= 0 || extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)) {
            if (sbn.key == progressKey) clearProgress()
            return
        }
        val progress = extras.getInt(Notification.EXTRA_PROGRESS).coerceIn(0, max)

        val frame = IntArray(config.zoneCount)
        val lit = Math.round(progress * config.progressZones.size.toFloat() / max)
        config.progressZones.take(lit).forEach { frame[it] = MAX_LEVEL }
        config.progressIndicatorZones.forEach { frame[it] = MAX_LEVEL }
        progressKey = sbn.key
        manager.setFrame(config.lightThirdParty, frame)
    }

    private fun clearProgress() {
        progressKey = null
        manager.clear(config.lightThirdParty)
    }

    private fun isNewAlert(sbn: StatusBarNotification): Boolean {
        val flags = sbn.notification.flags
        return !sbn.isOngoing &&
            flags and Notification.FLAG_ONLY_ALERT_ONCE == 0 &&
            flags and Notification.FLAG_GROUP_SUMMARY == 0
    }

    // Channels with their own pattern keep it, like stock.
    private fun vibratesByDefault(channel: NotificationChannel): Boolean {
        if (channel.vibrationPattern != null) return false
        return when (audioManager.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> channel.shouldVibrate()
            AudioManager.RINGER_MODE_VIBRATE -> channel.shouldVibrate() || channel.sound != null
            else -> false
        }
    }

    // The PowerShare tile keeps this notification posted while sharing is enabled.
    private fun isPowerShare(sbn: StatusBarNotification) =
        sbn.packageName == SYSTEMUI_PACKAGE && sbn.notification.channelId == POWERSHARE_CHANNEL

    private fun isSilent() =
        audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL ||
            audioManager.getStreamVolume(AudioManager.STREAM_NOTIFICATION) == 0

    companion object {
        private const val NOTIFICATION_PULSES = 2
        private const val SYSTEMUI_PACKAGE = "com.android.systemui"
        private const val POWERSHARE_CHANNEL = "powershare"
        private const val MAX_LEVEL = 4095
    }
}
