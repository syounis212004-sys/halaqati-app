package com.mohammedsamir.halaqati.data.report

import com.mohammedsamir.halaqati.data.StudentTrackRules
import java.math.BigDecimal
import java.util.UUID

internal class ReportSessionScope(
    private val track: String,
    private val sessionType: String,
    private val studentId: String? = null,
) {
    init {
        require(track == "all" || track in StudentTrackRules.allowed)
        require(sessionType in setOf("all", "tasmee", "sard", "review", "test", "tajweed", "tilawah", "lesson", "other"))
        require(studentId == null || UUID.fromString(studentId).toString() == studentId)
    }

    val query = buildString {
        if (track != "all") append("&" + StudentTrackRules.postgrestFilter("students.track_code", track))
        if (sessionType != "all") append("&sessions.session_type=eq.$sessionType")
        if (studentId != null) append("&student_id=eq.$studentId")
    }

    fun checkRow(storedTrack: String?, storedSession: String?, id: String? = null) {
        check(track == "all" || track == storedTrack || track == "general_hifz" && storedTrack == "sard")
        check(sessionType == "all" || sessionType == storedSession)
        check(studentId == null || studentId == id)
    }
}

internal fun recordedRanks(sorted: List<BigDecimal>): List<Int> {
    var rank = 0
    return sorted.mapIndexed { index, score ->
        if (index == 0 || sorted[index - 1].compareTo(score) != 0) rank = index + 1
        rank
    }
}
