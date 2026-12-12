package com.mohammedsamir.halaqati.reportspike.data

import com.mohammedsamir.halaqati.domain.report.v2.*
import java.util.Collections
import java.util.concurrent.atomic.AtomicLong

/** This port is a testable contract, NOT actual A12, encryption or RLS implementation. */
data class Authorization(
    val accountId:String,val scopeDigest:String,val permissionEpoch:String,val engineVersion:String,
    val allowed:Boolean,val frozen:Boolean,val revoked:Boolean,val deviceProtected:Boolean,
    val expiresAtMs:Long,val requiredSources:Set<String>,val offlineAllowed:Boolean,val privileged:Boolean
)
data class ExpectedSession(val accountId:String,val scopeDigest:String,val permissionEpoch:String) {
    init { require(listOf(accountId,scopeDigest,permissionEpoch).all{it.isNotBlank()}) }
    fun matches(a:Authorization)=accountId==a.accountId&&scopeDigest==a.scopeDigest&&permissionEpoch==a.permissionEpoch
}
data class CacheKey(val accountId:String,val scopeDigest:String,val permissionEpoch:String,val engineVersion:String,val requestKey:String)
data class CacheEntry(val accountId:String,val savedAtMs:Long,val engineVersion:String,val snapshot:ReportSnapshotV2)
data class ConsistentRead(val proof:String,val snapshot:ReportSnapshotV2)
interface TrustedReportPort {
    suspend fun authorize(request:ReportRequestV2,offline:Boolean):Authorization?
    suspend fun readSingleStatement(request:ReportRequestV2,authorization:Authorization):ConsistentRead?
    suspend fun readEncryptedCache(key:CacheKey):CacheEntry?
}
sealed interface DataResult {
    data class Denied(val reason:String):DataResult
    data class Diagnostic(val reason:String):DataResult
    data class Fresh(val snapshot:ReportSnapshotV2,val accessExpiresAtMs:Long):DataResult
    data class Draft(val snapshot:ReportSnapshotV2,val asOfMs:Long,val accessExpiresAtMs:Long):DataResult
}
private fun immutable(v:Any?):Any?=when(v){
    is Map<*,*> -> Collections.unmodifiableMap(v.entries.associate{(k,value)->require(k is String);k to immutable(value)})
    is List<*> -> Collections.unmodifiableList(v.map(::immutable))
    null,is String,is Boolean,is Int,is Long -> v
    else -> error("Invalid canonical data")
}
@Suppress("UNCHECKED_CAST")
private fun mapCopy(v:Map<String,Any?>)=immutable(v) as Map<String,Any?>
private fun copySnapshot(s:ReportSnapshotV2)=s.copy(
    sources=Collections.unmodifiableList(s.sources.toList()),warnings=Collections.unmodifiableList(s.warnings.toList()),
    rows=Collections.unmodifiableList(s.rows.map(::mapCopy)),metrics=mapCopy(s.metrics),payload=mapCopy(s.payload))
