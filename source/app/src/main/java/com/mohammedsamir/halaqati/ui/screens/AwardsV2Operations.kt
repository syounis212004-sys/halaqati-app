package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.ui.components.HalaqatiAlertDialog
import com.mohammedsamir.halaqati.ui.components.PlatformOwnerState
import com.mohammedsamir.halaqati.ui.components.StateNotice
import com.mohammedsamir.halaqati.ui.runCatchingCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.YearMonth

/** The server is authoritative for every mutation; no optimistic approvals or consent. */
@Composable
internal fun AwardOperationsPanel(month: String, halaqa: String, track: String, admin: Boolean, online: Boolean, parentBusy: Boolean, onChanged: () -> Unit) {
    val repo = AppGraph.repo
    val scope = rememberCoroutineScope()
    var panel by remember(month, halaqa, track) { mutableStateOf("") }
    var data by remember(month, halaqa, track, panel) { mutableStateOf<JSONObject?>(null) }
    var rows by remember(month, halaqa, track, panel) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var message by remember(month, halaqa, track, panel) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var reason by remember(panel) { mutableStateOf("") }
    var guardians by remember(panel, data) { mutableStateOf(data?.optBoolean("guardians",true) ?: true) }
    var teachers by remember(panel, data) { mutableStateOf(data?.optBoolean("teachers",true) ?: true) }
    LaunchedEffect(panel, month, halaqa, track, refresh, online) {
        data = null; rows = emptyList(); message = null
        if (panel.isBlank() || !online) return@LaunchedEffect
        busy = true
        runCatchingCancellable {
            withContext(Dispatchers.IO) {
                when (panel) {
                    "month" -> repo.awardV2MonthReview("$month-01")
                    "global" -> repo.awardV2Global("$month-01",track)
                    "notifications" -> repo.awardV2NotificationOptions(halaqa)
                    "inbox" -> JSONObject().put("rows",repo.awardV2Inbox("$month-01",halaqa,track))
                    "mapping" -> JSONObject().put("rows",repo.awardV2CategoryMaps(halaqa))
                    "scheduler" -> repo.awardV2Scheduler()
                    else -> error("unknown panel")
                }
            }
        }.onSuccess { data = it; rows = it.optJSONArray("rows")?.awardObjects().orEmpty() }
            .onFailure { message = it.message ?: "تعذر تحميل البيانات" }
        busy = false
    }
    fun action(block: suspend () -> Unit, changed: Boolean = false) {
        if (busy || !online || parentBusy) return
        busy = true
        scope.launch {
            runCatchingCancellable { withContext(Dispatchers.IO) { block() } }.onSuccess {
                refresh++
                if (changed) { panel = ""; onChanged() }
            }.onFailure { message = it.message ?: "تعذر تنفيذ العملية" }
            busy = false
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        @Composable
        fun opRow(title: String, enabled: Boolean, onClick: () -> Unit) {
            val cs = MaterialTheme.colorScheme
            Surface(
                onClick = onClick,
                enabled = enabled,
                shape = RoundedCornerShape(14.dp),
                color = if (enabled) cs.surface else cs.surfaceContainerLow,
                border = BorderStroke(1.dp, cs.outlineVariant),
                modifier = Modifier.fillMaxWidth().heightIn(min = com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens.TouchTarget),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (enabled) cs.onSurface else cs.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "‹",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (enabled) cs.primary else cs.onSurfaceVariant,
                    )
                }
            }
        }
        opRow("المنافسة عبر الحلقات", enabled = online && !parentBusy) { panel = "global" }
        if (admin) {
            opRow("اعتماد جميع النطاقات المحسوبة للشهر", enabled = online && !parentBusy && YearMonth.parse(month) < YearMonth.now()) { panel = "month" }
            opRow("اقتراحات المحفظين والمشرفين", enabled = online && !parentBusy) { panel = "inbox" }
            opRow("إعدادات إشعارات التكريم", enabled = online && !parentBusy) { panel = "notifications" }
            if (PlatformOwnerState.isOwner) {
                opRow("ربط الفئات المشتركة", enabled = online && !parentBusy) { panel = "mapping" }
                opRow("الحساب الشهري التلقائي", enabled = online && !parentBusy) { panel = "scheduler" }
            }
        }
    }
    if (panel.isNotBlank()) HalaqatiAlertDialog(
        onDismissRequest = { if (!busy) panel = "" },
        title = { Text(when(panel) { "global" -> "المنافسة العامة"; "month" -> "اعتماد الشهر"; "inbox" -> "اقتراحات التصحيح"; "mapping" -> "الفئات المشتركة"; "scheduler" -> "الحساب الشهري التلقائي"; else -> "إشعارات التكريم" }) },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                message?.let { StateNotice(it,"warning") }
                if (!online) Text("يلزم اتصال بالإنترنت.")
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                when (panel) {
                    "month" -> data?.let { value ->
                        val scopes = value.optJSONArray("scopes")?.awardObjects().orEmpty()
                        val hasMissing = scopes.any { it.optInt("missing") > 0 }
                        Text("يشمل الاعتماد كل النطاقات المحسوبة غير المعتمدة ضمن صلاحياتك، وليس الحلقات التي لم تُحسب نتائجها بعد.")
                        if (hasMissing) StateNotice("اعتماد استثنائي: بعض النطاقات تحتوي بيانات ناقصة غير مستبعدة. يلزم كتابة سبب الاعتماد للمتابعة.", "warning")
                        if (scopes.isEmpty()) Text("لا توجد مسودات للاعتماد.")
                        scopes.forEach { row -> Text("${row.optString("halaqa_name")} · ${row.optString("track")} · بيانات ناقصة: ${row.optInt("missing")}") }
                        OutlinedTextField(reason,{ reason=it.take(1000) },label={Text(if (hasMissing) "سبب الاعتماد الاستثنائي" else "سبب الاعتماد")})
                        Button(enabled = online && !busy && scopes.isNotEmpty() && reason.trim().length>=3, onClick = {
                            val ids = scopes.map { it.getLong("id") }
                            val why = reason.trim()
                            action({ repo.awardV2MonthReview("$month-01",ids,why) },true)
                        }) { Text("تأكيد اعتماد النطاقات المعروضة") }
                    }
                    "global" -> data?.let { value ->
                        val status = value.optString("status")
                        val id = if (value.isNull("id")) null else value.optLong("id").takeIf { it>0 }
                        Text(when(status){"approved"->"معتمد";"draft"->"مسودة";else->"لا توجد نتائج"})
                        Text("الفئات المرتبطة صراحة، والسياسات المتطابقة فقط.",style=MaterialTheme.typography.bodySmall)
                        rows.forEach { row -> Text("${row.optString("category")} · ${row.optInt("rank")} · ${row.optString("name")} · ${awardNum(row.optDouble("score"))}") }
                        if (admin && PlatformOwnerState.isOwner) {
                            if (status=="approved") OutlinedTextField(reason,{reason=it.take(1000)},label={Text("سبب إعادة فتح المنافسة")})
                            OutlinedButton(enabled=online&&!busy&&(status!="approved"||reason.trim().length>=3),onClick={
                                val why=reason.trim()
                                action({ repo.awardV2Global("$month-01",track,id,if(status=="approved") "reopen" else "compute",if(status=="approved") why else null) })
                            }) { Text(if(status=="approved") "فتح مراجعة جديدة" else "حساب المنافسة العامة") }
                            if(status=="draft") Button(enabled=online&&!busy&&YearMonth.parse(month)<YearMonth.now(),onClick={action({repo.awardV2Global("$month-01",track,id,"approve")})}) { Text("اعتماد المنافسة العامة") }
                        }
                    }
                    "inbox" -> if (data!=null) {
                        if(rows.isEmpty()) Text("لا توجد اقتراحات.")
                        rows.forEach { row ->
                            Text(row.optString("name"),fontWeight=FontWeight.Bold)
                            Text(row.optString("reason"))
                            HorizontalDivider()
                        }
                    }
                    "notifications" -> if(data!=null) {
                        Row(verticalAlignment=Alignment.CenterVertically) { Text("أولياء الأمور",Modifier.weight(1f)); Switch(guardians,{guardians=it},enabled=online&&!busy) }
                        Row(verticalAlignment=Alignment.CenterVertically) { Text("المحفظون",Modifier.weight(1f)); Switch(teachers,{teachers=it},enabled=online&&!busy) }
                        Button(enabled=online&&!busy,onClick={val g=guardians;val t=teachers;action({repo.awardV2NotificationOptions(halaqa,g,t)})}) { Text("حفظ إعدادات الإشعارات") }
                    }
                    "scheduler" -> data?.let { value ->
                        var enabled by remember(value) { mutableStateOf(value.optBoolean("enabled")) }
                        var first by remember(value) { mutableStateOf(value.optString("first_month").take(7)) }
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Text("تفعيل الحساب التلقائي",Modifier.weight(1f))
                            Switch(enabled,{enabled=it},enabled=online&&!busy)
                        }
                        OutlinedTextField(first,{first=it.take(7)},label={Text("أول شهر للحساب YYYY-MM")},singleLine=true)
                        Text("الحساب ينشئ مسودات فقط. تفعيل جدولة الخادم شرط مستقل.",style=MaterialTheme.typography.bodySmall)
                        Button(enabled=online&&!busy&&runCatching{YearMonth.parse(first)}.isSuccess,onClick={
                            val e=enabled;val m=first
                            action({repo.awardV2Scheduler(e,"$m-01")})
                        }) { Text("حفظ إعداد الحساب") }
                    }
                    "mapping" -> if(data!=null) {
                        Text("أدخل المفتاح نفسه للفئات المتكافئة فقط. المفتاح الفارغ يزيل الربط.",style=MaterialTheme.typography.bodySmall)
                        rows.forEach { row ->
                            val cid=row.optString("id")
                            var key by remember(cid,row) { mutableStateOf(if(row.isNull("key")) "" else row.optString("key")) }
                            Text(row.optString("name"),fontWeight=FontWeight.Bold)
                            OutlinedTextField(key,{key=it.take(100)},label={Text("مفتاح الفئة المشتركة")},singleLine=true,enabled=online&&!busy)
                            TextButton(enabled=online&&!busy,onClick={val chosen=key.trim();action({repo.mapAwardV2Category(cid,chosen)})}) { Text("حفظ الربط") }
                        }
                    }
                }
            }
        }, confirmButton={TextButton(enabled=!busy,onClick={panel=""}){Text("إغلاق")}}
    )
}

