/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.nothing.thirdparty

import android.app.ActivityManager
import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.IBinder
import android.os.RemoteException
import android.util.Log
import android.util.SparseArray
import org.lineageos.glyph.IGlyphController

class GlyphService : Service() {
    private lateinit var activityManager: ActivityManager
    private lateinit var converter: FrameConverter

    private val clients = SparseArray<Client>()
    private var controller: IGlyphController? = null
    private var sessionOwner = -1

    private class Client(var targetDevice: String?) {
        var sessionOpen = false
    }

    private val connection =
        object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                synchronized(clients) { controller = IGlyphController.Stub.asInterface(service) }
            }

            override fun onServiceDisconnected(name: ComponentName) {
                synchronized(clients) { controller = null }
            }
        }

    private val uidListener =
        ActivityManager.OnUidImportanceListener { uid, importance ->
            if (importance != ActivityManager.RunningAppProcessInfo.IMPORTANCE_GONE) {
                return@OnUidImportanceListener
            }
            synchronized(clients) {
                clients[uid]?.let { closeSessionLocked(uid, it) }
                clients.remove(uid)
            }
        }

    private val binder =
        object : IGlyphService.Stub() {
            override fun setFrameColors(colors: IntArray) {
                val uid = Binder.getCallingUid()
                synchronized(clients) {
                    val client = clients[uid]?.takeIf { it.sessionOpen } ?: return
                    val frame = converter.toNative(colors, client.targetDevice)
                    if (frame == null) {
                        Log.w(TAG, "Dropping frame with ${colors.size} zones from uid $uid")
                        return
                    }
                    sessionOwner = uid
                    call { setFrame(frame) }
                }
            }

            override fun openSession() {
                synchronized(clients) { clientLocked(Binder.getCallingUid()).sessionOpen = true }
            }

            override fun closeSession() {
                val uid = Binder.getCallingUid()
                synchronized(clients) { clients[uid]?.let { closeSessionLocked(uid, it) } }
            }

            override fun register(targetDevice: String?) =
                targetDevice != null && registerClient(targetDevice)

            override fun registerSDK(key: String?, targetDevice: String?) =
                targetDevice != null && registerClient(targetDevice)

            override fun registerMatrixSDK(key: String?) = registerClient(null)

            override fun setMatrixColors(colors: IntArray) {}

            override fun setGlyphMatrixTimeout(enable: Boolean) {}

            override fun setAppMatrixColors(colors: IntArray) {}

            override fun closeAppMatrix() {}
        }

    override fun onCreate() {
        super.onCreate()
        activityManager = getSystemService(ActivityManager::class.java)!!
        converter = FrameConverter(this)
        activityManager.addOnUidImportanceListener(
            uidListener,
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_GONE,
        )
        bindService(
            Intent().setComponent(GLYPH_CONTROLLER),
            connection,
            BIND_AUTO_CREATE or BIND_IMPORTANT,
        )
    }

    override fun onDestroy() {
        activityManager.removeOnUidImportanceListener(uidListener)
        synchronized(clients) {
            for (i in 0 until clients.size()) {
                closeSessionLocked(clients.keyAt(i), clients.valueAt(i))
            }
            clients.clear()
        }
        unbindService(connection)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    private fun registerClient(targetDevice: String?): Boolean {
        synchronized(clients) { clientLocked(Binder.getCallingUid()).targetDevice = targetDevice }
        return true
    }

    private fun clientLocked(uid: Int): Client =
        clients[uid] ?: Client(null).also { clients.put(uid, it) }

    private fun closeSessionLocked(uid: Int, client: Client) {
        client.sessionOpen = false
        if (sessionOwner == uid) {
            sessionOwner = -1
            call { clearFrame() }
        }
    }

    private fun call(action: IGlyphController.() -> Unit) {
        try {
            controller?.action()
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to reach the Glyph controller", e)
        }
    }

    companion object {
        private const val TAG = "GlyphService"

        private val GLYPH_CONTROLLER =
            ComponentName("org.lineageos.glyph", "org.lineageos.glyph.GlyphService")
    }
}