class ReportDataCore(private val port:TrustedReportPort,private val clock:()->Long=System::currentTimeMillis) {
    private val sequence=AtomicLong()
    fun cancel(){sequence.incrementAndGet()}
    private fun denied(reason:String)=DataResult.Denied(reason)
    private fun valid(a:Authorization?)=a!=null&&a.accountId.isNotBlank()&&a.scopeDigest.isNotBlank()&&
        a.permissionEpoch.isNotBlank()&&a.engineVersion.isNotBlank()&&a.allowed&&!a.frozen&&!a.revoked&&
        a.deviceProtected&&a.expiresAtMs>clock()&&a.requiredSources.isNotEmpty()&&a.requiredSources.all{it.isNotBlank()}
    private fun copyAuth(a:Authorization?)=a?.copy(requiredSources=Collections.unmodifiableSet(a.requiredSources.toSet()))
    private fun same(a:Authorization,b:Authorization)=a.accountId==b.accountId&&a.scopeDigest==b.scopeDigest&&
        a.permissionEpoch==b.permissionEpoch&&a.engineVersion==b.engineVersion&&a.requiredSources==b.requiredSources
    private fun matches(s:ReportSnapshotV2,r:ReportRequestV2,a:Authorization)=
        s.requestKey==ReportCanonicalHasherV2.canonicalRequestKey(r)&&s.scopeDigest==a.scopeDigest&&
        s.permissionEpoch==a.permissionEpoch&&s.reportType==r.reportType.wireName&&
        s.metricVersion==r.metricVersion&&s.rosterMode==r.rosterMode&&s.sortSpec==r.sortSpec&&s.period==r.period&&s.engineVersion==a.engineVersion
    private fun complete(s:ReportSnapshotV2,a:Authorization)=ReportSemanticValidatorV2.validateSnapshot(s).valid&&
        s.consistency.state=="verified"&&!s.pendingLocalEdits&&s.warnings.none{it.severity=="blocking"}&&
        s.sources.all{it.complete&&!it.truncated&&it.state in setOf("fresh","cached")}&&
        a.requiredSources.all{k->s.sources.any{it.source==k&&it.required&&it.complete}}
    suspend fun prepare(request:ReportRequestV2,offline:Boolean=false,expectedSession:ExpectedSession?=null):DataResult{
        val seq=sequence.incrementAndGet()
        try {
            val r=request.copy(filters=mapCopy(request.filters))
            val a=copyAuth(port.authorize(r,offline))
            if(seq!=sequence.get())return denied("SUPERSEDED")
            if(!valid(a)||a==null||expectedSession?.matches(a)==false||r.scopeDigest!=a.scopeDigest)return denied("AUTHORIZATION")
            if(offline){
                if(!a.offlineAllowed||a.privileged)return denied("OFFLINE_POLICY")
                val raw=port.readEncryptedCache(CacheKey(a.accountId,a.scopeDigest,a.permissionEpoch,a.engineVersion,ReportCanonicalHasherV2.canonicalRequestKey(r)))
                val entry=raw?.copy(snapshot=copySnapshot(raw.snapshot))
                if(seq!=sequence.get())return denied("SUPERSEDED")
                val b=copyAuth(port.authorize(r,true))
                if(seq!=sequence.get())return denied("SUPERSEDED")
                if(!valid(b)||b==null||expectedSession?.matches(b)==false||!same(a,b)||!b.offlineAllowed||b.privileged)return denied("AUTHORIZATION_CHANGED")
                if(entry==null||entry.accountId!=b.accountId||entry.engineVersion!=b.engineVersion||
                    entry.savedAtMs<0||entry.savedAtMs>clock()||
                    entry.snapshot.state !in setOf("fresh","cached")||
                    !matches(entry.snapshot,r,b)||!complete(entry.snapshot,b))return denied("CACHE_UNVERIFIED")
                val cached=copySnapshot(entry.snapshot.copy(state="cached",sources=entry.snapshot.sources.map{it.copy(state="cached")}))
                if(!ReportSemanticValidatorV2.validateSnapshot(cached).valid)return denied("CACHE_UNVERIFIED")
                if(seq!=sequence.get())return denied("SUPERSEDED")
                return DataResult.Draft(cached,entry.savedAtMs,minOf(a.expiresAtMs,b.expiresAtMs))
            }
            val raw=port.readSingleStatement(r,a)
            val response=raw?.copy(snapshot=copySnapshot(raw.snapshot))
            if(seq!=sequence.get())return denied("SUPERSEDED")
            val b=copyAuth(port.authorize(r,false))
            if(seq!=sequence.get())return denied("SUPERSEDED")
            if(!valid(b)||b==null||expectedSession?.matches(b)==false||!same(a,b))return denied("AUTHORIZATION_CHANGED")
            val s=response?.snapshot
            if(s==null||response.proof!="single_statement"||s.consistency.method!="single_statement"||
                s.state!="fresh"||!matches(s,r,b)||!complete(s,b)||s.sources.any{it.state!="fresh"})
                return DataResult.Diagnostic("INCOMPLETE_OR_UNVERIFIED")
            if(seq!=sequence.get())return denied("SUPERSEDED")
            return DataResult.Fresh(s,minOf(a.expiresAtMs,b.expiresAtMs))
        }catch(e:java.util.concurrent.CancellationException){throw e}
        catch(_:Exception){return denied("READ_OR_VALIDATION_FAILURE")}
    }
}
