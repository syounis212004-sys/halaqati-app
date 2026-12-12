package com.mohammedsamir.halaqati.data.report
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportCanonicalHasherV2
import org.junit.Assert.*
import org.junit.Test

class AtomicAllFamiliesV2Test {
    @Test fun everyCatalogFamilyHasExactlyOneCandidateSource(){
        assertTrue(atomicSessionFamilies.intersect(atomicSpecialFamilies).isEmpty())
        assertEquals(ReportTypeV2.entries.toSet(),atomicSessionFamilies+atomicSpecialFamilies)
        assertEquals("guardian",atomicFamily(ReportTypeV2.GUARDIAN,true))
        assertEquals("guardian_staff",atomicFamily(ReportTypeV2.GUARDIAN,false))
    }
    @Test fun specialDecoderRejectsWrongScopeOfficialAndDuplicateRows(){
        val circle="00000000-0000-0000-0000-000000000011"
        val student="00000000-0000-0000-0000-000000000021"
        val q=AtomicSpecialRequestV2(circle,"2026-11-01","2026-11-30","all","all",ReportTypeV2.AWARDS)
        val row=mapOf("id" to "1:"+student,"studentId" to student,"name" to "Fixture","date" to "2026-11-01","detail" to "Approved result")
        val m=mapOf<String,Any?>("status" to "diagnostic","official" to false,"readMethod" to "single_statement","scopeId" to circle,
            "from" to q.from,"to" to q.to,"track" to "all","sessionType" to "all","family" to "awards","rows" to listOf(row))
        fun decode(x:Map<String,Any?>)=decodeAtomicSpecialV2(ReportCanonicalHasherV2.canonicalizeJcs(x),q)
        assertEquals("awards",decode(m).rows.single().sourceKind)
        for(bad in listOf(m+("official" to true),m+("scopeId" to student),m+("rows" to listOf(row,row)),m+("family" to "plans"))){
            assertTrue(runCatching{decode(bad)}.isFailure)
        }
    }
}
