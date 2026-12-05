@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.mohammedsamir.halaqati.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.ui.components.AppTopBar
import com.mohammedsamir.halaqati.ui.runCatchingCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

private val prayers = linkedMapOf("fajr" to "الفجر","dhuhr" to "الظهر","asr" to "العصر","maghrib" to "المغرب","isha" to "العشاء")
private val scopes = linkedMapOf("halaqa" to "حلقة","multiple_halaqas" to "عدة حلقات","center" to "مركز","association" to "جمعية")
private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
private fun JSONArray.strings() = (0 until length()).map { getString(it) }.toSet()

/** Draft metadata is private to the active account. Server authorization is repeated at submission. */
@Composable
internal fun PrayerCompetitionSetupScreen(onBack: () -> Unit, onCreated: () -> Unit) {
    val repo = AppGraph.repo
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf(JSONObject()) }
    var options by remember { mutableStateOf(JSONObject()) }
    var roster by remember { mutableStateOf(JSONObject()) }
    var step by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var ready by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var mosquesInput by remember { mutableStateOf("") }
    val meta = draft.optJSONObject("p_meta") ?: JSONObject()
    val rules = draft.optJSONObject("p_rules") ?: JSONObject()
    val kind = draft.optString("p_scope_kind","halaqa")
    val ids = draft.optJSONArray("p_scope_ids")?.strings().orEmpty()
    val selected = draft.optJSONArray("p_student_ids")?.strings()
    val chosenPrayers = rules.optJSONArray("prayers")?.strings().orEmpty()
    val submitted = draft.optBoolean("_submitted")
    fun edit(key: String, value: Any) { draft = JSONObject(draft.toString()).put(key,value) }
    fun editPart(part: String, key: String, value: Any) {
        val copy = JSONObject(draft.toString())
        val obj = copy.optJSONObject(part) ?: JSONObject()
        obj.put(key,value)
        draft = copy.put(part,obj)
    }
    fun persist(back: Boolean = false) {
        busy = true
        scope.launch {
            runCatchingCancellable { withContext(Dispatchers.IO) { repo.contestV2SaveDraft(draft) } }
                .onSuccess { if (back) onBack() else step++ }
                .onFailure { message = "تعذر حفظ المسودة محليًا" }
            busy = false
        }
    }
    BackHandler { if (!busy && ready) persist(true) else if (!busy) onBack() }
    LaunchedEffect(retry) {
        busy = true
        runCatchingCancellable { withContext(Dispatchers.IO) { repo.contestV2Draft() to repo.contestV2Setup() } }.onSuccess { (saved,available) ->
            options = available
            if (!ready) {
                val today = LocalDate.now(ZoneId.of("Asia/Gaza"))
                draft = saved ?: JSONObject().put("p_op_id",UUID.randomUUID().toString())
                    .put("p_meta",JSONObject()).put("p_scope_kind","halaqa").put("p_scope_ids",JSONArray())
                    .put("p_student_ids",JSONObject.NULL).put("p_rules",JSONObject()
                        .put("starts_on",today.toString()).put("ends_on",today.plusDays(39).toString())
                        .put("timezone","Asia/Gaza").put("prayers",JSONArray(listOf("fajr")))
                        .put("excuse_policy","keep_in_denom").put("tie_policy","shared_rank")
                        .put("winners_count",3).put("initial_grace_days",7).put("edit_grace_days",3)
                        .put("review_hours",72).put("show_rank_to_guardian",false))
                mosquesInput = draft.optJSONObject("p_rules")?.optJSONArray("approved_mosques")?.strings()?.joinToString("، ").orEmpty()
                ready = true
                step = if (draft.optBoolean("_submitted")) 6 else 0
            }
        }.onFailure { message = "تعذر تحميل الصلاحيات. أعد المحاولة عند توفر الاتصال." }
        busy = false
    }
    LaunchedEffect(step,kind,ids) {
        if (step == 3 && ids.isNotEmpty() && !submitted) {
            busy = true
            roster = JSONObject()
            runCatchingCancellable { withContext(Dispatchers.IO) { repo.contestV2Setup(kind,ids.sorted()) } }
                .onSuccess { roster = it }
                .onFailure { message = "تعذر تحميل المشاركين ضمن النطاق" }
            busy = false
        }
    }
    val dateStart = runCatching { LocalDate.parse(rules.optString("starts_on")) }.getOrNull()
    val dateEnd = runCatching { LocalDate.parse(rules.optString("ends_on")) }.getOrNull()
    val validDates = dateStart != null && dateEnd != null && !dateEnd.isBefore(dateStart) && !dateEnd.isAfter(dateStart.plusDays(364))
    val valid = when(step) {
        0 -> chosenPrayers.isNotEmpty()
        1 -> meta.optString("name").trim().length in 3..80 && meta.optString("title").trim().length in 3..120 &&
            meta.optString("conditions").trim().length in 10..2000 && meta.optString("reward").trim().length in 3..500 && validDates
        2 -> ids.isNotEmpty() && ids.size <= 500 && (kind == "multiple_halaqas" || ids.size == 1)
        3 -> roster.optInt("participant_count") > 0 && (selected == null || selected.isNotEmpty())
        4 -> chosenPrayers.isNotEmpty() && rules.optInt("initial_grace_days",-1) in 0..365 &&
            rules.optInt("edit_grace_days",-1) in 0..365 && rules.optInt("review_hours",-1) in 1..8760
        5 -> rules.optInt("winners_count",-1) in 1..5000 &&
            listOf("min_rate","min_coverage").all { !rules.has(it) || rules.isNull(it) || rules.optInt(it,-1) in 0..100 } &&
            (rules.isNull("late_join_until") || runCatching { LocalDate.parse(rules.getString("late_join_until")) }.getOrNull()?.let { dateStart != null && dateEnd != null && it in dateStart..dateEnd } == true)
        else -> true
    }
    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "إنشاء مسابقة صلاة", onRefresh = { if (!busy) retry++ })
        TextButton(onClick = { if (ready) persist(true) else onBack() },enabled = !busy) { Text("حفظ المسودة والعودة") }
        LinearProgressIndicator(progress = { (step+1)/7f },modifier = Modifier.fillMaxWidth())
        Text("الخطوة ${step+1} من 7",modifier = Modifier.padding(12.dp))
        message?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal=12.dp)) }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            if (ready) when(step) {
                0 -> {
                    item { Text("اختر قالب المسابقة",style=MaterialTheme.typography.titleLarge) }
                    item { OutlinedButton(onClick={editPart("p_rules","prayers",JSONArray(listOf("fajr")))}) { Text("فرسان الفجر") } }
                    item { OutlinedButton(onClick={editPart("p_rules","prayers",JSONArray(prayers.keys.toList()))}) { Text("الصلوات الخمس") } }
                    items(prayers.entries.toList()) { (k,v) ->
                        Row { Checkbox(k in chosenPrayers,{ checked -> editPart("p_rules","prayers",JSONArray((if(checked) chosenPrayers+k else chosenPrayers-k).sorted())) });Text(v,Modifier.padding(top=14.dp)) }
                    }
                }
                1 -> {
                    items(listOf("name" to "اسم المسابقة","title" to "العنوان","conditions" to "الشروط","reward" to "الجوائز")) { (k,v) ->
                        OutlinedTextField(meta.optString(k),{editPart("p_meta",k,it)},label={Text(v)},modifier=Modifier.fillMaxWidth())
                    }
                    items(listOf("starts_on" to "تاريخ البداية","ends_on" to "تاريخ النهاية")) { (k,v) ->
                        OutlinedTextField(rules.optString(k),{editPart("p_rules",k,it)},label={Text(v)},supportingText={Text("YYYY-MM-DD")},modifier=Modifier.fillMaxWidth())
                    }
                }
                2 -> {
                    items(scopes.entries.toList()) { (k,v) ->
                        Row { RadioButton(kind==k,{draft=JSONObject(draft.toString()).put("p_scope_kind",k).put("p_scope_ids",JSONArray()).put("p_student_ids",JSONObject.NULL)});Text(v,Modifier.padding(top=14.dp)) }
                    }
                    val source = when(kind) {"center"->"centers";"association"->"associations";else->"halaqas"}
                    items(options.optJSONArray(source)?.objects().orEmpty(),key={it.getString("id")}) { item ->
                        val id=item.getString("id")
                        Row { Checkbox(id in ids,{ checked ->
                            val chosen=if(!checked) ids-id else if(kind=="multiple_halaqas") ids+id else setOf(id)
                            draft=JSONObject(draft.toString()).put("p_scope_ids",JSONArray(chosen.sorted())).put("p_student_ids",JSONObject.NULL)
                        });Text(item.optString("name"),Modifier.padding(top=14.dp)) }
                    }
                }
                3 -> {
                    item { Text("المشاركون المتاحون: ${roster.optInt("participant_count")}") }
                    item { Row { Checkbox(selected==null,{ checked -> edit("p_student_ids",if(checked) JSONObject.NULL else JSONArray()) },enabled=!roster.optBoolean("all_only"));Text("جميع المشاركين",Modifier.padding(top=14.dp)) } }
                    if (!roster.optBoolean("all_only") && selected!=null) items(roster.optJSONArray("students")?.objects().orEmpty(),key={it.getString("id")}) { student ->
                        val id=student.getString("id")
                        Row { Checkbox(id in selected,{ checked->edit("p_student_ids",JSONArray((if(checked) selected+id else selected-id).sorted())) });Text(student.optString("name"),Modifier.padding(top=14.dp)) }
                    }
                }
                4 -> {
                    item { Text("قواعد الرصد والأعذار") }
                    item { OutlinedTextField(mosquesInput,{ raw ->
                        mosquesInput = raw
                        val names=raw.split('،',',').map{it.trim()}.filter{it.isNotEmpty()}.distinct()
                        editPart("p_rules","approved_mosques",if(names.isEmpty()) JSONObject.NULL else JSONArray(names))
                    },label={Text("المساجد المعتمدة، فارغ = أي مسجد")},modifier=Modifier.fillMaxWidth()) }
                    items(listOf("keep_in_denom" to "احتساب العذر دون نقطة","exclude_from_denom" to "استبعاد العذر من المقام")) { (k,v) ->
                        Row { RadioButton(rules.optString("excuse_policy")==k,{editPart("p_rules","excuse_policy",k)});Text(v,Modifier.padding(top=14.dp)) }
                    }
                    items(listOf("initial_grace_days" to "مهلة الرصد بالأيام","edit_grace_days" to "مهلة التعديل بالأيام","review_hours" to "مدة المراجعة بالساعات")){(k,v)->
                        OutlinedTextField(rules.optString(k),{editPart("p_rules",k,it)},label={Text(v)},modifier=Modifier.fillMaxWidth())
                    }
                }
                5 -> {
                    items(listOf("winners_count" to "عدد المكرمين","min_rate" to "الحد الأدنى للنسبة (اختياري)","min_coverage" to "الحد الأدنى للتغطية (اختياري)")){(k,v)->
                        OutlinedTextField(if(rules.isNull(k)) "" else rules.optString(k),{editPart("p_rules",k,if(it.isBlank() && k!="winners_count") JSONObject.NULL else it)},label={Text(v)},modifier=Modifier.fillMaxWidth())
                    }
                    items(listOf("shared_rank" to "مراكز مشتركة","streak_then_shared" to "الأطول استمرارًا ثم التعادل","rate_then_shared" to "النسبة ثم التعادل")){(k,v)->
                        Row { RadioButton(rules.optString("tie_policy")==k,{editPart("p_rules","tie_policy",k)});Text(v,Modifier.padding(top=14.dp)) }
                    }
                    item { OutlinedTextField(if(rules.isNull("late_join_until")) "" else rules.optString("late_join_until"),{editPart("p_rules","late_join_until",if(it.isBlank()) JSONObject.NULL else it)},label={Text("آخر موعد للانضمام المتأخر")},supportingText={Text("فارغ = لا انضمام متأخر")},modifier=Modifier.fillMaxWidth()) }
                    item { Row { Checkbox(rules.optBoolean("show_rank_to_guardian"),{editPart("p_rules","show_rank_to_guardian",it)});Text("إظهار ترتيب الابن لولي الأمر",Modifier.padding(top=14.dp)) } }
                }
                else -> {
                    item { Text(meta.optString("name"),style=MaterialTheme.typography.titleLarge) }
                    item { Text(meta.optString("title")+"\n"+meta.optString("conditions")+"\n"+meta.optString("reward")) }
                    item { Text("${rules.optString("starts_on")} — ${rules.optString("ends_on")}") }
                    item { Text(chosenPrayers.joinToString("، "){prayers[it].orEmpty()}) }
                    item { Text("النطاق: ${scopes[kind]} — ${ids.size} اختيار\nالمشاركون: ${selected?.size ?: "الجميع"}\nالمكرمون: ${rules.optString("winners_count")}") }
                    item { Text(if(submitted) "طلب محفوظ للإعادة بنفس المعرّف؛ لا يُنشأ طلب آخر." else "لن تُنشر المسابقة قبل اعتماد مسؤول النظام.") }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            if(step>0&&!submitted) OutlinedButton(onClick={step--},enabled=!busy){Text("السابق")}
            Button(onClick={
                message=null
                if(step<6) persist() else {
                    busy=true
                    scope.launch {
                        val request=JSONObject(draft.toString()).apply{
                            remove("_submitted")
                            val r=getJSONObject("p_rules")
                            listOf("winners_count","initial_grace_days","edit_grace_days","review_hours","min_rate","min_coverage").forEach { k->if(r.has(k)&&!r.isNull(k)) r.put(k,r.getString(k).toInt()) }
                        }
                        draft=JSONObject(request.toString()).put("_submitted",true)
                        runCatchingCancellable { withContext(Dispatchers.IO) { repo.contestV2Create(request) } }
                            .onSuccess { onCreated() }.onFailure { message="لم يتأكد إرسال الطلب. أعد المحاولة بنفس الطلب." }
                        busy=false
                    }
                }
            },enabled=ready && options.optBoolean("can_create") && valid && !busy,modifier=Modifier.weight(1f)){Text(if(step==6) "إرسال للاعتماد" else "التالي")}
        }
    }
}
