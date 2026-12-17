package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.layout.*
import com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2
import com.mohammedsamir.halaqati.data.report.ReportRowOrder
import com.mohammedsamir.halaqati.data.report.monthlyRangeFamilies
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2

private data class ContentTable(
    val id:String, val title:String, val choices:Map<String,String>, val initial:List<String> = choices.keys.toList()
)

private fun tablesFor(type:ReportTypeV2, config:MonthlyColumnsV2) = buildList<ContentTable> {
    val tracks=mapOf("general_hifz" to "الحفظ والسرد","tathbit" to "التثبيت","unknown" to "مسار غير محدد")
    fun records(id:String,title:String) {
        val recitation=id=="recorded-recitation" || id=="emerald-appendix-recitation" || type==ReportTypeV2.RECITATION_LOG
        val base=mapOf("date" to "التاريخ أو الفترة","detail" to if(recitation) "النص الأصلي بجميع تفاصيله" else "التفاصيل")
        add(ContentTable(id,title,if(recitation) base+LivePremiumModelV2.recitationFields else base,base.keys.toList()))
    }
    when(type) {
        in monthlyRangeFamilies,ReportTypeV2.WEEKLY -> {
            for((track,title) in tracks) add(ContentTable("emerald-$track",title,config.trackChoices(track),config.trackFields(track)))
            add(ContentTable("emerald-no-recitation","دون تسميع",mapOf("category" to "الفئة","rate" to "الحضور %")))
            records("recorded-attendance","تفاصيل الحضور")
            records("recorded-recitation","تفاصيل التسميع")
        }
        ReportTypeV2.ATTENDANCE -> {
            for((track,title) in tracks) add(ContentTable("emerald-attendance-$track",title,
                mapOf("present" to "حاضر","absent" to "غياب","late" to "متأخر","excused" to "بعذر","rate" to "الحضور %")))
            records("emerald-appendix-attendance","ملحق الحضور")
        }
        ReportTypeV2.RECITATION_MATRIX -> {
            records("emerald-appendix-recitation","ملحق التسميع")
            records("emerald-appendix-attendance","ملحق الحضور")
        }
        ReportTypeV2.PLANS -> {
            for((track,title) in tracks) add(ContentTable("emerald-plan-$track",title,
                mapOf("plan" to "الخطة","target" to "الهدف","done" to "المنجز","rate" to "نسبة الإنجاز") +
                    if(track=="general_hifz") mapOf("sard_target" to "هدف السرد","sard_done" to "السرد المنجز","sard_rate" to "نسبة السرد") else emptyMap()))
            records("records","تعريفات الخطط")
        }
        ReportTypeV2.INDIVIDUAL -> {
            records("recorded-attendance","تفاصيل الحضور")
            records("recorded-recitation","تفاصيل التسميع")
            records("recorded-points","النقاط")
            records("recorded-behavior","التربية")
            records("emerald-student-notes","ملاحظات المحفّظ")
        }
        ReportTypeV2.STUDENT_TREND -> {
            add(ContentTable("period-counts","سجلات الفترة",mapOf("attendance" to "الحضور","recitation" to "التسميع")))
            records("recorded-attendance","تفاصيل الحضور")
            records("recorded-recitation","تفاصيل التسميع")
        }
        ReportTypeV2.BEHAVIOR_INDIVIDUAL,ReportTypeV2.BEHAVIOR_GROUP -> {
            add(ContentTable("emerald-education-summary","التقييمات",mapOf("normal" to "طبيعي","good" to "جيد",
                "excellent" to "ممتاز","needs_attention" to "يحتاج متابعة","warning" to "تنبيه","unknown" to "غير مسجل")))
            records("emerald-education-notes","الملاحظات")
            records(if(type==ReportTypeV2.BEHAVIOR_GROUP) "records" else "recorded-behavior","تفاصيل التقييمات")
        }
        ReportTypeV2.AWARDS -> {
            add(ContentTable("emerald-badges","الشارات",mapOf("category" to "الفئة","badge" to "الشارة","month" to "الشهر")))
            records("records","نتائج التكريم")
        }
        ReportTypeV2.GUARDIAN -> Unit // Fixed single-child contract in both JS and Office validators.
        else -> records("records","السجلات")
    }
    if(type in setOf(ReportTypeV2.RECITATION_LOG,ReportTypeV2.RECITATION_MATRIX,ReportTypeV2.INDIVIDUAL,ReportTypeV2.STUDENT_TREND)) {
        add(ContentTable("closed-activity-metrics","مؤشرات النشاط عند توفرها",mapOf(
            "samples" to "السجلات","pages" to "الصفحات المسجلة","pageSamples" to "سجلات بصفحات",
            "quality" to "الجودة الموزونة","qualitySamples" to "سجلات مقيّمة بوزن موجب")))
    }
}

