package com.mohammedsamir.halaqati.quran

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Missing payload means legacy counters only; explicit empty marks means deliberately cleared. */
object MushafMarkJson {
    const val KEY = "mushaf_marks_v1"
    const val SCHEME = "qcf_v2_saw"
    fun decode(payload: JSONObject?): List<MushafEngine.Mark>? {
        if (payload == null) return null
        return runCatching {
            require(payload.getInt("version") == 1 && payload.getString("scheme") == SCHEME)
            val rows = payload.getJSONArray("marks")
            require(rows.length() <= 12000)
            (0 until rows.length()).map { i ->
                val row = rows.getJSONObject(i)
                val id = row.getString("id")
                val (s,a,n) = requireNotNull(MushafEngine.parseWordId(id))
                val page = row.getInt("page")
                val span = row.getInt("span")
                require(s in 1..114 && a > 0 && n > 0 && page in 1..604 && span in 0..1000000000)
                MushafEngine.Mark(id, "$s:$a", n, MushafEngine.MarkType.valueOf(row.getString("type")),
                    MushafEngine.MarkKind.valueOf(row.getString("kind")), page, span)
            }.also { require(it.map { mark -> mark.id }.distinct().size == it.size) }
        }.getOrNull()
    }

    fun encode(marks: List<MushafEngine.Mark>, base: JSONObject?, revision: String = UUID.randomUUID().toString()): JSONObject {
        val rows = JSONArray()
        marks.forEach { mark -> rows.put(JSONObject().put("id", mark.id).put("type", mark.type.name)
            .put("kind", mark.kind.name).put("page", mark.page).put("span", mark.span)) }
        return JSONObject().put("version", 1).put("scheme", SCHEME).put("revision", revision)
            .put("base_revision", base?.optString("revision")?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
            .put("marks", rows).also { require(decode(it) == marks) }
    }
}
