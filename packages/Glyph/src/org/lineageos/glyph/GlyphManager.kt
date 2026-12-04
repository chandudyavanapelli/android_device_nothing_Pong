/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.Context
import android.os.IBinder
import android.os.PowerManager
import android.os.RemoteException
import android.os.ServiceManager
import android.os.SystemClock
import android.util.Log
import vendor.hardware.light.ILightsExtension

class GlyphManager private constructor(context: Context) {
    private val config = GlyphConfig(context)

    private sealed interface State

    private class Effect(val value: Long) : State

    private class Frame(val colors: IntArray) : State

    private val states = mutableMapOf<Int, State>()
    private val owners = mutableMapOf<Int, Any>()
    private val standaloneStates = mutableMapOf<Int, Int>()
    private var shownLight: Int? = null
    private var brightness = config.brightnessDefault
    private var suppressed = false

    private val wakeLock =
        context
            .getSystemService(PowerManager::class.java)!!
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG)
            .apply { setReferenceCounted(false) }

    private var wakeLockUntil = 0L

    private var extension: ILightsExtension? = null
    private var initialized = false

    // The HAL state is (value << 2) | (builtIn << 1) | on, builtIn selecting one of its effects.
    @Synchronized
    fun setEffect(light: Int, value: Int = 0, builtIn: Boolean = false, on: Boolean = true) {
        val flags = (if (builtIn) 0b10L else 0L) or (if (on) 0b01L else 0L)
        request(light, Effect((value.toLong() shl 2) or flags))
    }

    @Synchronized
    fun setFrame(light: Int, colors: IntArray, owner: Any? = null) {
        if (owner != null) owners[light] = owner else owners.remove(light)
        request(light, Frame(colors))
    }

    // An owner only clears the frame it set last, so users sharing a light keep each other's.
    @Synchronized
    fun clear(light: Int, owner: Any? = null) {
        if (owner != null && owners[light] !== owner) return
        owners.remove(light)
        val state = states.remove(light) ?: return
        if (shownLight == light) {
            turnOff(light, state)
            shownLight = null
            showTop()
        }
    }

    @Synchronized fun isActive(light: Int) = states.containsKey(light)

    // Delayed clears do not run while suspended, which would leave the light on.
    @Synchronized
    fun stayAwake(durationMs: Long) {
        val now = SystemClock.elapsedRealtime()
        wakeLockUntil = maxOf(wakeLockUntil, now + durationMs + WAKE_LOCK_MARGIN_MS)
        wakeLock.acquire(wakeLockUntil - now)
    }

    @Synchronized
    fun setStandalone(light: Int, brightness: Int) {
        if (standaloneStates.put(light, brightness) == brightness) return
        sendStandalone(light, 1, brightness)
    }

    @Synchronized
    fun clearStandalone(light: Int) {
        if (standaloneStates.remove(light) == null) return
        sendStandalone(light, 0, 0)
    }

    @Synchronized
    fun setBrightness(value: Int) {
        if (brightness == value) return
        brightness = value
        val light = shownLight?.takeIf { it != config.lightTorch } ?: return
        states[light]?.let { send(light, it) }
    }

    @Synchronized
    fun setSuppressed(value: Boolean) {
        if (suppressed == value) return
        suppressed = value
        if (topLight() == shownLight) return
        shownLight?.let { shown -> states[shown]?.let { turnOff(shown, it) } }
        shownLight = null
        showTop()
    }

    private fun request(light: Int, state: State) {
        states[light] = state
        val top = topLight()
        if (top == shownLight) {
            if (top == light) send(light, state)
            return
        }
        shownLight?.let { shown -> states[shown]?.let { turnOff(shown, it) } }
        shownLight = null
        showTop()
    }

    private fun showTop() {
        val top = topLight() ?: return
        shownLight = top
        states[top]?.let { send(top, it) }
    }

    private fun topLight(): Int? =
        states.keys.filter { !suppressed || it == config.lightTorch }.minByOrNull { priorityOf(it) }

    private fun priorityOf(light: Int): Int {
        val index = config.lightPriority.indexOf(light)
        return if (index < 0) Int.MAX_VALUE else index
    }

    private fun send(light: Int, state: State) {
        val hal = getExtension() ?: return
        try {
            when (state) {
                is Effect -> hal.setLightExtensionState(light, state.value, brightnessOf(light))
                is Frame -> hal.setLightFrame(light, true, state.colors, brightnessOf(light))
            }
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to set light $light", e)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to set light $light", e)
        }
    }

    // Like stock, the torch stays at the maximum brightness whatever the user setting.
    private fun brightnessOf(light: Int) =
        if (light == config.lightTorch) config.brightnessMax else brightness

    private fun turnOff(light: Int, state: State) {
        val hal = getExtension() ?: return
        try {
            when (state) {
                is Effect -> hal.setLightExtensionState(light, 0, 0)
                is Frame -> hal.setLightFrame(light, false, IntArray(state.colors.size), brightness)
            }
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to turn off light $light", e)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to turn off light $light", e)
        }
    }

    private fun sendStandalone(light: Int, state: Long, brightness: Int) {
        val hal = getExtension() ?: return
        try {
            hal.setLightExtensionState(light, state, brightness)
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to set light $light", e)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to set light $light", e)
        }
    }

    private fun getExtension(): ILightsExtension? {
        extension?.let {
            return it
        }
        val lights = ServiceManager.waitForDeclaredService(LIGHTS_SERVICE)
        if (lights == null) {
            Log.e(TAG, "$LIGHTS_SERVICE is not declared")
            return null
        }
        return try {
            val binder: IBinder? = lights.extension
            if (binder == null) {
                Log.e(TAG, "$LIGHTS_SERVICE has no extension")
                null
            } else {
                binder.linkToDeath({ onHalDied() }, 0)
                ILightsExtension.Stub.asInterface(binder).also {
                    extension = it
                    if (!initialized) {
                        initialized = true
                        turnOffAll(it)
                    }
                }
            }
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to get the lights extension", e)
            null
        }
    }

    private fun turnOffAll(hal: ILightsExtension) {
        try {
            (config.lightPriority.toSet() + config.lightRecording).forEach {
                hal.setLightExtensionState(it, 0, 0)
                hal.setLightFrame(it, false, IntArray(config.zoneCount), 0)
            }
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to turn off the lights", e)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to turn off the lights", e)
        }
    }

    @Synchronized
    private fun onHalDied() {
        Log.w(TAG, "Lights HAL died")
        extension = null
        shownLight = null
        showTop()
        standaloneStates.forEach { (light, brightness) -> sendStandalone(light, 1, brightness) }
    }

    companion object {
        private const val TAG = "GlyphManager"

        private const val LIGHTS_SERVICE = "android.hardware.light.ILights/default"

        private const val WAKE_LOCK_MARGIN_MS = 100L

        const val MAX_LEVEL = 4095

        @Volatile private var instance: GlyphManager? = null

        fun getInstance(context: Context): GlyphManager =
            instance
                ?: synchronized(this) {
                    instance ?: GlyphManager(context.applicationContext).also { instance = it }
                }
    }
}
