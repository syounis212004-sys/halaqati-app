package com.mohammedsamir.halaqati.ui.screens

import org.json.JSONObject

/** Same active hierarchy projections for the detailed screen and dashboard. */
internal object OrgSummaryRules {
    const val ASSOCIATIONS = "select=*&retired_at=is.null&order=created_at.asc&limit=100"
    const val CENTERS = "select=*&order=name.asc&limit=300"
    const val HALAQAT = "select=*&order=name.asc&limit=400"
    private fun JSONObject.emptyField(key: String): Boolean =
        isNull(key) || optString(key).isBlank()
    fun currentAssociation(row: JSONObject): Boolean = row.emptyField("retired_at")
    fun active(row: JSONObject): Boolean = row.optBoolean("active", true)
    fun independent(row: JSONObject): Boolean = row.emptyField("association_id")
    // A capped response cannot establish an exact count.
    private fun count(rows: List<JSONObject>, limit: Int, predicate: (JSONObject) -> Boolean): Int? =
        if (rows.size >= limit) null else rows.count(predicate)
    fun associations(rows: List<JSONObject>): Int? = count(rows, 100, ::currentAssociation)
    fun centers(rows: List<JSONObject>): Int? = count(rows, 300, ::active)
    fun independentHalaqat(rows: List<JSONObject>): Int? = count(rows, 400) { active(it) && independent(it) }
}
