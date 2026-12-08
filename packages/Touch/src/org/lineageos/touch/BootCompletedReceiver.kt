/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.touch

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Process

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!Process.myUserHandle().isSystem) return
        context.startService(Intent(context, EdgeRejectionService::class.java))
    }
}
