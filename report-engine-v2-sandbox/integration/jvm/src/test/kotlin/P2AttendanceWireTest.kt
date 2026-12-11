package com.mohammedsamir.halaqati.reportspike.integration

import com.mohammedsamir.halaqati.domain.report.v2.ReportCanonicalHasherV2
import com.mohammedsamir.halaqati.domain.report.v2.analytics.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Actual pinned P2 engine produces wire metrics consumed by P0/P4 in the next CI step. */
class P2AttendanceWireTest {
    @Test fun rawSessionsToCanonicalMetrics(){
        val students=listOf(AttendanceStudentInputV2("S1",true,setOf("M1","M2")))
        val sessions=listOf(AttendanceSessionInputV2("M1","2026-11-01",true),AttendanceSessionInputV2("M2","2026-11-03",true))
        val records=listOf(AttendanceRecordInputV2("S1","M1",RecordedAttendanceStatusV2.PRESENT))
        val result=AttendanceMetricsV2.compute(students,sessions,records,listOf(AttendanceRecitationLinkV2("E1","S1","M1")))
        val student=result.byStudent.getValue("S1")
        assertEquals(2,student.expectedHeldSessions);assertEquals(1,student.recordedCount)
        assertEquals("50",student.expectedAttendanceRate.value);assertEquals("100",student.recordedAttendanceRate.value)
        assertEquals(listOf("present","unrecorded"),student.cells.map{it.state.wireName})
        val empty=AttendanceMetricsV2.compute(listOf(AttendanceStudentInputV2("S1",true,emptySet())),sessions,emptyList(),emptyList())
        assertNull(empty.expectedAttendanceRate.value);assertEquals("not_applicable",empty.expectedAttendanceRate.state.wireName)
        val wire=mapOf("expected" to student.expectedAttendanceRate.toSnapshotMap(),"recorded" to student.recordedAttendanceRate.toSnapshotMap(),"empty" to empty.expectedAttendanceRate.toSnapshotMap())
        File(checkNotNull(System.getenv("INTEGRATION_P2_WIRE"))).writeText(ReportCanonicalHasherV2.canonicalizeJcs(wire))
    }
}
