package com.mohammedsamir.halaqati.ui.screens

import com.mohammedsamir.halaqati.data.TrackActivityPolicy

/**
 * Presentation-only monthly metrics for student screens.
 * Tathbit is its own track/activity, never a review or hifz/sard tile.
 * Values come from the existing report summary; no data is changed or discarded.
 */
internal data class StudentTrackMetric(val label: String, val value: String)

internal object StudentTrackMetricRules {
    fun card(
        track: String?,
        hifzPages: String,
        tathbitPages: String,
        reviewPages: String,
        absences: String,
    ): List<StudentTrackMetric> =
        if (TrackActivityPolicy.isTathbit(track)) {
            listOf(
                StudentTrackMetric("تثبيت", tathbitPages),
                StudentTrackMetric("غياب", absences),
            )
        } else {
            listOf(
                StudentTrackMetric("حفظ", hifzPages),
                StudentTrackMetric("مراجعة", reviewPages),
                StudentTrackMetric("غياب", absences),
            )
        }

    fun detail(
        track: String?,
        hifzPages: String,
        tathbitPages: String,
        reviewPages: String,
        sardPages: String,
    ): List<StudentTrackMetric> =
        if (TrackActivityPolicy.isTathbit(track)) {
            listOf(StudentTrackMetric("تثبيت الشهر", tathbitPages))
        } else {
            listOf(
                StudentTrackMetric("حفظ الشهر", hifzPages),
                StudentTrackMetric("مراجعة", reviewPages),
                StudentTrackMetric("سرد", sardPages),
            )
        }
}
