/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import android.nfc.NfcOemExtension
import android.nfc.OemLogItems
import android.nfc.Tag
import android.nfc.cardemulation.ApduServiceInfo
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.function.Consumer

class NfcGlyph(
    private val context: Context,
    private val manager: GlyphManager,
    private val config: GlyphConfig,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val clearLight = Runnable { manager.clear(config.lightNfc) }
    private var extension: NfcOemExtension? = null
    private var started = false

    private val callback =
        object : NfcOemExtension.Callback {
            override fun onTagDispatch(isSkipped: Consumer<Boolean>) {
                isSkipped.accept(false)
                show(config.nfcTagEffect)
            }

            override fun onHceEventReceived(action: Int) {
                if (action == NfcOemExtension.HCE_ACTIVATE) show(config.nfcPayEffect)
            }

            override fun onApplyRouting(isSkipped: Consumer<Boolean>) = isSkipped.accept(false)

            override fun onNdefRead(isSkipped: Consumer<Boolean>) = isSkipped.accept(false)

            override fun onEnableRequested(isAllowed: Consumer<Boolean>) = isAllowed.accept(true)

            override fun onDisableRequested(isAllowed: Consumer<Boolean>) = isAllowed.accept(true)

            override fun onRoutingChanged(isCommitRoutingSkipped: Consumer<Boolean>) =
                isCommitRoutingSkipped.accept(false)

            override fun onGetOemAppSearchIntent(
                packages: List<String>,
                intentConsumer: Consumer<Intent>,
            ) =
                intentConsumer.accept(
                    Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${packages[0]}")),
                )

            override fun onNdefMessage(
                tag: Tag,
                message: NdefMessage,
                hasOemExecutableContent: Consumer<Boolean>,
            ) = hasOemExecutableContent.accept(false)

            override fun onExtractOemPackages(
                message: NdefMessage,
                packageConsumer: Consumer<List<String>>,
            ) = packageConsumer.accept(emptyList())

            override fun onTagConnected(connected: Boolean) {}

            override fun onStateUpdated(state: Int) {}

            override fun onBootStarted() {}

            override fun onEnableStarted() {}

            override fun onDisableStarted() {}

            override fun onBootFinished(status: Int) {}

            override fun onEnableFinished(status: Int) {}

            override fun onDisableFinished(status: Int) {}

            override fun onReaderOptionChanged(enabled: Boolean) {}

            override fun onCardEmulationActivated(isActivated: Boolean) {}

            override fun onRfFieldDetected(isActive: Boolean) {}

            override fun onRfDiscoveryStarted(isDiscoveryStarted: Boolean) {}

            override fun onEeListenActivated(isActivated: Boolean) {}

            override fun onEeUpdated() {}

            override fun onLaunchHceAppChooserActivity(
                selectedAid: String,
                services: List<ApduServiceInfo>,
                failedComponent: ComponentName,
                category: String,
            ) {}

            override fun onLaunchHceTapAgainDialog(service: ApduServiceInfo, category: String) {}

            override fun onRoutingTableFull() {}

            override fun onLogEventNotified(item: OemLogItems) {}
        }

    fun start() {
        if (started) return
        val nfcExtension = NfcAdapter.getDefaultAdapter(context)?.nfcOemExtension ?: return
        started = true
        try {
            nfcExtension.registerCallback(context.mainExecutor, callback)
            extension = nfcExtension
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to register NFC callback", e)
            runCatching { nfcExtension.unregisterCallback(callback) }
            started = false
        }
    }

    fun stop() {
        started = false
        extension?.let { runCatching { it.unregisterCallback(callback) } }
        extension = null
        handler.removeCallbacks(clearLight)
        manager.clear(config.lightNfc)
    }

    private fun show(effect: Int) {
        manager.setEffect(config.lightNfc, effect, builtIn = true)
        handler.removeCallbacks(clearLight)
        handler.postDelayed(clearLight, config.nfcDurationMs)
        manager.stayAwake(config.nfcDurationMs)
    }

    companion object {
        private const val TAG = "NfcGlyph"
    }
}
