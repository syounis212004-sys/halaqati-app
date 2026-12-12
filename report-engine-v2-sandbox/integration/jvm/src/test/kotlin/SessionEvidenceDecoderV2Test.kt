package com.mohammedsamir.halaqati.reportspike.integration

import com.mohammedsamir.halaqati.domain.report.v2.*
import org.junit.Assert.*
import org.junit.Test

class SessionEvidenceDecoderV2Test {
    private val scope = "00000000-0000-0000-0000-000000000011"
    private val session = "00000000-0000-0000-0000-000000000031"
    private val student = "00000000-0000-0000-0000-000000000021"
    private val record = "00000000-0000-0000-0000-000000000041"
    private val from = "2026-11-01"
    private val to = "2026-11-30"
    private val reasons = listOf("HISTORICAL_ROSTER_UNPROVEN","PERMISSION_EPOCH_UNPROVEN","NOT_FULL_REPORT_SNAPSHOT")
    private fun envelope() = linkedMapOf<String,Any?>(
        "status" to "diagnostic","official" to false,"readMethod" to "single_statement",
        "scopeId" to scope,"from" to from,"to" to to,
        "sessions" to listOf(mapOf("sessionId" to session,"date" to "2026-11-28","kind" to "lesson","status" to "closed")),
        "attendance" to listOf(mapOf("recordId" to record,"sessionId" to session,"studentId" to student,"status" to "present")),
        "recitationLinks" to emptyList<Any>(),"blockers" to reasons
    )
    private fun decode(m:Map<String,Any?>) = SessionEvidenceDecoderV2.decode(ReportCanonicalHasherV2.canonicalizeJcs(m),scope,from,to)
    private fun reject(m:Map<String,Any?>) { assertTrue(runCatching { decode(m) }.isFailure) }
    @Test fun validEvidenceCannotMasqueradeAsSnapshot() {
        val d = decode(envelope()) as SessionEvidenceResultV2.Diagnostic
        assertEquals(1,d.sessions.size);assertEquals(student,d.attendance.single().studentId)
        assertEquals(reasons.toSet(),d.blockers)
        val empty = decode(envelope()+mapOf("sessions" to emptyList<Any>(),"attendance" to emptyList<Any>())) as SessionEvidenceResultV2.Diagnostic
        assertTrue(empty.sessions.isEmpty())
        assertEquals(SessionEvidenceResultV2.Unavailable("denied"),decode(mapOf("status" to "denied","official" to false)))
    }
    @Test fun secondaryMembershipIsDatedEvidenceNotObligation(){
        val row=mapOf("membershipId" to record,"studentId" to student,"joinedAt" to "2026-10-01",
            "endedAt" to "2026-11-28","currentStatus" to "completed","membershipType" to "participant")
        val old=decode(envelope()) as SessionEvidenceResultV2.Diagnostic
        assertNull(old.secondaryMemberships)
        val d=decode(envelope()+("secondaryMemberships" to listOf(row))) as SessionEvidenceResultV2.Diagnostic
        assertEquals("2026-11-28",d.secondaryMemberships!!.single().endedAt)
        assertTrue("HISTORICAL_ROSTER_UNPROVEN" in d.blockers)
        val empty=decode(envelope()+("secondaryMemberships" to emptyList<Any>())) as SessionEvidenceResultV2.Diagnostic
        assertTrue(empty.secondaryMemberships!!.isEmpty())
        reject(envelope()+("secondaryMemberships" to listOf(row,row)))
        reject(envelope()+("secondaryMemberships" to listOf(row+("endedAt" to "2026-10-31"))))
        reject(envelope()+("secondaryMemberships" to listOf(row+("currentStatus" to "expected"))))
        reject(envelope()+("secondaryMemberships" to listOf(row+("notes" to "private"))))
    }
    @Test fun rejectForgedOrMismatchedEnvelope() {
        reject(envelope()+("official" to true))
        reject(envelope()+("scopeId" to student))
        reject(envelope()+("from" to "2026-10-01"))
        reject(envelope()+("blockers" to emptyList<Any>()))
        reject(envelope()+("readMethod" to "weak_timestamp"))
        reject(envelope()+("unexpected" to "private data"))
        reject(mapOf("status" to "denied","official" to false,"attendance" to emptyList<Any>()))
    }
    @Test fun rejectBrokenReferencesAndDuplicateIds() {
        reject(envelope()+("sessions" to emptyList<Any>()))
        val r = mapOf("recordId" to record,"sessionId" to session,"studentId" to student,"status" to "present")
        reject(envelope()+("attendance" to listOf(r,r)))
        reject(envelope()+("attendance" to listOf(r+("status" to "unknown"))))
        reject(envelope()+("attendance" to List(10001){r}))
        reject(envelope()+("recitationLinks" to listOf(mapOf("recordId" to record,"sessionId" to student,"studentId" to student))))
    }
}