@Composable
internal fun ReportContentEditor(selected:ReportTypeV2, config:MonthlyColumnsV2, onChange:(MonthlyColumnsV2)->Unit) {
    ReportSectionEditor(selected,config,onChange)
    var editing by remember(selected) { mutableStateOf(false) }
    OutlinedButton({ editing=true }) { Text("حقول الجداول والترتيب والقوالب") }
    if(!editing) return
    var draft by remember { mutableStateOf(config) }
    var expanded by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest={editing=false},title={Text("محتوى التقرير")},text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if(selected==ReportTypeV2.GUARDIAN) {
                Text("حقول متابعة الطالب ثابتة لحماية خصوصية الابن.")
            } else {
                Text("ترتيب الصفوف دون تغيير الرتبة أو النقاط")
                ReportRowOrder.entries.forEach { order ->
                    FilterChip(draft.order==order,{draft=draft.copy(order=order)},{Text(order.title)})
                }
                Text("تبقى أعمدة التعريف ثابتة. تظهر الجداول حسب البيانات والأقسام المفعلة. التجميع متاح حيث توجد فئة.")
                tablesFor(selected,draft).forEach { table ->
                    val active=draft.tableColumns[table.id] ?: table.initial
                    OutlinedButton({expanded=if(expanded==table.id) "" else table.id},Modifier.fillMaxWidth()) {
                        Text(table.title+" · "+active.size)
                    }
                    if(expanded==table.id) {
                        if(active.isEmpty()) Text("لا توجد حقول متوافقة مع اختيارك العام. اختر حقول هذا الجدول.")
                        ContentFields(table,active) { fields ->
                            draft=draft.copy(tableColumns=if(fields==null) draft.tableColumns-table.id
                                else draft.tableColumns+(table.id to fields))
                        }
                    }
                }
            }
            Text("قوالب محتوى هذا النوع · حتى ٨ قوالب")
            OutlinedTextField(name,{name=it.take(36)},label={Text("اسم القالب")},singleLine=true)
            TextButton({
                draft=draft.copy(templates=draft.templates+(name.trim() to draft.copy(templates=emptyMap()).encode()))
                name=""
            },enabled=name.isNotBlank() && name.trim() !in draft.templates && draft.templates.size<8) { Text("إضافة قالب") }
            draft.templates.forEach { (label,raw) ->
                Row(verticalAlignment=Alignment.CenterVertically) {
                    TextButton({draft=MonthlyColumnsV2.decode(raw).copy(templates=draft.templates)},Modifier.weight(1f)) { Text("تحميل "+label) }
                    TextButton({draft=draft.copy(templates=draft.templates-label)}) { Text("حذف") }
                }
            }
            TextButton({draft=MonthlyColumnsV2(templates=draft.templates)}) { Text("استعادة المحتوى الافتراضي") }
        }
    },confirmButton={TextButton({onChange(draft);editing=false}) { Text("تطبيق وحفظ") }},
        dismissButton={TextButton({editing=false}) { Text("إلغاء") }})
}

@Composable
private fun ContentFields(table:ContentTable,active:List<String>,onUpdate:(List<String>?)->Unit) {
    (active + table.choices.keys.filterNot { it in active }).forEach { id ->
        val index=active.indexOf(id)
        val label=table.choices.getValue(id)
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Checkbox(index>=0,{onUpdate(if(it) active+id else active-id)},enabled=index<0 || active.size>1)
            Text(label,Modifier.weight(1f))
            if(index>=0) {
                listOf(-1,1).forEach { step ->
                    val to=index+step
                    val direction=if(step<0) "تقديم" else "تأخير"
                    IconButton({onUpdate(active.toMutableList().apply { add(to,removeAt(index)) })},
                        Modifier.semantics { contentDescription="$direction $label" },enabled=to in active.indices) {
                        Text(if(step<0) "↑" else "↓")
                    }
                }
            }
        }
    }
    TextButton({onUpdate(null)}) { Text("إلغاء تخصيص هذا الجدول") }
}
