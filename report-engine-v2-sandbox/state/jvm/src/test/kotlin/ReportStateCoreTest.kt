package com.mohammedsamir.halaqati.reportspike.state

import com.mohammedsamir.halaqati.domain.report.v2.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

@Suppress("UNCHECKED_CAST")
class ReportStateCoreTest {
    private fun snapshot(family:String="recitation_matrix"):ReportSnapshotV2 {
        val bundle=MinimalJsonParser(File(checkNotNull(System.getenv("P3_GOLDEN"))).readText()).parse() as Map<String,Any?>
        val s=(bundle["positiveSnapshots"] as Map<String,Map<String,Any?>>).getValue(family)
        val p=s["period"] as Map<String,String>
        val sort=s["sortSpec"] as Map<String,String>
        val c=s["consistency"] as Map<String,String>
        val sources=(s["sources"] as List<Map<String,Any?>>).map {
            ReportSourceV2(it["source"] as String,it["required"] as Boolean,it["state"] as String,it["complete"] as Boolean,
                it["knownEmpty"] as Boolean,it["truncated"] as Boolean,(it["rowCount"] as? Number)?.toLong(),
                it["coverageDigest"] as? String,it["reasonCode"] as? String,it["savedAt"] as? String,it["readAt"] as? String,it["version"] as? String)
        }
        return ReportSnapshotV2((s["schemaVersion"] as Number).toInt(),(s["contractRevision"] as Number).toInt(),
            s["reportType"] as String,s["engineVersion"] as String,s["metricVersion"] as String,s["mushafVersion"] as? String,
            s["permissionEpoch"] as String,s["requestKey"] as String,s["scopeDigest"] as String,s["createdAt"] as String,
            ReportPeriodV2(p.getValue("from"),p.getValue("to"),p.getValue("timezone")),s["rosterMode"] as String,
            ReportSortSpecV2(sort.getValue("metricId"),sort.getValue("direction"),sort.getValue("tiePolicy")),sources,s["state"] as String,
            s["pendingLocalEdits"] as Boolean,(s["warnings"] as List<Map<String,Any?>>).map { w -> ReportWarningV2(w["code"] as String,w["severity"] as String,w["source"] as? String,w.containsKey("source"),w["rowKey"] as? String,w.containsKey("rowKey"),w["sessionKey"] as? String,w.containsKey("sessionKey")) },s["rows"] as List<Map<String,Any?>>,s["metrics"] as Map<String,Any?>,
            s["payload"] as Map<String,Any?>,ReportConsistencyV2(c.getValue("state"),c.getValue("method")),s["contentHash"] as String)
    }
    private fun rehash(s:ReportSnapshotV2)=s.copy(contentHash=ReportCanonicalHasherV2.hashSnapshot(s))
    @Test fun stalePreparationAndChangedScope(){
        val s=snapshot();val m=ReportStateCore();val id=Identity.of(s)
        m.select(id);val old=m.begin();val live=m.begin()
        assertFalse(m.accept(old,s));assertTrue(m.accept(live,s))
        assertTrue(m.view.canRequestOfficialCheck)
        m.select(id.copy(requestKey="new"));assertTrue(m.view.previous)
        assertFalse(m.view.canRequestOfficialCheck)
        m.select(id.copy(permissionEpoch="new"));assertNull(m.view.preview)
        val last=m.begin();m.revoke();assertFalse(m.accept(last,s))
        assertEquals(Phase.REVOKED,m.view.phase)
    }
    @Test fun candidateRecheckStyleAndProof(){
        val s=snapshot();val m=ReportStateCore();val id=Identity.of(s);val p=Proof(id,s.contentHash,true,true)
        m.select(id);assertTrue(m.accept(m.begin(),s))
        assertNull(m.beginCandidate(p.copy(online=false)))
        val a=checkNotNull(m.beginCandidate(p));m.style(mapOf("density" to "compact"));assertFalse(m.finishCandidate(a,p))
        val b=checkNotNull(m.beginCandidate(p));assertFalse(m.finishCandidate(b,p.copy(authorized=false)))
        val d=checkNotNull(m.beginCandidate(p));assertTrue(m.finishCandidate(d,p))
        assertFalse(m.finishCandidate(d,p))
    }
    @Test fun pendingCachedInvalidAndImmutable(){
        val s=snapshot();val m=ReportStateCore();m.select(Identity.of(s))
        assertFalse(m.accept(m.begin(),s.copy(contentHash="0".repeat(64))))
        assertTrue(m.accept(m.begin(),rehash(s.copy(pendingLocalEdits=true))))
        assertFalse(m.view.canRequestOfficialCheck)
        assertFalse(m.accept(m.begin(),rehash(s.copy(state="cached"))))
        assertEquals(Phase.CACHED_BLOCKED,m.view.phase)
        val rows=s.rows.toMutableList()
        assertTrue(m.accept(m.begin(),s.copy(rows=rows)));rows.clear()
        assertEquals(s.rows.size,m.view.preview!!.rows.size)
    }

    @Test fun allFamiliesAndCancellation(){
        for(type in ReportTypeV2.entries){
            val s=snapshot(type.wireName);val m=ReportStateCore();val id=Identity.of(s);val p=Proof(id,s.contentHash,true,true)
            m.select(id);val old=m.begin();assertTrue(m.cancelPreparation(old));assertFalse(m.fail(old));assertEquals(Phase.DRAFT,m.view.phase)
            assertTrue(type.wireName,m.accept(m.begin(),s))
            m.style(mapOf("density" to "compact"))
            val t=checkNotNull(m.beginCandidate(p));assertTrue(m.cancelCandidate(t));assertFalse(m.finishCandidate(t,p))
            m.revoke();m.select(id);assertTrue(m.accept(m.begin(),s))
            val clean=checkNotNull(m.beginCandidate(p));assertEquals("{}",clean.styleJson)
            assertTrue(clean.styleHash.matches(Regex("[a-f0-9]{64}")))
            assertTrue(m.finishCandidate(clean,p));assertFalse(m.finishCandidate(clean,p))
        }
    }

    @Test fun blockingWarningAndMissingRequiredSourceCannotOpenOfficialLease(){
        val base=snapshot()
        val blocked=rehash(base.copy(warnings=listOf(ReportWarningV2("SOURCE_BLOCKED","blocking"))))
        val m=ReportStateCore();m.select(Identity.of(blocked))
        assertTrue(m.accept(m.begin(),blocked))
        assertFalse(m.view.canRequestOfficialCheck)
        assertNull(m.beginCandidate(Proof(Identity.of(blocked),blocked.contentHash,true,true)))
        val absent=rehash(base.copy(sources=emptyList()))
        m.select(Identity.of(absent))
        if(m.accept(m.begin(),absent))assertFalse(m.view.canRequestOfficialCheck)
        assertNull(m.beginCandidate(Proof(Identity.of(absent),absent.contentHash,true,true)))
    }
}
