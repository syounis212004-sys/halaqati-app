package com.mohammedsamir.halaqati.data.report

import com.mohammedsamir.halaqati.data.HalaqatiRepository
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

internal data class ReviewedArchiveEntry(
    val id:String,val circle:String,val format:String,val hash:String,val size:Int,val publishedAt:String
) {
    val mime:String get()=ReviewedReportArchive.mimeTypes.getValue(format)
}
internal object ReviewedReportArchive {
    private val uuid=Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
    private val sha=Regex("[a-f0-9]{64}")
    internal val mimeTypes=mapOf("pdf" to "application/pdf","xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document","png" to "image/png",
        "csv" to "text/csv","text" to "text/plain")
    internal fun decode(raw:String,circle:String):List<ReviewedArchiveEntry> {
        require(uuid.matches(circle))
        val rows=JSONArray(raw)
        check(rows.length()<=100)
        return (0 until rows.length()).map { index ->
            val row=rows.getJSONObject(index)
            check(row.keys().asSequence().toSet()==setOf("artifactId","circleId","format","sha256","byteCount","publishedAt"))
            val id=row.getString("artifactId")
            val format=row.getString("format")
            val hash=row.getString("sha256")
            val size=row.get("byteCount")
            val date=row.getString("publishedAt")
            check(uuid.matches(id)&&row.getString("circleId")==circle&&format in mimeTypes&&sha.matches(hash))
            check(size is Int && size in 1..8388608)
            check(date.length in 20..40)
            java.time.OffsetDateTime.parse(date)
            ReviewedArchiveEntry(id,circle,format,hash,size,date)
        }.also { check(it.map { row->row.id }.distinct().size==it.size) }
    }
    fun list(repo:HalaqatiRepository,owner:String,circle:String):List<ReviewedArchiveEntry> = repo.api.withExpectedAccount(owner) {
        val binding=repo.reportStudioSessionBinding(owner)
        check(repo.reportStudioScopeAllowed(owner,circle))
        val result=decode(repo.api.rpc("report_v2_archive_list",JSONObject().put("p_circle",circle)),circle)
        check(repo.currentUserId()==owner&&repo.reportStudioSessionBinding(owner)==binding)
        result
    }
    fun authorize(repo:HalaqatiRepository,owner:String,entry:ReviewedArchiveEntry,binding:String) {
        check(repo.currentUserId()==owner&&repo.reportStudioSessionBinding(owner)==binding)
        val row=JSONObject(repo.api.rpc("report_v2_download_authorize",JSONObject().put("p_id",entry.id)))
        check(row.getString("artifactId")==entry.id&&row.getString("format")==entry.format&&
            row.getString("sha256")==entry.hash&&row.getInt("byteCount")==entry.size)
        check(repo.reportStudioSessionBinding(owner)==binding)
    }
    fun download(repo:HalaqatiRepository,owner:String,entry:ReviewedArchiveEntry,binding:String):ByteArray = repo.api.withExpectedAccount(owner) {
        authorize(repo,owner,entry,binding)
        val bytes=repo.api.downloadReviewedReport(entry.id,entry.size,entry.mime)
        val hash=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        check(hash==entry.hash)
        authorize(repo,owner,entry,binding)
        bytes
    }
}
