package com.mohammedsamir.halaqati.data

import com.mohammedsamir.halaqati.quran.MushafMarkJson
import org.json.JSONObject

/** The server still validates exact content and scope. This is only a fail-closed retry preflight. */
internal object MushafRetryRules {
    fun hasMarks(body: String?): Boolean = runCatching {
        JSONObject(body.orEmpty()).optJSONObject("selection_data")?.has(MushafMarkJson.KEY) == true
    }.getOrDefault(false)

    private fun revision(m: JSONObject?, key: String): String? =
        m?.optString(key)?.takeIf { it.isNotBlank() && it != "null" }

    fun refusal(payload: JSONObject, server: JSONObject?, method: String): String? {
        val local = payload.optJSONObject("selection_data")?.optJSONObject(MushafMarkJson.KEY)
        val rev = revision(local, "revision")
        val base = revision(local, "base_revision")
        if (local == null || !local.has("base_revision") || rev == null || MushafMarkJson.decode(local) == null)
            return "صيغة علامات المصحف غير صالحة؛ بقي التسميع محفوظًا للمراجعة"
        if (server == null) {
            return if (base == null && method == "POST") null
            else "لا يمكن التحقق من التسميع الأصلي على الخادم؛ لم تُعد العملية ولم تُحذف"
        }
        val selection = server.optJSONObject("selection_data")
        val remote = selection?.optJSONObject(MushafMarkJson.KEY)
        if (remote == null) return if (base == null && selection?.has(MushafMarkJson.KEY) != true) null
            else "تعذر التحقق من المراجعة الأصلية؛ بقي التسميع محفوظًا"
        if (MushafMarkJson.decode(remote) == null) return "صيغة علامات الخادم غير مدعومة؛ بقي التسميع محفوظًا"
        val current = revision(remote, "revision")
        return if (current != null && (current == rev || current == base)) null
        else "توجد مراجعة أحدث على الخادم؛ لم يُستبدل أي سجل وبقي تعديلك محفوظًا"
    }
}
