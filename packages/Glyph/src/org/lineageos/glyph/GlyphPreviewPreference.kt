/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.view.children
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.android.settingslib.widget.GroupSectionDividerMixin

class GlyphPreviewPreference(context: Context, attrs: AttributeSet?) :
    Preference(context, attrs), GroupSectionDividerMixin {
    private val config = GlyphConfig(context)
    private val settings = GlyphSettings(context)

    private val animationMs =
        context.resources.getInteger(android.R.integer.config_shortAnimTime).toLong()

    private var device: ViewGroup? = null

    init {
        layoutResource = R.layout.glyph_preview
        isSelectable = false
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        holder.isDividerAllowedAbove = false
        holder.isDividerAllowedBelow = false

        val container = holder.findViewById(R.id.glyph_preview) as ViewGroup
        if (container.childCount == 0) {
            LayoutInflater.from(context).inflate(R.layout.glyph_preview_device, container, true)
        }
        device = container.getChildAt(0) as? ViewGroup
        device?.let { device ->
            (device.layoutParams as? FrameLayout.LayoutParams)?.gravity = Gravity.CENTER
            device.children.forEach { it.alpha = ledAlpha() }
        }
    }

    fun update(animate: Boolean = true) {
        val alpha = ledAlpha()
        device?.children?.forEach {
            it.animate().cancel()
            if (animate) it.animate().alpha(alpha).setDuration(animationMs) else it.alpha = alpha
        }
    }

    private fun ledAlpha() =
        if (settings.isEnabled) {
            maxOf(settings.brightness.toFloat() / config.brightnessMax, MIN_ALPHA)
        } else {
            MIN_ALPHA
        }

    companion object {
        private const val MIN_ALPHA = 0.12f
    }
}
