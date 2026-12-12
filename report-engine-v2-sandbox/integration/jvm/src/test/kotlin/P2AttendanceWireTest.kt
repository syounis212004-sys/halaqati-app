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

    @Test fun unknownHistoricalExpectationPreservesRecordedFactsWithoutInventingDenominator(){
        val students=listOf(AttendanceStudentInputV2("S1",true,setOf("M1"),setOf("M2","M3")))
        val sessions=(1..4).map{AttendanceSessionInputV2("M"+it,"2026-11-0"+it,true)}
        val records=listOf(AttendanceRecordInputV2("S1","M1",RecordedAttendanceStatusV2.PRESENT),
            AttendanceRecordInputV2("S1","M2",RecordedAttendanceStatusV2.ABSENT))
        val result=AttendanceMetricsV2.compute(students,sessions,records,emptyList())
        val student=result.byStudent.getValue("S1")
        assertEquals(1,student.expectedHeldSessions)
        assertEquals(2,student.unknownExpectedCount)
        assertEquals(2,student.recordedCount)
        assertEquals(1,student.presentCount);assertEquals(1,student.absentCount)
        assertEquals(0,student.unrecordedCount);assertEquals(1,student.notExpectedCount)
        assertEquals(listOf("yes","unknown","unknown","no"),student.cells.map{it.expectationWireName})
        assertEquals(listOf("present","absent","unknown","not_expected"),student.cells.map{it.state.wireName})
        assertEquals(MetricStateV2.UNKNOWN,student.expectedAttendanceRate.state)
        assertNull(student.expectedAttendanceRate.denominator);assertNull(student.expectedAttendanceRate.value)
        assertEquals("50",student.recordedAttendanceRate.value)
        assertEquals("2",student.recordedAttendanceRate.denominator)
        assertEquals(2,result.unknownExpectedCount)
        assertEquals(MetricStateV2.UNKNOWN,result.expectedAttendanceRate.state)
        assertEquals("50",result.recordedAttendanceRate.value)
        assertThrows(IllegalArgumentException::class.java){
            AttendanceStudentInputV2("S1",true,setOf("M1"),setOf("M1"))
        }
    }

    @Test fun unknownExpectationDoesNotCountUnheldSessionsOrEraseConflictEvidence(){
        val students=listOf(AttendanceStudentInputV2("S1",true,emptySet(),setOf("M1","M2")))
        val sessions=listOf(AttendanceSessionInputV2("M1","2026-11-01",true),AttendanceSessionInputV2("M2","2026-11-02",false))
        val records=listOf(AttendanceRecordInputV2("S1","M1",RecordedAttendanceStatusV2.EXCUSED))
        val links=listOf(AttendanceRecitationLinkV2("E1","S1","M1"))
        val result=AttendanceMetricsV2.compute(students,sessions,records,links)
        val student=result.byStudent.getValue("S1")
        assertEquals(1,student.unknownExpectedCount)
        assertEquals(0,student.expectedHeldSessions)
        assertEquals(1,student.recordedCount)
        assertEquals(1,student.excusedCount)
        assertEquals(1,student.inconsistentCount)
        assertEquals("unknown",student.cells[0].expectationWireName)
        assertEquals("no",student.cells[1].expectationWireName)
        assertEquals(MetricStateV2.UNKNOWN,result.expectedAttendanceRate.state)
    }
}
