package com.mohammedsamir.halaqati.reportspike.integration

import com.mohammedsamir.halaqati.domain.report.v2.*
import org.junit.Assert.*
import org.junit.Test

class AtomicSessionSourceV2Test{
    private val circle="00000000-0000-0000-0000-000000000011"
    private val student="00000000-0000-0000-0000-000000000021"
    private val session="00000000-0000-0000-0000-000000000031"
    private val record="00000000-0000-0000-0000-000000000041"
    private val q=AtomicSessionSourceV2.Request(circle,"2026-11-01","2026-11-30","general_hifz","review",student)
    private val sessionRow=mapOf("sessionId" to session,"date" to "2026-11-28","kind" to "review","status" to "closed")
    private val attendanceRow=mapOf("recordId" to record,"sessionId" to session,"studentId" to student,"name" to "Synthetic","track" to "sard","status" to "absent")
    private val recitationRow=attendanceRow-"status"+mapOf("activity" to "hifz","startSurah" to null,"startAyah" to null,"endSurah" to null,"endAyah" to null,"startPage" to null,"endPage" to null,"pages" to "2.5","mistakes" to "1","prompts" to null,"quality" to "90","evaluation" to "good","scoringVersion" to "v4","points" to null,"programScore" to null)
    private fun envelope()=mapOf<String,Any?>("status" to "diagnostic","official" to false,"readMethod" to "single_statement",
        "scopeId" to circle,"from" to q.from,"to" to q.to,"track" to q.track,"sessionType" to q.kind,"studentId" to q.student,
        "trackBasis" to "current_visible_track","historicalRoster" to "unknown","sessions" to listOf(sessionRow),
        "attendance" to listOf(attendanceRow),"recitations" to listOf(recitationRow),"family" to "session","behavior" to emptyList<Any>())
    private fun decode(m:Map<String,Any?>)=AtomicSessionSourceV2.decode(ReportCanonicalHasherV2.canonicalizeJcs(m),q)
    @Test fun exactDecimalAndRequestBoundEvidence(){
        val result=decode(envelope())
        assertEquals("2.5",result.recitations.single().fields["pages"])
        assertNull(result.recitations.single().fields["prompts"])
        assertTrue(result.sessions.single().closed)
        assertEquals(result.fingerprint,decode(envelope()).fingerprint)
        assertNotEquals(result.fingerprint,decode(envelope()+("recitations" to emptyList<Any>())).fingerprint)
    }
    @Test fun forgedScopeOrIdentityOrOfficialStateNeverDecodes(){
        for(m in listOf(envelope()+("official" to true),envelope()+("track" to "all"),
            envelope()+("historicalRoster" to "known"),envelope()+("attendance" to listOf(attendanceRow,attendanceRow)),
            envelope()+("attendance" to listOf(attendanceRow+("studentId" to circle))),
            envelope()+("recitations" to listOf(recitationRow+("pages" to "NaN"))),
            envelope()+("recitations" to listOf(recitationRow+("name" to "Different"))),
            envelope()+("sessions" to listOf(sessionRow+("status" to "cancelled"))),
            mapOf("status" to "identity_unavailable","official" to false))){
            assertTrue(runCatching{decode(m)}.isFailure)
        }
    }

    @Test fun recordedActivityMetricsDoNotTreatMissingOrUnratedAsZero(){
        val base=decode(envelope()).recitations.single().copy(activity="new_hifz")
        val other=base.copy(id="other",fields=base.fields+mapOf("pages" to "0.5","quality" to "30"))
        val unrated=base.copy(id="unrated",evaluation="not_rated",fields=base.fields+mapOf("pages" to "1","quality" to "0"))
        val noPages=base.copy(id="no-pages",fields=base.fields+("pages" to null))
        val otherVersion=base.copy(id="other-version",scoringVersion="v3")
        val open=base.copy(id="open",session=base.session.copy(closed=false))
        val program=base.copy(id="program",activity="tilawah")
        val input=decode(envelope()).copy(recitations=listOf(base,other,unrated,noPages,otherVersion,open,program))
        val rows=com.mohammedsamir.halaqati.domain.report.v2.analytics.AtomicActivityMetricsV2.compute(input)
        val v4=rows.single{it.activity=="new_hifz"&&it.scoringVersion=="v4"}
        assertEquals(4,v4.observedCount);assertEquals(3,v4.pageSampleCount)
        assertEquals("4",v4.workload!!.value)
        assertEquals("80",v4.quality!!.value)
        assertEquals(2L,v4.quality!!.evaluatedCount)
        assertEquals("90",rows.single{it.scoringVersion=="v3"}.quality!!.value)
        assertNull(rows.single{it.activity=="tilawah"}.quality)
    }
}
