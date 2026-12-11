/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.media.MediaMetadataRetriever
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import java.io.File

// Plays the RichTap haptics stock made for each of its ringtones and notification sounds.
class GlyphHaptics(private val context: Context) {
    private val vibrator = context.getSystemService(Vibrator::class.java)!!

    private val ringtoneObserver =
        object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                armRingtone()
            }
        }

    fun start() {
        context.contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.RINGTONE),
            false,
            ringtoneObserver,
        )
        armRingtone()
    }

    fun stop() {
        context.contentResolver.unregisterContentObserver(ringtoneObserver)
        vibrate(PersistableBundle().apply { putString(KEY_RINGTONE, "") }, ARM_ATTRIBUTES)
    }

    fun playNotification(sound: Uri?) {
        val name = resourceName(sound, NOTIFICATION_DIR, NOTIFICATION_FALLBACK) ?: return
        vibrate(PersistableBundle().apply { putString(KEY_HE, name) }, NOTIFICATION_ATTRIBUTES)
    }

    // The HAL plays it in place of Telecom's ring vibration, which can't be replaced from here.
    private fun armRingtone() {
        val uri =
            RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
        val bundle =
            PersistableBundle().apply {
                putString(KEY_RINGTONE, resourceName(uri, RINGTONE_DIR, null).orEmpty())
                putInt(KEY_RINGTONE_PERIOD, durationMs(uri))
            }
        vibrate(bundle, ARM_ATTRIBUTES)
    }

    private fun vibrate(bundle: PersistableBundle, attributes: VibrationAttributes) {
        try {
            vibrator.vibrate(VibrationEffect.createVendorEffect(bundle), attributes)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to send vendor effect", e)
        }
    }

    private fun resourceName(sound: Uri?, dir: String, fallback: String?): String? {
        if (sound == null || sound.toString().endsWith(NO_VIBRATE)) return null
        val uri =
            if (RingtoneManager.isDefault(sound)) {
                RingtoneManager.getActualDefaultRingtoneUri(
                    context,
                    RingtoneManager.getDefaultType(sound),
                ) ?: return null
            } else {
                sound
            }

        val name = title(uri)?.lowercase()?.replace(' ', '_')
        if (name != null && File("$RESOURCE_DIR/$dir/$name.he").exists()) return "$dir/$name"
        return fallback.takeIf { isInternal(uri) }
    }

    private fun title(uri: Uri): String? =
        try {
            context.contentResolver
                .query(uri, arrayOf(MediaStore.MediaColumns.TITLE), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (e: RuntimeException) {
            null
        }

    private fun durationMs(uri: Uri?): Int {
        if (uri == null) return 0
        return try {
            MediaMetadataRetriever().use {
                it.setDataSource(context, uri)
                it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toInt() ?: 0
            }
        } catch (e: RuntimeException) {
            0
        }
    }

    private fun isInternal(uri: Uri) =
        uri.scheme == ContentResolver.SCHEME_CONTENT &&
            uri.authority == MediaStore.AUTHORITY &&
            uri.pathSegments.firstOrNull() == MediaStore.VOLUME_INTERNAL

    companion object {
        private const val TAG = "GlyphHaptics"

        private const val RESOURCE_DIR = "/vendor/etc/richtapresources"
        private const val RINGTONE_DIR = "ringtone"
        private const val NOTIFICATION_DIR = "notification"
        private const val NOTIFICATION_FALLBACK = "common_notification1"
        private const val NO_VIBRATE = "vibrate=0"

        private const val KEY_HE = "he"
        private const val KEY_RINGTONE = "ringtone"
        private const val KEY_RINGTONE_PERIOD = "ringtone_period_ms"

        private val NOTIFICATION_ATTRIBUTES =
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION)

        // Arming only reaches the HAL through a vibration, which must not be dropped.
        private val ARM_ATTRIBUTES =
            VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_RINGTONE)
                .setFlags(
                    VibrationAttributes.FLAG_BYPASS_INTERRUPTION_POLICY or
                        VibrationAttributes.FLAG_BYPASS_USER_VIBRATION_INTENSITY_OFF
                )
                .build()
    }
}
