/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.dirac

import android.app.Service
import android.content.Intent
import android.os.IBinder

class DiracService : Service() {
    private lateinit var controller: DiracController

    override fun onCreate() {
        super.onCreate()
        controller = DiracController(this).apply { start() }
    }

    override fun onDestroy() {
        controller.stop()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null
}
