package com.mohammedsamir.halaqati.data

import java.time.LocalDate
import java.util.UUID

internal object PrayerCompetitionSync {
    const val RECORD_PATH = "/rest/v1/rpc/contest_v2_record"
    const val ENTITY = "contest_v2_record"
    enum class Ack { SAVED, REVIEW, RETRY }

    private fun canonicalUuid(value: String): Boolean =
        runCatching { UUID.fromString(value).toString() == value }.getOrDefault(false)

    fun dataset(contest: String, day: String): String {
        require(canonicalUuid(contest))
        require(LocalDate.parse(day).toString() == day)
        return "contest-v2:$contest:$day"
    }

    fun ack(status: String, revision: Int?, correctionId: String?, expected: Int): Ack = when {
        expected < 0 -> Ack.RETRY
        status == "saved" && revision != null && revision.toLong() == expected.toLong() + 1L -> Ack.SAVED
        status == "correction_requested" && revision != null && revision >= 0 &&
            correctionId != null && canonicalUuid(correctionId) -> Ack.REVIEW
        else -> Ack.RETRY
    }
}
