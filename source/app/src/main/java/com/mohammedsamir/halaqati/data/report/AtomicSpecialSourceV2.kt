package com.mohammedsamir.halaqati.data.report

import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.domain.report.v2.MinimalJsonParser
import com.mohammedsamir.halaqati.domain.report.v2.ReportCanonicalHasherV2
import java.time.LocalDate
import java.util.Collections
import java.util.UUID

internal val atomicSpecialFamilies=setOf(ReportTypeV2.PLANS,ReportTypeV2.AWARDS,ReportTypeV2.COMPETITION)
internal data class AtomicSpecialRequestV2(val circle:String,val from:String,val to:String,
    val track:String,val kind:String,val type:ReportTypeV2)
internal data class AtomicSpecialEvidenceV2(val rows:List<LiveReportRow>,val fingerprint:String)
internal fun decodeAtomicSpecialV2(raw:String,q:AtomicSpecialRequestV2):AtomicSpecialEvidenceV2 {
    require(q.type in atomicSpecialFamilies&&UUID.fromString(q.circle).toString()==q.circle&&raw.length<=8_000_000)
    val start=LocalDate.parse(q.from);val end=LocalDate.parse(q.to)
    require(!end.isBefore(start))
    val m=MinimalJsonParser(raw).parse() as? Map<*,*>?:error("SPECIAL_OBJECT")
    check(m["official"]==false&&m["status"]=="diagnostic")
    check(m.keys==setOf("status","official","readMethod","scopeId","from","to","track","sessionType","family","rows"))
    check(m["readMethod"]=="single_statement"&&m["scopeId"]==q.circle&&m["from"]==q.from&&m["to"]==q.to&&
        m["track"]==q.track&&m["sessionType"]==q.kind&&m["family"]==q.type.wireName)
    val rawRows=m["rows"] as? List<*>?:error("SPECIAL_ROWS")
    check(rawRows.size<ReportStudioReadCount.REQUEST_LIMIT)
    val rows=rawRows.map{v->
        val r=v as? Map<*,*>?:error("SPECIAL_ROW")
        check(r.keys==setOf("id","studentId","name","date","detail"))
        fun text(k:String,max:Int)=(r[k] as? String)?.takeIf{it.isNotBlank()&&it.length<=max&&it.none(Char::isISOControl)}
            ?:error("SPECIAL_FIELD:"+k)
        val student=r["studentId"]?.let{text("studentId",36).also{check(UUID.fromString(it).toString()==it)}}?:""
        check(q.type==ReportTypeV2.PLANS||student.isNotBlank())
        val day=LocalDate.parse(text("date",10))
        check(!day.isAfter(end)&&(q.type==ReportTypeV2.PLANS||!day.isBefore(start)))
        LiveReportRow(student,text("name",4000),day.toString(),text("detail",4000),text("id",160),sourceKind=q.type.wireName)
    }
    check(rows.map{it.recordId}.distinct().size==rows.size)
    return AtomicSpecialEvidenceV2(Collections.unmodifiableList(rows),ReportCanonicalHasherV2.sha256Hex(
        "atomic-special-v1:"+ReportCanonicalHasherV2.canonicalizeJcs(m)))
}
