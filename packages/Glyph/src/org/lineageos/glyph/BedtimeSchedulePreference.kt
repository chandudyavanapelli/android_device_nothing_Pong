/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.glyph

import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import android.util.AttributeSet
import android.widget.TextView
import android.widget.ToggleButton
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import java.util.Calendar

class BedtimeSchedulePreference(context: Context, attrs: AttributeSet?) :
    Preference(context, attrs) {
    private val settings = GlyphSettings(context)

    init {
        layoutResource = R.layout.glyph_bedtime_schedule
        isSelectable = false
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        holder.isDividerAllowedAbove = false
        holder.isDividerAllowedBelow = false

        val start = settings.bedtimeStart
        val end = settings.bedtimeEnd
        bindTime(
            holder.findViewById(R.id.start_time) as TextView,
            R.string.glyph_bedtime_start_title,
            GlyphSettings.KEY_BEDTIME_START,
            start,
        )
        bindTime(
            holder.findViewById(R.id.end_time) as TextView,
            R.string.glyph_bedtime_end_title,
            GlyphSettings.KEY_BEDTIME_END,
            end,
        )
        val duration = Math.floorMod(end - start - 1, MINUTES_PER_DAY) + 1
        (holder.findViewById(R.id.schedule_duration) as TextView).text =
            context.getString(R.string.glyph_bedtime_duration, duration / 60, duration % 60)

        val days = settings.bedtimeDays
        val calendar = Calendar.getInstance()
        BedtimeSettingsFragment.weekDays().forEachIndexed { i, day ->
            calendar.set(Calendar.DAY_OF_WEEK, day)
            val label = DateFormat.format("EEEEE", calendar)
            (holder.findViewById(DAY_IDS[i]) as ToggleButton).apply {
                setOnCheckedChangeListener(null)
                textOn = label
                textOff = label
                contentDescription = DateFormat.format("EEEE", calendar)
                isChecked = day.toString() in days
                setOnCheckedChangeListener { _, checked ->
                    val updated = settings.bedtimeDays.toMutableSet()
                    if (checked) updated.add(day.toString()) else updated.remove(day.toString())
                    settings.prefs
                        .edit()
                        .putStringSet(GlyphSettings.KEY_BEDTIME_DAYS, updated)
                        .apply()
                }
            }
        }
        holder.itemView.alpha = if (isEnabled) 1f else DISABLED_ALPHA
    }

    private fun bindTime(view: TextView, label: Int, key: String, minutes: Int) {
        val time = BedtimeSettingsFragment.formatTime(context, minutes)
        view.text = time
        view.contentDescription = context.getString(label) + "\n" + time
        view.setOnClickListener {
            TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        settings.prefs.edit().putInt(key, hour * 60 + minute).apply()
                        notifyChanged()
                    },
                    minutes / 60,
                    minutes % 60,
                    DateFormat.is24HourFormat(context),
                )
                .show()
        }
    }

    companion object {
        private const val MINUTES_PER_DAY = 24 * 60
        private const val DISABLED_ALPHA = 0.38f
        private val DAY_IDS =
            intArrayOf(R.id.day0, R.id.day1, R.id.day2, R.id.day3, R.id.day4, R.id.day5, R.id.day6)
    }
}
