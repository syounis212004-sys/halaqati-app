package com.mohammedsamir.halaqati.quran

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Missing payload means legacy counters only; explicit empty marks means deliberately cleared. */
object MushafMarkJson {
    fun draftKey(session: String, student: String, activity: String, recitation: String?): String =
        "mushaf-draft:${session}:${student}:${activity}:${recitation ?: "new"}:".replace("_","-")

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
                val type = MushafEngine.MarkType.valueOf(row.getString("type"))
                val kind = MushafEngine.MarkKind.valueOf(row.getString("kind"))
                val focus = if (row.has("dk_index") || row.has("dk_code"))
                    MushafEngine.InkFocus(row.get("dk_index") as Int, row.get("dk_code") as Int,
                        if (row.has("dk_version")) row.get("dk_version") as String else MushafEngine.DK_VERSION) else null
                require(focus == null || (kind != MushafEngine.MarkKind.AyahStart && focus.version.isNotBlank()))
                require(!row.has("whole_prompt") || row.get("whole_prompt") is Boolean)
                require(!row.has("dk_version") || focus != null)
                require(!row.has("whole_prompt") || (type == MushafEngine.MarkType.Prompt && kind == MushafEngine.MarkKind.Harakah))
                val legacy = type == MushafEngine.MarkType.Prompt && kind == MushafEngine.MarkKind.Harakah &&
                    !row.optBoolean("whole_prompt", false)
                MushafEngine.Mark(id = id, ayahKey = "$s:$a", word = n, type = type, kind = kind,
                    page = page, span = span, focus = focus, legacyHalfPrompt = legacy)
            }.also { require(it.map { mark -> mark.id }.distinct().size == it.size) }
        }.getOrNull()
    }

    fun encode(marks: List<MushafEngine.Mark>, base: JSONObject?, revision: String = UUID.randomUUID().toString()): JSONObject {
        val rows = JSONArray()
        val previous = decode(base).orEmpty().withIndex().associate { it.value.id to it }
        marks.forEach { mark ->
            val original = previous[mark.id]
            if (original?.value == mark) {
                rows.put(JSONObject(requireNotNull(base).getJSONArray("marks").getJSONObject(original.index).toString()))
                return@forEach
            }
            val row = JSONObject().put("id", mark.id).put("type", mark.type.name)
            .put("kind", mark.kind.name).put("page", mark.page).put("span", mark.span)
            mark.focus?.let { row.put("dk_index", it.index).put("dk_code", it.code).put("dk_version", it.version) }
            if (mark.type == MushafEngine.MarkType.Prompt && mark.kind == MushafEngine.MarkKind.Harakah && !mark.legacyHalfPrompt)
                row.put("whole_prompt", true)
            rows.put(row)
        }
        return JSONObject().put("version", 1).put("scheme", SCHEME).put("revision", revision)
            .put("base_revision", base?.optString("revision")?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
            .put("marks", rows).also { require(decode(it) == marks) }
    }
}
