package com.mohammedsamir.halaqati.reportspike.state

import com.mohammedsamir.halaqati.domain.report.v2.*
import java.util.Collections

/** Isolated, single-owner state core. Not a production permission authority. */
data class Identity(val requestKey:String,val scopeDigest:String,val permissionEpoch:String,val metricVersion:String,val reportType:String) {
    init { require(listOf(requestKey,scopeDigest,permissionEpoch,metricVersion,reportType).all { it.isNotBlank() }) }
    companion object {
        fun of(s:ReportSnapshotV2)=Identity(s.requestKey,s.scopeDigest,s.permissionEpoch,s.metricVersion,s.reportType)
    }
}
enum class Phase { DRAFT, PREPARING, READY, PARTIAL, FAILED, CACHED_BLOCKED, REVOKED }
data class Proof(val identity:Identity,val contentHash:String,val online:Boolean,val authorized:Boolean)
class Preparation internal constructor(val identity:Identity)
class Candidate internal constructor(val snapshot:ReportSnapshotV2,val styleJson:String,val generation:Long,val styleHash:String)
data class StateView(val phase:Phase,val selection:Identity?,val preview:ReportSnapshotV2?,val previous:Boolean,val canRequestOfficialCheck:Boolean)

private fun immutableValue(v:Any?):Any?=when(v){
    is Map<*,*> -> Collections.unmodifiableMap(v.entries.associate { (k,value) -> require(k is String); k to immutableValue(value) })
    is List<*> -> Collections.unmodifiableList(v.map(::immutableValue))
    null,is String,is Boolean,is Int,is Long -> v
    else -> error("Unsupported JSON value")
}
@Suppress("UNCHECKED_CAST")
private fun immutableMap(v:Map<String,Any?>)=immutableValue(v) as Map<String,Any?>
private fun freezeSnapshot(s:ReportSnapshotV2)=s.copy(
    sources=Collections.unmodifiableList(s.sources.toList()),
    warnings=Collections.unmodifiableList(s.warnings.toList()),
    rows=Collections.unmodifiableList(s.rows.map(::immutableMap)),
    metrics=immutableMap(s.metrics),payload=immutableMap(s.payload)
)
class ReportStateCore {
    private var selection:Identity?=null
    private var preview:ReportSnapshotV2?=null
    private var phase=Phase.DRAFT
    private var prepare:Preparation?=null
    private var export:Candidate?=null
    private var styleJson="{}"
    private var generation=0L
    val view:StateView @Synchronized get()=StateView(phase,selection,preview,
        preview!=null && (preview?.let { Identity.of(it) }!=selection || phase!=Phase.READY),eligible())
    private fun invalidate(){generation++;prepare=null;export=null}
    @Synchronized
    fun select(next:Identity){
        if(next==selection)return
        if(next.scopeDigest!=selection?.scopeDigest || next.permissionEpoch!=selection?.permissionEpoch){preview=null;styleJson="{}"}
        selection=next;invalidate();phase=Phase.DRAFT
    }
    @Synchronized
    fun revoke(){invalidate();selection=null;preview=null;styleJson="{}";phase=Phase.REVOKED}
    @Synchronized
    fun begin():Preparation{
        val selected=checkNotNull(selection)
        invalidate();phase=Phase.PREPARING
        return Preparation(selected).also{prepare=it}
    }
    @Synchronized
    fun accept(ticket:Preparation,snapshot:ReportSnapshotV2):Boolean{
        if(ticket!==prepare)return false
        prepare=null
        if(Identity.of(snapshot)!=ticket.identity){phase=Phase.FAILED;return false}
        val frozen=try{freezeSnapshot(snapshot).also { require(ReportSemanticValidatorV2.validateSnapshot(it).valid) }}
            catch(_:Exception){phase=Phase.FAILED;return false}
        when(frozen.state){
            "cached"->{preview=null;phase=Phase.CACHED_BLOCKED;return false}
            "failed"->{phase=Phase.FAILED;return false}
            "partial"->{preview=frozen;phase=Phase.PARTIAL}
            "fresh"->{preview=frozen;phase=Phase.READY}
            else->{phase=Phase.FAILED;return false}
        }
        return true
    }
    @Synchronized
    fun fail(ticket:Preparation):Boolean{
        if(ticket!==prepare)return false
        prepare=null;phase=Phase.FAILED;return true
    }
    @Synchronized
    fun cancelPreparation(ticket:Preparation):Boolean{
        if(ticket!==prepare)return false
        invalidate();phase=Phase.DRAFT;return true
    }
    @Synchronized
    fun cancelCandidate(ticket:Candidate):Boolean{
        if(ticket!==export)return false
        export=null;return true
    }
    @Synchronized
    fun style(value:Map<String,Any?>){
        val next=ReportCanonicalHasherV2.canonicalizeJcs(immutableMap(value))
        if(next!=styleJson){styleJson=next;export=null}
    }
    private fun eligible():Boolean{
        val p=preview?:return false
        return phase==Phase.READY && Identity.of(p)==selection && p.state=="fresh" &&
            p.consistency.state=="verified" && !p.pendingLocalEdits && p.warnings.none { it.severity=="blocking" } &&
            p.sources.any { it.required } &&
            p.sources.all {it.complete && !it.truncated && it.state=="fresh"}
    }
    private fun matches(p:Proof)=p.online && p.authorized && p.identity==selection && p.contentHash==preview?.contentHash
    @Synchronized
    fun beginCandidate(p:Proof):Candidate?{
        if(!eligible()||!matches(p))return null
        return Candidate(checkNotNull(preview),styleJson,generation,java.security.MessageDigest.getInstance("SHA-256").digest(styleJson.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}).also{export=it}
    }
    @Synchronized
    fun finishCandidate(ticket:Candidate,p:Proof):Boolean{
        if(ticket!==export)return false
        export=null
        return eligible()&&matches(p)
    }
}
