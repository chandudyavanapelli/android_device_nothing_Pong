/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.app.Notification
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

    private val seenKeys = mutableSetOf<String>()
    private val essentialKeys = mutableSetOf<String>()
    private var progressKey: String? = null

    override fun onListenerConnected() {
        manager = GlyphManager.getInstance(this)
        config = GlyphConfig(this)
        settings = GlyphSettings(this)
        audioManager = getSystemService(AudioManager::class.java)!!
        pulse = PulseAnimation(manager, config, config.lightNotification)
        reverseCharging = ReverseChargingGlyph(manager, config)
        settings.prefs.registerOnSharedPreferenceChangeListener(this)
        activeNotifications?.forEach { update(it, alert = false) }
    }

    override fun onListenerDisconnected() {
        if (!::settings.isInitialized) return
        settings.prefs.unregisterOnSharedPreferenceChangeListener(this)
        pulse.stop()
        reverseCharging.stop()
        seenKeys.clear()
        essentialKeys.clear()
        manager.clear(config.lightEssential)
        clearProgress()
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
        update(sbn, alerting)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (isPowerShare(sbn)) reverseCharging.stop()
        seenKeys.remove(sbn.key)
        if (essentialKeys.remove(sbn.key) && essentialKeys.isEmpty()) {
            manager.clear(config.lightEssential)
        }
        if (sbn.key == progressKey) clearProgress()
    }

    private fun update(sbn: StatusBarNotification, alert: Boolean) {
        if (isPowerShare(sbn) && config.hasReverseCharging) reverseCharging.start()
        val seen = !seenKeys.add(sbn.key)
        if (!settings.isEnabled) return
        val notification = sbn.notification
        val isUpdate = seen && notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0
        val isSummary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0

        if (alert && !sbn.isOngoing && !isUpdate && !isSummary) {
            if (sbn.packageName in settings.essentialPackages && essentialKeys.add(sbn.key)) {
                manager.setFrame(config.lightEssential, config.essentialFrame)
            }
            if (isSilent() && !isMuted(notification)) pulse.start(NOTIFICATION_PULSES)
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
        config.progressZones.take(lit).forEach { frame[it] = GlyphManager.MAX_LEVEL }
        config.progressIndicatorZones.forEach { frame[it] = GlyphManager.MAX_LEVEL }
        progressKey = sbn.key
        manager.setFrame(config.lightThirdParty, frame, this)
    }

    private fun clearProgress() {
        progressKey = null
        manager.clear(config.lightThirdParty, this)
    }

    private fun isPowerShare(sbn: StatusBarNotification) =
        sbn.packageName == SYSTEMUI_PACKAGE && sbn.notification.channelId == POWERSHARE_CHANNEL

    private fun isSilent() = audioManager.isStreamSilent(AudioManager.STREAM_NOTIFICATION)

    private fun isMuted(notification: Notification) =
        notification.isSilent || notification.suppressAlertingDueToGrouping()

    companion object {
        private const val NOTIFICATION_PULSES = 2
        private const val SYSTEMUI_PACKAGE = "com.android.systemui"
        private const val POWERSHARE_CHANNEL = "powershare"
    }
}