/** Phone values are ephemeral, never copied into the award snapshot or an export. */
@Composable
internal fun AwardContactPanel(access: String, student: String, halaqa: String, month: String, track: String, online: Boolean) {
    val repo = AppGraph.repo
    val scope = rememberCoroutineScope()
    var visible by remember(access,student,halaqa,month,track,online) { mutableStateOf(false) }
    var rows by remember(access,student,halaqa,month,track,online,visible) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var message by remember(access,student,halaqa,month,track,online) { mutableStateOf<String?>(null) }
    var confirmation by remember(student,halaqa) { mutableStateOf<JSONObject?>(null) }
    var busy by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(access,student,halaqa,month,track,online,visible,reload) {
        rows=emptyList()
        if (!online || !visible) return@LaunchedEffect
        busy=true;message=null
        runCatchingCancellable {
            withContext(Dispatchers.IO) {
                if(access=="guardian") repo.awardV2ContactOptions(student,halaqa).awardObjects()
                else repo.awardV2ContactRead(student,halaqa,"$month-01",track).awardObjects()
            }
        }.onSuccess { rows=it }.onFailure { message=it.message ?: "تعذر تحميل بيانات الموافقة" }
        busy=false
    }
    if(access!="guardian" && access!="donor") return
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
        TextButton(enabled=online&&!busy,onClick={visible=!visible}) { Text(if(visible) "إخفاء بيانات التواصل" else if(access=="guardian") "موافقة مشاركة رقمي" else "عرض التواصل المصرح به") }
        if(visible) {
            message?.let { Text(it,style=MaterialTheme.typography.bodySmall) }
            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(!busy&&rows.isEmpty()&&message==null) Text("لا توجد موافقات أو جهات متاحة.",style=MaterialTheme.typography.bodySmall)
            rows.forEach { row ->
                if(access=="guardian") Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(row.optString("name"),Modifier.weight(1f))
                    TextButton(enabled=online&&!busy,onClick={confirmation=row}) { Text(if(row.optBoolean("allowed")) "سحب الموافقة" else "السماح") }
                } else Text("${row.optString("name")}: ${row.optString("phone")}")
            }
        }
    }
    confirmation?.let { row ->
        val allow=!row.optBoolean("allowed")
        HalaqatiAlertDialog(onDismissRequest={confirmation=null},title={Text(if(allow) "موافقة صريحة على المشاركة" else "سحب الموافقة")},
            text={Text(if(allow) "هل توافق على إظهار رقم هاتفك المسجل للمانح ${row.optString("name")} بخصوص هذا الطالب المكرّم؟ يمكنك سحب موافقتك لاحقًا." else "سيتم منع هذا المانح من الوصول إلى رقمك عبر التكريم.")},
            confirmButton={TextButton(enabled=online&&!busy,onClick={
                confirmation=null;busy=true
                scope.launch {
                    runCatchingCancellable { withContext(Dispatchers.IO) { repo.setAwardV2Contact(student,halaqa,row.optString("donor_id"),allow) } }
                        .onSuccess { reload++ }.onFailure { message=it.message ?: "تعذر حفظ الموافقة" }
                    busy=false
                }
            }) { Text("تأكيد") }},dismissButton={TextButton(onClick={confirmation=null}){Text("إلغاء")}})
    }
}
