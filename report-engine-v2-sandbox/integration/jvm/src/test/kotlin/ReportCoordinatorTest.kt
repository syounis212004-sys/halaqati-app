package com.mohammedsamir.halaqati.reportspike.integration

import com.mohammedsamir.halaqati.domain.report.v2.*
import com.mohammedsamir.halaqati.reportspike.data.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.coroutines.*

@Suppress("UNCHECKED_CAST")
class ReportCoordinatorTest {
    private fun snapshot(family:String="recitation_matrix"):ReportSnapshotV2 {
        val bundle=MinimalJsonParser(File(checkNotNull(System.getenv("INTEGRATION_GOLDEN"))).readText()).parse() as Map<String,Any?>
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
            s["pendingLocalEdits"] as Boolean,emptyList(),s["rows"] as List<Map<String,Any?>>,s["metrics"] as Map<String,Any?>,
            s["payload"] as Map<String,Any?>,ReportConsistencyV2(c.getValue("state"),c.getValue("method")),s["contentHash"] as String)
    }

    private fun <T> runImmediate(block:suspend ()->T):T {
        var result:Result<T>?=null
        block.startCoroutine(object:Continuation<T>{
            override val context=EmptyCoroutineContext
            override fun resumeWith(value:Result<T>){result=value}
        })
        return checkNotNull(result).getOrThrow()
    }
    private class Port(val s:ReportSnapshotV2):TrustedReportPort {
        var a=Authorization("A",s.scopeDigest,s.permissionEpoch,s.engineVersion,true,false,false,true,1100,
            s.sources.filter{it.required}.map{it.source}.toSet(),true,false)
        var read=ConsistentRead("single_statement",s)
        var entry=CacheEntry("A",900,s.engineVersion,s)
        var onRead:()->Unit={}
        var calls=0
        override suspend fun authorize(request:ReportRequestV2,offline:Boolean)=a
        override suspend fun readSingleStatement(request:ReportRequestV2,authorization:Authorization):ConsistentRead{calls++;onRead();return read}
        var cacheKey:CacheKey?=null
        override suspend fun readEncryptedCache(key:CacheKey):CacheEntry{cacheKey=key;return entry}
    }
    private fun request(s:ReportSnapshotV2)=ReportRequestV2(checkNotNull(ReportTypeV2.fromWire(s.reportType)),s.scopeDigest,s.period,s.rosterMode,s.sortSpec,s.metricVersion)
    private fun setup(family:String="recitation_matrix"):Pair<Port,ReportRequestV2>{
        val raw=snapshot(family)
        val s=raw.copy(consistency=ReportConsistencyV2("verified","single_statement"))
        val p=Port(s.copy(contentHash=ReportCanonicalHasherV2.hashSnapshot(s)))
        return p to request(p.s)
    }

    private fun session(a:Authorization)=ExpectedSession(a.accountId,a.scopeDigest,a.permissionEpoch)
    @Test fun freshDraftFreezeAndExpiry(){
        val (p,r)=setup();var now=1000L;val c=ReportCoordinator(p){now};val a=p.a
        c.switchSession(session(a))
        assertEquals(PrepareStatus.FRESH,runImmediate{c.prepare(r)})
        assertEquals(p.s.contentHash,runImmediate{c.preview()}!!.snapshot.contentHash)
        assertEquals(PrepareStatus.DRAFT,runImmediate{c.prepare(r,true)})
        val d=runImmediate{c.preview()}!!
        assertEquals("cached",d.snapshot.state);assertEquals(900L,d.asOfMs);assertFalse(d.official)
        assertTrue(d.watermark!!.contains("مخزنة"))
        p.a=a.copy(frozen=true);assertNull(runImmediate{c.preview()});assertEquals("A",p.entry.accountId)
        p.a=a;assertEquals(PrepareStatus.DRAFT,runImmediate{c.prepare(r,true)})
        now=1100;assertNull(runImmediate{c.preview()})
    }
    @Test fun sessionAndEngineChange(){
        val (p,r)=setup();val c=ReportCoordinator(p){1000};val a=p.a;c.switchSession(session(a))
        assertEquals(PrepareStatus.FRESH,runImmediate{c.prepare(r)})
        p.a=a.copy(engineVersion="different");assertNull(runImmediate{c.preview()})
        p.a=a;assertEquals(PrepareStatus.FRESH,runImmediate{c.prepare(r)})
        p.a=a.copy(accountId="B");assertNull(runImmediate{c.preview()})
        c.switchSession(session(p.a));assertEquals(PrepareStatus.DENIED,runImmediate{c.prepare(r,true)})
    }
    @Test fun revokeDuringReadAndLeaseReduction(){
        val (p,r)=setup();val c=ReportCoordinator(p){1000};val a=p.a;c.switchSession(session(a))
        p.onRead={c.revoke()}
        assertEquals(PrepareStatus.SUPERSEDED,runImmediate{c.prepare(r)});assertNull(runImmediate{c.preview()})
        c.switchSession(session(a));p.onRead={p.a=a.copy(expiresAtMs=999)}
        assertEquals(PrepareStatus.DENIED,runImmediate{c.prepare(r)});assertNull(runImmediate{c.preview()})
    }

    @Test fun officialLeaseRechecksAndIsSingleUse(){
        val (p,r)=setup();var now=1000L;val c=ReportCoordinator(p){now}
        val a=p.a;c.switchSession(session(a))
        assertEquals(PrepareStatus.FRESH,runImmediate{c.prepare(r)})
        val first=checkNotNull(runImmediate{c.beginOfficialCandidate()})
        assertEquals(p.s.contentHash,first.snapshot.contentHash)
        assertTrue(runImmediate{c.finishOfficialCandidate(first)})
        assertFalse(runImmediate{c.finishOfficialCandidate(first)})
        val changed=checkNotNull(runImmediate{c.beginOfficialCandidate()})
        c.updateStyle(mapOf("density" to "compact"))
        assertFalse(runImmediate{c.finishOfficialCandidate(changed)})
        val revoked=checkNotNull(runImmediate{c.beginOfficialCandidate()})
        p.onRead={p.a=a.copy(permissionEpoch="revoked")}
        assertFalse(runImmediate{c.finishOfficialCandidate(revoked)})
        assertNull(runImmediate{c.preview()})
        p.onRead={};p.a=a;c.switchSession(session(a))
        assertEquals(PrepareStatus.DRAFT,runImmediate{c.prepare(r,true)})
        assertNull(runImmediate{c.beginOfficialCandidate()})
        assertEquals(PrepareStatus.FRESH,runImmediate{c.prepare(r)})
        val expired=checkNotNull(runImmediate{c.beginOfficialCandidate()})
        now=1100
        assertFalse(runImmediate{c.finishOfficialCandidate(expired)})
    }

    @Test fun changedSnapshotAndSupersededLeaseCannotFinish(){
        val (p,r)=setup();val c=ReportCoordinator(p){1000};c.switchSession(session(p.a))
        assertEquals(PrepareStatus.FRESH,runImmediate{c.prepare(r)})
        val old=checkNotNull(runImmediate{c.beginOfficialCandidate()})
        val current=checkNotNull(runImmediate{c.beginOfficialCandidate()})
        assertFalse(runImmediate{c.finishOfficialCandidate(old)})
        val revised=p.s.copy(warnings=listOf(ReportWarningV2("UPDATED","warning")))
        p.read=p.read.copy(snapshot=revised.copy(contentHash=ReportCanonicalHasherV2.hashSnapshot(revised)))
        assertFalse(runImmediate{c.finishOfficialCandidate(current)})
    }

    @Test fun compactStagingUsesSnapshotIdentityAndActualP6Writers(){
        val (p,r)=setup("summary_compact")
        val c=ReportCoordinator(p){1000};c.switchSession(session(p.a))
        assertEquals(PrepareStatus.FRESH,runImmediate{c.prepare(r)})
        val ticket=checkNotNull(runImmediate{c.beginOfficialCandidate()})
        val stage=com.mohammedsamir.halaqati.documents.reports.v2.export.CompactReportProjectionV2.stage(ticket)
        assertEquals(p.s.contentHash,stage.table.provenance.contentHash)
        assertEquals("الشامل المختصر",stage.table.title)
        assertTrue(stage.table.provenance.requiresDraftWatermark)
        assertEquals("طالب اختبار ١",(stage.table.rows.single().cellsByColumnId["name"] as com.mohammedsamir.halaqati.documents.reports.v2.export.ExportCellV2.TextCell).value)
        assertTrue(stage.table.additionalSections.any{it.id=="sessions"})
        assertEquals(ReportCanonicalHasherV2.sha256Hex(stage.modelJson),stage.modelHash)
        val x=com.mohammedsamir.halaqati.documents.reports.v2.export.XlsxStreamingWriterV2.export(stage.table)
        val d=com.mohammedsamir.halaqati.documents.reports.v2.export.DocxStreamingWriterV2.export(stage.table)
        assertTrue(x.manifest.includesAllRows);assertTrue(d.manifest.includesAllRows)
        assertTrue(x.manifest.draftWatermarked);assertTrue(d.manifest.draftWatermarked)
        assertTrue(x.bytes.isNotEmpty()&&d.bytes.isNotEmpty())
        assertTrue(runImmediate{c.finishOfficialCandidate(ticket)})
        // A staging check is not permission to publish this watermarked artifact.
    }
    @Test fun compactStagingRefusesOtherFamily(){
        val (p,r)=setup();val c=ReportCoordinator(p){1000};c.switchSession(session(p.a))
        assertEquals(PrepareStatus.FRESH,runImmediate{c.prepare(r)})
        val ticket=checkNotNull(runImmediate{c.beginOfficialCandidate()})
        assertThrows(IllegalArgumentException::class.java){com.mohammedsamir.halaqati.documents.reports.v2.export.CompactReportProjectionV2.stage(ticket)}
    }
}
