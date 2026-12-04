/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.dirac

import android.media.audiofx.AudioEffect
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.UUID

class DiracEffect : AudioEffect(EFFECT_TYPE_NULL, DIRAC_UUID, 0, OUTPUT_MIX_SESSION) {
    fun setConfig(name: String) {
        command(CMD_SET_CONFIG, "$name\u0000".toByteArray(StandardCharsets.US_ASCII))
    }

    fun setParam(id: Int, value: Float) {
        command(CMD_SET_PARAM, ByteBuffer.allocate(8).putInt(id).putFloat(value).array())
    }

    private fun command(code: Int, data: ByteArray) {
        checkStatus(setParameter(code, data))
    }

    companion object {
        private val DIRAC_UUID = UUID.fromString("ae737c63-f2c0-5457-909e-1e940c91b67b")
        private const val OUTPUT_MIX_SESSION = 0

        private const val CMD_SET_CONFIG = 0x10012de0
        private const val CMD_SET_PARAM = 0x10012de1

        const val PARAM_VOLUME = 5
        const val PARAM_ENABLE = 6
    }
}
