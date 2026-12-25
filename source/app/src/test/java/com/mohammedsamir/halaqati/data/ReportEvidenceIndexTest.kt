package com.mohammedsamir.halaqati.data

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ReportEvidenceIndexTest {
    data class Row(val student: String, val activity: String, val phase: String, val plan: String, val date: String)
    @Test fun indexedSelectionMatchesLegacyFiltersAndOrder() {
        val rows = listOf(
            Row("a","new_hifz","p","plan","2026-12-01"), Row("b","new_hifz","p","plan","2026-12-01"),
            Row("a","hifz","p","","2026-12-02"), Row("a","hifz","p","other","2026-12-02"),
            Row("a","sard","p","plan","2026-12-03"), Row("a","new_hifz","","other","2026-12-03"),
            Row("a","new_hifz","","","invalid"), Row("a","new_hifz","p","plan","2026-11-30"),
            Row("a","sard","","","2026-12-03"))
        val start = LocalDate.parse("2026-12-01")
        val end = LocalDate.parse("2026-12-03")
        var reads = 0
        val index = ReportEvidenceIndex(rows, Row::student, Row::activity, Row::phase, Row::plan) { reads++; it.date }
        for (student in listOf("a","b","missing")) for (sard in listOf(false,true)) for (tagged in listOf(false,true)) {
            val legacy = rows.filter { row ->
                val date = runCatching { LocalDate.parse(row.date) }.getOrNull()
                row.student == student && (if (sard) row.activity == "sard" else row.activity in setOf("new_hifz","hifz")) &&
                    date != null && date in start..end &&
                    (if (tagged) row.phase == "p" && (row.plan.isBlank() || row.plan == "plan") else row.phase.isBlank())
            }
            assertEquals(legacy,index.matching(student,"p","plan",sard,start,end,tagged))
        }
        assertEquals(rows.size,reads)
    }
}
