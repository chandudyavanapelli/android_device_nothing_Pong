/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.util.zip.DataFormatException
import java.util.zip.Inflater

class GlyphComposition
private constructor(
    private val zoneCount: Int,
    private val levels: ShortArray,
    audioDurationMs: Long,
) {
    private val frameCount = levels.size / zoneCount

    val durationMs = if (audioDurationMs > 0) audioDurationMs else (frameCount * FRAME_MS).toLong()

    fun frameAt(positionMs: Long): IntArray {
        val index = (positionMs / FRAME_MS).toInt()
        if (index >= frameCount) return IntArray(zoneCount)
        return IntArray(zoneCount) { levels[index * zoneCount + it].toInt() }
    }

    companion object {
        const val FRAME_MS = 16.666f

        private const val COMPOSER = "Glyph Composer"

        private const val MAX_FRAMES = 10 * 60 * 60
        private const val MAX_DATA_SIZE = 8 shl 20

        fun load(context: Context, uri: Uri, config: GlyphConfig): GlyphComposition? {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val composer =
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER)
                if (composer?.contains(COMPOSER) != true) return null
                val author =
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_AUTHOR)
                        ?: return null
                val durationMs =
                    retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: 0
                return decode(author, durationMs, config)
            } finally {
                retriever.release()
            }
        }

        private fun decode(
            author: String,
            durationMs: Long,
            config: GlyphConfig,
        ): GlyphComposition? {
            if (author.length > MAX_DATA_SIZE) return null
            val data =
                try {
                    Base64.decode(author, Base64.NO_PADDING)
                } catch (e: IllegalArgumentException) {
                    return null
                }
            val rows = inflate(data)?.lines()?.filter { it.isNotBlank() }
            if (rows.isNullOrEmpty() || rows.size > MAX_FRAMES) return null

            val columns = cells(rows[0]).size
            val map =
                if (columns in config.compositionZoneCounts) {
                    null
                } else {
                    config.frameMaps.firstOrNull { it.zoneCount == columns } ?: return null
                }
            val zoneCount = if (map != null) config.zoneCount else columns
            val levels = ShortArray(rows.size * zoneCount)
            val frame = IntArray(columns)
            rows.forEachIndexed { row, line ->
                val cells = cells(line)
                if (cells.size != columns) return null
                for (i in 0 until columns) {
                    val level = cells[i].toIntOrNull() ?: return null
                    frame[i] = level.coerceIn(0, GlyphManager.MAX_LEVEL)
                }
                val native = map?.toNative(frame, zoneCount) ?: frame
                for (zone in 0 until zoneCount) {
                    levels[row * zoneCount + zone] = native[zone].toShort()
                }
            }
            return GlyphComposition(zoneCount, levels, durationMs)
        }

        private fun cells(line: String) =
            line.split(',').map { it.trim() }.filter { it.isNotEmpty() }

        private fun inflate(data: ByteArray): String? {
            val inflater = Inflater()
            try {
                inflater.setInput(data)
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (!inflater.finished()) {
                    val count = inflater.inflate(buffer)
                    if (count == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                        return null
                    }
                    output.write(buffer, 0, count)
                    if (output.size() > MAX_DATA_SIZE) return null
                }
                return output.toString(Charsets.UTF_8)
            } catch (e: DataFormatException) {
                return null
            } finally {
                inflater.end()
            }
        }
    }
}
