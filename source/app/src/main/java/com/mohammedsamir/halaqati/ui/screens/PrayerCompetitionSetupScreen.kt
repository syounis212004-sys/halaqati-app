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
    var discardDialog by remember { mutableStateOf(false) }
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
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            TextButton(onClick = { if (ready) persist(true) else onBack() },enabled = !busy) { Text("حفظ المسودة والعودة") }
            if(ready && !submitted) TextButton(enabled=!busy,onClick={discardDialog=true}){Text("حذف المسودة")}
        }
        if(submitted) TextButton(enabled=!busy,onClick={discardDialog=true}){Text("تعديل الطلب غير المؤكد")}
        if(discardDialog) AlertDialog(onDismissRequest={if(!busy)discardDialog=false},
            title={Text(if(submitted)"التحقق من الطلب قبل تعديله" else "حذف المسودة؟")},
            text={Text(if(submitted)"سيتحقق الخادم من عدم إنشاء المسابقة. إذا أُنشئت، ستعود إلى قائمة الطلبات دون إنشاء نسخة أخرى." else "ستحذف هذه المسودة المحلية فقط.")},
            confirmButton={TextButton(enabled=!busy,onClick={
                busy=true
                scope.launch {
                    runCatchingCancellable { withContext(Dispatchers.IO) {
                        val op=draft.getString("p_op_id")
                        if(submitted) repo.contestV2EditSubmittedDraft(op)
                        else {repo.contestV2DiscardUnsentDraft(op);JSONObject().put("status","discarded")}
                    } }.onSuccess { result->
                        discardDialog=false
                        if(result.optString("status")=="abandoned"){ready=false;retry++}
                        else if(result.optString("status")=="submitted")onCreated()
                        else onBack()
                    }.onFailure{message=it.message?:"تعذر التحقق من المسودة"}
                    busy=false
                }
            }){Text("تأكيد")}},dismissButton={TextButton(onClick={discardDialog=false},enabled=!busy){Text("إلغاء")}})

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
                    item { Row { Checkbox(rules.optBoolean("achievement_certificates"),{editPart("p_rules","achievement_certificates",it)});Text("شهادات إنجاز للمؤهلين",Modifier.padding(top=14.dp)) } }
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


private data class ManagementCommand(val title: String, val reasonRequired: Boolean, val execute: (String,String)->JSONObject)

