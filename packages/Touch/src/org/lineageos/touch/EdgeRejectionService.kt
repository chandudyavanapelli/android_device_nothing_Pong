/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.touch

import android.app.Service
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.IBinder
import android.os.RemoteException
import android.os.ServiceManager
import android.util.Log
import android.view.Display
import vendor.nothing.hardware.touch.IEdgeRejection

class EdgeRejectionService : Service() {
    private lateinit var displayManager: DisplayManager
    private var rotation: Int? = null

    private val displayListener =
        object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit

            override fun onDisplayRemoved(displayId: Int) = Unit

            override fun onDisplayChanged(displayId: Int) {
                if (displayId == Display.DEFAULT_DISPLAY) update()
            }
        }

    override fun onCreate() {
        super.onCreate()
        displayManager = getSystemService(DisplayManager::class.java)!!
        displayManager.registerDisplayListener(displayListener, null)
        update()
    }

    override fun onDestroy() {
        displayManager.unregisterDisplayListener(displayListener)
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    private fun update() {
        val newRotation = displayManager.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: return
        if (newRotation == rotation) return
        val service =
            IEdgeRejection.Stub.asInterface(ServiceManager.waitForDeclaredService(SERVICE_NAME))
                ?: return
        try {
            service.setRotation(newRotation)
            rotation = newRotation
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to set rotation", e)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to set rotation", e)
        }
    }

    companion object {
        private const val TAG = "EdgeRejectionService"

        private val SERVICE_NAME = "${IEdgeRejection.DESCRIPTOR}/default"
    }
}
