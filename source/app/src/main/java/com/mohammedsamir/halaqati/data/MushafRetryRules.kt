package com.mohammedsamir.halaqati.data

import com.mohammedsamir.halaqati.quran.MushafMarkJson
import org.json.JSONObject
import org.json.JSONArray
import java.util.UUID

/** The server still validates exact content and scope. This is only a fail-closed retry preflight. */
internal object MushafRetryRules {
    fun hasMarks(body: String?): Boolean = runCatching {
        JSONObject(body.orEmpty()).optJSONObject("selection_data")?.has(MushafMarkJson.KEY) == true
    }.getOrDefault(false)

    fun requiresIndividualReview(body: String?, error: String?): Boolean {
        val selection = runCatching { JSONObject(body.orEmpty()).optJSONObject("selection_data") }.getOrNull()
        return selection?.has(MushafMarkJson.KEY) == true || selection?.optJSONObject("tilawah_assessment")?.optInt("version") == 2 ||
            error.orEmpty().let { "PT409" in it || "22023" in it }
    }

    private fun revision(m: JSONObject?, key: String): String? =
        m?.optString(key)?.takeIf { value -> runCatching { UUID.fromString(value).toString().equals(value, true) }.getOrDefault(false) }

    private fun canonical(value: Any?): String = when (value) {
        is JSONObject -> value.keys().asSequence().sorted().joinToString(",", "{", "}") { key ->
            JSONObject.quote(key) + ":" + canonical(value.opt(key))
        }
        is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { canonical(value.opt(it)) }
        null, JSONObject.NULL -> "null"
        is String -> JSONObject.quote(value)
        else -> value.toString()
    }

    fun refusal(payload: JSONObject, server: JSONObject?, method: String): String? {
        val local = payload.optJSONObject("selection_data")?.optJSONObject(MushafMarkJson.KEY)
        val rev = revision(local, "revision")
        val base = revision(local, "base_revision")
        if (local == null || !local.has("base_revision") || rev == null ||
            (!local.isNull("base_revision") && base == null) || MushafMarkJson.decode(local) == null)
            return "صيغة علامات المصحف غير صالحة؛ بقي التسميع محفوظًا للمراجعة"
        // No row could mean deletion or an RLS scope change; never resurrect on retry.
        if (server == null || method !in setOf("POST", "PATCH"))
            return "لا يمكن التحقق من التسميع الأصلي على الخادم؛ لم تُعد العملية ولم تُحذف"
        if (listOf("id", "session_id", "student_id", "activity_type").any { key ->
                payload.has(key) && payload.optString(key) != server.optString(key)
            }) return "تغير نطاق سجل التسميع على الخادم؛ بقي التعديل محفوظًا"
        val selection = server.optJSONObject("selection_data")
        val remote = selection?.optJSONObject(MushafMarkJson.KEY)
        if (remote == null) return if (base == null && selection?.has(MushafMarkJson.KEY) != true) null
            else "تعذر التحقق من المراجعة الأصلية؛ بقي التسميع محفوظًا"
        if (MushafMarkJson.decode(remote) == null) return "صيغة علامات الخادم غير مدعومة؛ بقي التسميع محفوظًا"
        val current = revision(remote, "revision")
        return if (current != null && ((current == rev && canonical(local) == canonical(remote)) ||
                (current != rev && current == base))) null
        else "توجد مراجعة أحدث على الخادم؛ لم يُستبدل أي سجل وبقي تعديلك محفوظًا"
    }
}