@Composable
internal fun PrayerCompetitionManagementScreen(contest: JSONObject, onBack: () -> Unit) {
    val repo=AppGraph.repo
    val scope=rememberCoroutineScope()
    val id=contest.getString("id")
    val owner=contest.optBoolean("can_manage")
    var tab by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var data by remember { mutableStateOf(JSONObject()) }
    var corrections by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var next by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var command by remember { mutableStateOf<ManagementCommand?>(null) }
    var staffId by remember { mutableStateOf("") }
    var halaqaId by remember { mutableStateOf("") }
    var prayerSet by remember { mutableStateOf<Set<String>>(emptySet()) }
    var from by remember { mutableStateOf(contest.optString("starts_on")) }
    var until by remember { mutableStateOf(contest.optString("ends_on")) }
    var day by remember { mutableStateOf(contest.optString("server_day")) }
    val validWindow = runCatching {
        val a=LocalDate.parse(from);val b=LocalDate.parse(until)
        a<=b && a>=LocalDate.parse(contest.getString("starts_on")) && b<=LocalDate.parse(contest.getString("ends_on"))
    }.getOrDefault(false)
    BackHandler(enabled=!busy && command==null,onBack=onBack)
    LaunchedEffect(tick,tab) {
        loading=true
        message=null
        data=JSONObject();corrections=emptyList();next=null
        runCatchingCancellable { withContext(Dispatchers.IO) {
            if(tab==0) repo.contestV2Corrections(id) else repo.contestV2Manage(id)
        } }.onSuccess {
            if(tab==0) {
                corrections=it.getJSONArray("rows").objects()
                next=it.optString("next_after").takeUnless { token->token.isBlank()||token=="null" }
            } else data=it
        }.onFailure { message="تعذر تحميل الإدارة؛ تحقق من صلاحياتك والاتصال." }
        loading=false
    }
    fun selectAction(title: String, reason: Boolean, execute: (String,String)->JSONObject) {
        command=ManagementCommand(title,reason,execute)
    }
    Column(Modifier.fillMaxSize()) {
        AppTopBar(title="إدارة المسابقة",onRefresh={if(!busy)tick++})
        TextButton(onClick=onBack,enabled=!busy){Text("عودة إلى المسابقة")}
        if(owner) {
            Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                listOf("تصحيحات","طلاب","راصدون","تعليق").forEachIndexed { index,label ->
                    FilterChip(selected=tab==index,onClick={if(!busy){tab=index;query="";prayerSet=emptySet()}},label={Text(label)})
                }
            }
        }
        message?.let { Text(it,color=MaterialTheme.colorScheme.error,modifier=Modifier.padding(12.dp)) }
        if(loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        OutlinedTextField(query,{query=it},label={Text("بحث")},singleLine=true,modifier=Modifier.fillMaxWidth().padding(horizontal=12.dp))
        LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            if(!loading) when(tab) {
                0 -> {
                    items(corrections.filter{it.optString("name_snapshot").contains(query,true)},key={it.getString("id")}) { q ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(q.optString("name_snapshot"),style=MaterialTheme.typography.titleMedium)
                                Text(q.optString("day")+" — "+prayers[q.optString("prayer")].orEmpty())
                                Text("المقترح: "+when(q.optString("proposed_status")){
                                    "in_mosque"->"في المسجد";"outside_mosque"->"خارج المسجد";"not_prayed"->"لم يصلِّ";"excused"->"بعذر";"condition_unmet"->"لم يحقق الشروط";else->"إزالة الحكم الإضافي"
                                })
                                Text(when(q.optString("reason")){"revision_conflict"->"تعارض مع تعديل آخر";"past_window"->"انتهت مهلة التعديل";else->"بعد إغلاق الرصد"})
                                if(q.optBoolean("can_decide")) Row {
                                    TextButton(onClick={selectAction("اعتماد التصحيح",false){op,_->repo.contestV2DecideCorrection(q.getString("id"),op,true,q.getInt("current_revision"))}}){Text("اعتماد")}
                                    TextButton(onClick={selectAction("رفض التصحيح",false){op,_->repo.contestV2DecideCorrection(q.getString("id"),op,false,q.getInt("current_revision"))}}){Text("رفض")}
                                }
                            }
                        }
                    }
                    if(corrections.isEmpty()) item { Text("لا توجد تصحيحات معلقة مرئية.") }
                    if(next!=null) item {
                        TextButton(enabled=!busy,onClick={
                            busy=true
                            scope.launch {
                                runCatchingCancellable { withContext(Dispatchers.IO){repo.contestV2Corrections(id,next)} }.onSuccess {
                                    corrections=(corrections+it.getJSONArray("rows").objects()).distinctBy{q->q.getString("id")}
                                    next=it.optString("next_after").takeUnless{n->n.isBlank()||n=="null"}
                                }.onFailure{message="تعذر تحميل الصفحة التالية"}
                                busy=false
                            }
                        }){Text("عرض المزيد")}
                    }
                }
                1 -> if(data.optBoolean("available")) {
                    item { Text("المشاركون المسجلون",style=MaterialTheme.typography.titleMedium) }
                    items(data.optJSONArray("participants")?.objects().orEmpty().filter{it.optString("name").contains(query,true)},key={"p:"+it.getString("id")}) { student ->
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)){
                                Text(student.optString("name"))
                                Text(if(student.isNull("left_on")) "انضم: "+student.optString("joined_on") else "انسحب: "+student.optString("left_on"),style=MaterialTheme.typography.bodySmall)
                            }
                            if(student.isNull("left_on")&&student.optBoolean("live"))
                                TextButton(onClick={selectAction("انسحاب "+student.optString("name"),true){op,reason->repo.contestV2Participation(id,op,listOf(student.getString("id")),"withdraw",reason)}}){Text("انسحاب")}
                        }
                    }
                    item { HorizontalDivider();Text("طلاب يمكن إضافتهم وفق مهلة الانضمام",style=MaterialTheme.typography.titleMedium) }
                    items(data.optJSONArray("eligible")?.objects().orEmpty().filter{it.optString("name").contains(query,true)},key={"e:"+it.getString("id")}) { student ->
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                            Text(student.optString("name"),Modifier.weight(1f).padding(vertical=12.dp))
                            TextButton(onClick={selectAction("إضافة "+student.optString("name"),true){op,reason->repo.contestV2Participation(id,op,listOf(student.getString("id")),"enroll",reason)}}){Text("إضافة")}
                        }
                    }
                }
                2 -> if(data.optBoolean("available")) {
                    item { Text("التفويضات الحالية",style=MaterialTheme.typography.titleMedium) }
                    items(data.optJSONArray("recorders")?.objects().orEmpty().filter{it.optString("name").contains(query,true)},key={it.getString("actor_id")+it.getString("halaqa_id")}) { recorder ->
                        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)){
                            Text(recorder.optString("name"))
                            Text(recorder.optString("from")+" — "+recorder.optString("until"))
                            Text(if(recorder.optBoolean("active")) "مفعّل" else "مسحوب")
                            if(recorder.optBoolean("active")) TextButton(onClick={
                                selectAction("سحب تفويض الراصد",false){op,_->repo.contestV2Assign(id,op,recorder.getString("actor_id"),recorder.getString("halaqa_id"),recorder.getJSONArray("prayers").strings().sorted(),recorder.getString("from"),recorder.getString("until"),false)}
                            }){Text("سحب التفويض")}
                        } }
                    }
                    item { HorizontalDivider();Text("تعيين راصد",style=MaterialTheme.typography.titleMedium) }
                    items(data.optJSONArray("scopes")?.objects().orEmpty().filter{!it.isNull("id")}){h->
                        Row {RadioButton(halaqaId==h.getString("id"),{halaqaId=h.getString("id")});Text(h.optString("name"),Modifier.padding(top=14.dp))}
                    }
                    items(data.optJSONArray("staff")?.objects().orEmpty().filter{it.optString("name").contains(query,true)},key={"s:"+it.getString("id")}){p->
                        Row {RadioButton(staffId==p.getString("id"),{staffId=p.getString("id")});Text(p.optString("name"),Modifier.padding(top=14.dp))}
                    }
                    items(data.optJSONArray("prayers")?.strings()?.toList().orEmpty()){p->
                        Row{Checkbox(p in prayerSet,{checked->prayerSet=if(checked)prayerSet+p else prayerSet-p});Text(prayers[p].orEmpty(),Modifier.padding(top=14.dp))}
                    }
                    item { OutlinedTextField(from,{from=it},label={Text("من تاريخ")},modifier=Modifier.fillMaxWidth()) }
                    item { OutlinedTextField(until,{until=it},label={Text("حتى تاريخ")},modifier=Modifier.fillMaxWidth()) }
                    item { Button(enabled=staffId.isNotBlank()&&halaqaId.isNotBlank()&&prayerSet.isNotEmpty()&&validWindow,onClick={
                        val actor=staffId;val h=halaqaId;val selected=prayerSet.sorted();val a=from;val b=until
                        selectAction("تأكيد تفويض الراصد",false){op,_->repo.contestV2Assign(id,op,actor,h,selected,a,b,true)}
                    }){Text("تعيين الراصد")} }
                }
                3 -> if(data.optBoolean("available")){
                    item { Text("تعليق فرص صلاة يوم محدد أو استئنافها") }
                    item { OutlinedTextField(day,{day=it},label={Text("اليوم YYYY-MM-DD")},modifier=Modifier.fillMaxWidth()) }
                    items(data.optJSONArray("prayers")?.strings()?.toList().orEmpty()){p->
                        Row{Checkbox(p in prayerSet,{checked->prayerSet=if(checked)prayerSet+p else prayerSet-p});Text(prayers[p].orEmpty(),Modifier.padding(top=14.dp))}
                    }
                    item { Row {
                        listOf(true,false).forEach{active->
                            TextButton(enabled=prayerSet.isNotEmpty()&&runCatching{LocalDate.parse(day)}.isSuccess,onClick={
                                val selected=prayerSet.sorted();val target=day
                                selectAction(if(active)"تعليق الصلوات المحددة" else "استئناف الصلوات المحددة",true){op,reason->repo.contestV2Suspend(id,op,target,selected,active,reason)}
                            }){Text(if(active)"تعليق" else "استئناف")}
                        }
                    } }
                }
            }
        }
    }
    command?.let { action ->
        val op=remember(action){UUID.randomUUID().toString()}
        var reason by remember(action){mutableStateOf("")}
        var error by remember(action){mutableStateOf<String?>(null)}
        AlertDialog(onDismissRequest={if(!busy)command=null},title={Text(action.title)},text={
            Column {
                Text("سيتم التحقق من القرار والصلاحيات على الخادم.")
                if(action.reasonRequired) OutlinedTextField(reason,{reason=it},label={Text("سبب الإجراء")},enabled=!busy)
                error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
            }
        },confirmButton={TextButton(enabled=!busy&&(!action.reasonRequired||reason.trim().length in 3..500),onClick={
            busy=true
            scope.launch{
                runCatchingCancellable { withContext(Dispatchers.IO){action.execute(op,reason.trim())} }.onSuccess{command=null;tick++}
                    .onFailure{error=it.message?:"تعذر تنفيذ الإجراء"}
                busy=false
            }
        }){Text(if(busy)"جارٍ التحقق…" else "تأكيد")}},dismissButton={TextButton(onClick={command=null},enabled=!busy){Text("إلغاء")}})
    }
}
