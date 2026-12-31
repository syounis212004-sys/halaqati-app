package com.mohammedsamir.halaqati.quran

import org.json.JSONArray
import org.json.JSONObject

/** Versioned payload kept inside the existing selection_data.tilawah_assessment JSON. */
object TilawahMarkJson {
    private fun parse(row: JSONObject?): TilawahMark? = row?.let {
        runCatching {
            val category = TilawahCategory.entries.first { c -> c.key == row.getString("category") }
            val focus = if (row.has("dk_index") && !row.isNull("dk_index") && row.has("dk_code") && !row.isNull("dk_code")) {
                val version = row.optString("dk_version")
                if (version.isNotBlank()) MushafEngine.InkFocus(row.getInt("dk_index"), row.getInt("dk_code"), version) else null
            } else null
            TilawahMark(row.getString("word_id"), row.getInt("page"), category,
                row.optInt("occurrences", 1), row.optString("correction_state") == "corrected",
                row.optString("note"), row.optString("subtype"),
                row.optString("previous_mark_id").takeIf { id -> id.isNotBlank() && id != "null" },
                focus = focus)
        }.getOrNull()
    }

    fun decode(rows: JSONArray?): List<TilawahMark> =
        if (rows == null) emptyList() else (0 until rows.length()).mapNotNull { parse(rows.optJSONObject(it)) }.distinctBy { it.markId }

    /** Retain unrecognized rows and fields so an older editor cannot erase future data. */
    fun encode(marks: List<TilawahMark>, original: JSONArray? = null): JSONArray {
        val rows = JSONArray()
        val originals = mutableMapOf<String, JSONObject>()
        if (original != null) for (i in 0 until original.length()) {
            val row = original.optJSONObject(i)
            val mark = parse(row)
            if (mark == null) rows.put(original.opt(i)) else if (row != null) {
                originals[mark.markId] = row
                val rawId = row.optString("mark_id")
                if (rawId.isNotBlank() && rawId != "null" && rawId !in originals) {
                    originals[rawId] = row
                }
            }
        }
        marks.forEach { mark ->
            val obj = JSONObject(originals[mark.markId]?.toString() ?: "{}")
                .put("mark_id", mark.markId).put("word_id", mark.wordId).put("page", mark.page)
                .put("class", if (mark.category.major) "major" else "minor")
                .put("category", mark.category.key).put("occurrences", mark.occurrences)
                .put("correction_state", if (mark.corrected) "corrected" else "open")
                .put("note", mark.note).put("subtype", mark.subtype)
                .put("previous_mark_id", mark.previousMarkId ?: JSONObject.NULL)
            val f = mark.focus
            if (f != null) {
                obj.put("dk_index", f.index).put("dk_code", f.code).put("dk_version", f.version)
            } else {
                obj.remove("dk_index"); obj.remove("dk_code"); obj.remove("dk_version")
            }
            rows.put(obj)
        }
        return rows
    }
}
