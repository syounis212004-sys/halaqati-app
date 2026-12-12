package com.mohammedsamir.halaqati.reportspike.data

import com.mohammedsamir.halaqati.domain.report.v2.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.coroutines.*

@Suppress("UNCHECKED_CAST")
class ReportDataCoreTest {
    private fun snapshot():ReportSnapshotV2 {
        val bundle=MinimalJsonParser(File(checkNotNull(System.getenv("P1_GOLDEN"))).readText()).parse() as Map<String,Any?>
        val s=(bundle["positiveSnapshots"] as Map<String,Map<String,Any?>>).getValue("recitation_matrix")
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
    private fun setup():Pair<Port,ReportRequestV2>{
        val raw=snapshot()
        val s=raw.copy(consistency=ReportConsistencyV2("verified","single_statement"))
        val p=Port(s.copy(contentHash=ReportCanonicalHasherV2.hashSnapshot(s)))
        return p to request(p.s)
    }
    @Test fun freshAndCacheDemotion(){
        val (p,r)=setup();val core=ReportDataCore(p){1000}
        assertTrue(runImmediate{core.prepare(r)} is DataResult.Fresh)
        val draft=runImmediate{core.prepare(r,true)} as DataResult.Draft
        assertEquals(CacheKey("A",p.s.scopeDigest,p.s.permissionEpoch,p.s.engineVersion,p.s.requestKey),p.cacheKey)
        assertEquals("cached",draft.snapshot.state);assertEquals(p.s.contentHash,draft.snapshot.contentHash)
        assertTrue(draft.snapshot.sources.all{it.state=="cached"})
        p.entry=p.entry.copy(accountId="B")
        assertEquals(DataResult.Denied("CACHE_UNVERIFIED"),runImmediate{core.prepare(r,true)})
    }
    @Test fun deniedBeforeReadAndMissingProof(){
        val (p,r)=setup();val core=ReportDataCore(p){1000};val a=p.a
        p.a=a.copy(frozen=true);assertEquals(DataResult.Denied("AUTHORIZATION"),runImmediate{core.prepare(r)});assertEquals(0,p.calls)
        p.a=a.copy(expiresAtMs=1000);assertTrue(runImmediate{core.prepare(r,true)} is DataResult.Denied)
        p.a=a.copy(privileged=true);assertEquals(DataResult.Denied("OFFLINE_POLICY"),runImmediate{core.prepare(r,true)})
        p.a=a;p.read=p.read.copy(proof="weak_timestamp")
        assertEquals(DataResult.Diagnostic("INCOMPLETE_OR_UNVERIFIED"),runImmediate{core.prepare(r)})
        p.read=p.read.copy(proof="single_statement");p.a=a.copy(requiredSources=a.requiredSources+"missing")
        assertTrue(runImmediate{core.prepare(r)} is DataResult.Diagnostic)
    }
    @Test fun recheckAndCancel(){
        val (p,r)=setup();val core=ReportDataCore(p){1000};val a=p.a
        p.onRead={p.a=a.copy(permissionEpoch="changed")}
        assertEquals(DataResult.Denied("AUTHORIZATION_CHANGED"),runImmediate{core.prepare(r)})
        p.a=a;p.onRead={core.cancel()}
        assertEquals(DataResult.Denied("SUPERSEDED"),runImmediate{core.prepare(r)})
    }

    @Test fun expectedSessionAndMinimumLease(){
        val (p,r)=setup();val core=ReportDataCore(p){1000};val a=p.a
        val expected=ExpectedSession(a.accountId,a.scopeDigest,a.permissionEpoch)
        p.a=a.copy(accountId="B")
        assertEquals(DataResult.Denied("AUTHORIZATION"),runImmediate{core.prepare(r,expectedSession=expected)})
        assertEquals(0,p.calls)
        p.a=a;p.onRead={p.a=a.copy(expiresAtMs=1050)}
        val fresh=runImmediate{core.prepare(r,expectedSession=expected)} as DataResult.Fresh
        assertEquals(1050L,fresh.accessExpiresAtMs)
        p.a=a;p.onRead={p.a=a.copy(accountId="B")}
        assertEquals(DataResult.Denied("AUTHORIZATION_CHANGED"),runImmediate{core.prepare(r,expectedSession=expected)})
        p.a=a;val draft=runImmediate{core.prepare(r,true,expected)} as DataResult.Draft
        assertEquals(a.expiresAtMs,draft.accessExpiresAtMs)
    }

    @Test fun blockingWarningCannotBecomeFreshOrCachedReceipt(){
        val (p,r)=setup();val core=ReportDataCore(p){1000}
        val blocked=p.s.copy(warnings=listOf(ReportWarningV2("SOURCE_BLOCKED","blocking")))
        val snapshot=blocked.copy(contentHash=ReportCanonicalHasherV2.hashSnapshot(blocked))
        p.read=p.read.copy(snapshot=snapshot)
        assertEquals(DataResult.Diagnostic("INCOMPLETE_OR_UNVERIFIED"),runImmediate{core.prepare(r)})
        p.entry=p.entry.copy(snapshot=snapshot)
        assertEquals(DataResult.Denied("CACHE_UNVERIFIED"),runImmediate{core.prepare(r,true)})
    }
}
