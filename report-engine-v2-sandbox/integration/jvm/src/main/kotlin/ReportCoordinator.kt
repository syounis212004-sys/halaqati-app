package com.mohammedsamir.halaqati.reportspike.integration

import com.mohammedsamir.halaqati.domain.report.v2.*
import com.mohammedsamir.halaqati.reportspike.data.*
import com.mohammedsamir.halaqati.reportspike.state.*
import java.util.concurrent.CancellationException
import java.util.Collections

/** Pinned sandbox JVM coordinator. The supplied port must be independently trusted.
 * No Android UI, disk, actual export, production auth or Supabase access.
 * No monitor is held during suspend calls; every completion is epoch-checked. */
enum class PrepareStatus { FRESH, DRAFT, DENIED, DIAGNOSTIC, SUPERSEDED }
data class PreviewReceipt(val snapshot:ReportSnapshotV2,val asOfMs:Long?,val watermark:String?,val official:Boolean=false)
private data class Work(val generation:Long,val session:ExpectedSession,val request:ReportRequestV2,val offline:Boolean,val ticket:Preparation)
private data class Receipt(val work:Work,val snapshot:ReportSnapshotV2,val expiresAtMs:Long,val asOfMs:Long?)
private fun immutable(v:Any?):Any?=when(v){
 is Map<*,*> -> Collections.unmodifiableMap(v.entries.associate{(k,value)->require(k is String);k to immutable(value)})
 is List<*> -> Collections.unmodifiableList(v.map(::immutable))
 null,is String,is Boolean,is Int,is Long -> v
 else -> error("Invalid canonical filter")
}
@Suppress("UNCHECKED_CAST")
private fun freezeRequest(r:ReportRequestV2)=r.copy(filters=immutable(r.filters) as Map<String,Any?>)
class ReportCoordinator(private val port:TrustedReportPort,private val clock:()->Long=System::currentTimeMillis){
 private val lock=Any()
 private val data=ReportDataCore(port,clock)
 private val state=ReportStateCore()
 private var generation=0L
 private var session:ExpectedSession?=null
 private var receipt:Receipt?=null
 private fun clearLocked(){generation++;data.cancel();state.revoke();receipt=null}
 fun switchSession(next:ExpectedSession)=synchronized(lock){if(next!=session){clearLocked();session=next}}
 fun revoke()=synchronized(lock){clearLocked();session=null}
 fun cancel()=synchronized(lock){clearLocked()}
 private fun valid(a:Authorization?,s:ExpectedSession,offline:Boolean)=a!=null&&s.matches(a)&&
   a.allowed&&!a.frozen&&!a.revoked&&a.deviceProtected&&a.engineVersion.isNotBlank()&&
   a.expiresAtMs>clock()&&(!offline||(a.offlineAllowed&&!a.privileged))
 private fun still(w:Work)=w.generation==generation&&w.session==session
 private fun reject(w:Work,status:PrepareStatus)=synchronized(lock){
   if(!still(w))PrepareStatus.SUPERSEDED else {clearLocked();status}
 }
 suspend fun prepare(request:ReportRequestV2,offline:Boolean=false):PrepareStatus{
   val work=synchronized(lock){
     clearLocked()
     val s=session
     if(s==null||s.scopeDigest!=request.scopeDigest)return PrepareStatus.DENIED
     try {
       val r=freezeRequest(request)
       val id=Identity(ReportCanonicalHasherV2.canonicalRequestKey(r),r.scopeDigest,s.permissionEpoch,r.metricVersion,r.reportType.wireName)
       state.select(id)
       Work(generation,s,r,offline,state.begin())
     }catch(_:Exception){clearLocked();return PrepareStatus.DENIED}
   }
   try{
     val before=port.authorize(work.request,offline)
     if(!synchronized(lock){still(work)})return PrepareStatus.SUPERSEDED
     if(!valid(before,work.session,offline))return reject(work,PrepareStatus.DENIED)
     val result=data.prepare(work.request,offline,work.session)
     if(!synchronized(lock){still(work)})return PrepareStatus.SUPERSEDED
     val after=port.authorize(work.request,offline)
     return synchronized(lock){
       if(!still(work))return@synchronized PrepareStatus.SUPERSEDED
       if(!valid(after,work.session,offline)||before==null||after==null||
           before.engineVersion!=after.engineVersion){clearLocked();return@synchronized PrepareStatus.DENIED}
       val lease=minOf(before.expiresAtMs,after.expiresAtMs)
       when(result){
         is DataResult.Fresh -> {
           val until=minOf(lease,result.accessExpiresAtMs)
           if(offline||until<=clock()||result.snapshot.engineVersion!=after.engineVersion||!state.accept(work.ticket,result.snapshot)){
             clearLocked();PrepareStatus.DENIED
           }else{receipt=Receipt(work,result.snapshot,until,null);PrepareStatus.FRESH}
         }
         is DataResult.Draft -> {
           val until=minOf(lease,result.accessExpiresAtMs)
           if(!offline||until<=clock()||result.snapshot.engineVersion!=after.engineVersion||result.snapshot.state!="cached"){
             clearLocked();PrepareStatus.DENIED
           }else{state.revoke();receipt=Receipt(work,result.snapshot,until,result.asOfMs);PrepareStatus.DRAFT}
         }
         is DataResult.Diagnostic->{clearLocked();PrepareStatus.DIAGNOSTIC}
         is DataResult.Denied->{clearLocked();PrepareStatus.DENIED}
       }
     }
   }catch(e:CancellationException){reject(work,PrepareStatus.DENIED);throw e}
    catch(_:Exception){return reject(work,PrepareStatus.DENIED)}
 }
 suspend fun preview():PreviewReceipt?{
   val r=synchronized(lock){receipt}?:return null
   try{
     val a=port.authorize(r.work.request,r.work.offline)
     return synchronized(lock){
       if(receipt!==r||!still(r.work))return@synchronized null
       if(!valid(a,r.work.session,r.work.offline)||a?.engineVersion!=r.snapshot.engineVersion||r.expiresAtMs<=clock()){
         clearLocked();return@synchronized null
       }
       PreviewReceipt(r.snapshot,r.asOfMs,if(r.work.offline)"مسودة مخزنة — غير معتمدة" else "مسودة اختبار — غير معتمدة")
     }
   }catch(e:CancellationException){throw e}
    catch(_:Exception){synchronized(lock){if(receipt===r)clearLocked()};return null}
 }
}
