package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2
import com.mohammedsamir.halaqati.data.report.emeraldComprehensiveTypes
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2.*

@Composable
private fun SectionOption(label:String, checked:Boolean, onChange:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(checked, role=Role.Checkbox, onValueChange=onChange),
        verticalAlignment=Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange=null)
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

@Composable
internal fun ReportSectionEditor(selected: ReportTypeV2, config: MonthlyColumnsV2, onChange: (MonthlyColumnsV2)->Unit) {
    if (selected == GUARDIAN) return
    val compact = selected in emeraldComprehensiveTypes
    val matrix = selected == RECITATION_MATRIX || selected == ATTENDANCE
    val education = selected == BEHAVIOR_GROUP || selected == BEHAVIOR_INDIVIDUAL
    if (compact || matrix || education || selected == INDIVIDUAL || selected == PLANS) {
        SectionOption("إرفاق السجلات التفصيلية", config.includeDetails) { onChange(config.copy(includeDetails=it)) }
    }
    val sections = buildMap {
        if (compact) {
            put("emerald-final","ملخص الحضور الختامي")
            put("emerald-no-recitation","طلاب دون تسميع مسجل")
            put("chart-attendance","رسم توزيع الحضور")
            put("chart-pages","رسم توزيع صفحات التسميع")
            put("emerald-weekly","الرسم الأسبوعي وبياناته")
            put("emerald-categories","رسم الفئات وبياناته")
        } else {
            put("recorded-counts","أعداد السجلات")
            if (selected == INDIVIDUAL) {
                put("emerald-student-profile","بطاقة الطالب")
                put("emerald-student-notes","ملاحظات المحفّظ")
            }
            if (selected == STUDENT_TREND) put("period-counts","السجلات حسب الفترة")
            if (selected == RECITATION_MATRIX) put("emerald-matrix-no-recitation","طلاب دون تسميع مسجل")
            if (education) {
                put("emerald-education-notes","الملاحظات التربوية")
                put("chart-behavior","رسم الحالات التربوية")
            }
        }
    }
    val indicators = when {
        compact -> listOf("active" to "الطلاب النشطون","sessions" to "الجلسات المغلقة","rate" to "نسبة الحضور",
            "pages" to "إجمالي الصفحات","hifz" to "صفحات الحفظ","sard" to "صفحات السرد",
            "tathbit" to "صفحات التثبيت","absence" to "الغياب المسجل").map { "emerald-"+it.first to it.second }
        selected == PLANS -> listOf("الطلاب النشطون","طلاب لهم أرشيف","السجلات المؤرشفة","طلاب دون أرشيف مرئي")
            .mapIndexed { i,label -> "emerald-plan-kpi-$i" to label }
        matrix -> listOf("الطلاب النشطون","الجلسات المغلقة","سجلات الحضور",if(selected==ATTENDANCE)"الغياب المسجل" else "سجلات التسميع")
            .mapIndexed { i,label -> "emerald-matrix-kpi-$i" to label }
        selected == AWARDS -> listOf("emerald-badge-count" to "الشارات","emerald-badge-students" to "طلاب حصلوا على شارات","emerald-award-count" to "نتائج التكريم")
        education -> listOf("normal" to "طبيعي","good" to "جيد","excellent" to "ممتاز","needs_attention" to "يحتاج متابعة","warning" to "تنبيه")
            .map { "emerald-behavior-"+it.first to it.second }
        else -> emptyList()
    }
    var expanded by remember(selected) { mutableStateOf(false) }
    TextButton(onClick={expanded=!expanded}) { Text(if(expanded)"طي الأقسام والمؤشرات" else "تخصيص الأقسام والمؤشرات") }
    if (!expanded) return
    for ((id,label) in sections) SectionOption(label,id !in config.hiddenSections) { show ->
        onChange(config.copy(hiddenSections=if(show) config.hiddenSections-id else config.hiddenSections+id))
    }
    if (indicators.isNotEmpty()) Text("المؤشرات • تُخفى الرسوم التي تتطلب مؤشرات مستبعدة", style=MaterialTheme.typography.labelLarge)
    for ((id,label) in indicators) SectionOption(label,id !in config.hiddenKpis) { show ->
        onChange(config.copy(hiddenKpis=if(show) config.hiddenKpis-id else config.hiddenKpis+id))
    }
}
