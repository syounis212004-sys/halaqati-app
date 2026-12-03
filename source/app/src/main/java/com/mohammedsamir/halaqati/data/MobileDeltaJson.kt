package com.mohammedsamir.halaqati.data

import org.json.JSONArray
import org.json.JSONObject

internal object MobileDeltaJson {
    fun rows(array: JSONArray): List<VersionedRow<JSONObject>> = (0 until array.length()).map { i -> row(array.getJSONObject(i)) }

    fun row(item: JSONObject): VersionedRow<JSONObject> {
        val id = item.getString("id")
        val row = item.getJSONObject("row")
        require(id == row.getString("id"))
        return VersionedRow(id, item.getString("version"), row)
    }

    fun manifest(rows: List<VersionedRow<JSONObject>>) = JSONObject().apply {
        rows.forEach { put(it.id, it.version) }
    }

    fun encode(rows: List<VersionedRow<JSONObject>>) = JSONArray().apply {
        rows.forEach { put(JSONObject().put("id", it.id).put("version", it.version).put("row", it.value)) }
    }

    fun apply(base: List<VersionedRow<JSONObject>>, response: JSONObject): List<VersionedRow<JSONObject>> {
        val deleted = response.getJSONArray("deletes")
        val ids = (0 until deleted.length()).map { deleted.getString(it) }
        require(ids.distinct().size == ids.size)
        return MobileDeltaMerge.merge(base, rows(response.getJSONArray("upserts")), ids.toSet(), response.getInt("count"))
    }
}
