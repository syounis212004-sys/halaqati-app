package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.StudentLifecycleRules
import com.mohammedsamir.halaqati.model.PlanRow
import com.mohammedsamir.halaqati.model.Student
import com.mohammedsamir.halaqati.ui.components.HalaqatiAlertDialog
import com.mohammedsamir.halaqati.ui.components.HalaqatiLazySelectField
import com.mohammedsamir.halaqati.ui.components.StateNotice
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun StudentLifecycleDialog(student: Student, onDismiss: () -> Unit, onQueued: () -> Unit) {
    val scope = rememberCoroutineScope()
    val states = listOf("active" to "نشط", "inactive" to "غير نشط", "suspended" to "موقوف", "withdrawn" to "منسحب / الأرشيف")
    var target by remember(student.id) { mutableStateOf("") }
    var planChoice by remember(student.id) { mutableStateOf("") }
    var plans by remember(student.id) { mutableStateOf<List<PlanRow>>(emptyList()) }
    var pending by remember(student.id) { mutableStateOf(false) }
    var loading by remember(student.id) { mutableStateOf(true) }
    var saving by remember(student.id) { mutableStateOf(false) }
    var error by remember(student.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(student.id) {
        try {
            val result = withContext(Dispatchers.IO) {
                val repo = AppGraph.repo
                repo.studentStatusRequestState(student.id) to repo.plans(forceRefresh = repo.online())
            }
            pending = result.first != null
            plans = result.second.filter { it.studentId == student.id && it.halaqaId == student.halaqaId && it.scopeType == "student" }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "تعذر قراءة الخطط السابقة" }
        finally { loading = false }
    }
    val today = LocalDate.now(ZoneId.of("Asia/Gaza"))
    val eligible = plans.filter {
        StudentLifecycleRules.canResume(it.status, it.studentStatusPausedAt, it.endDate,
            it.type, student.track, true, it.legacy, it.frozenAt != null, today)
    }
    val needsChoice = target == "active"
    val selected = eligible.firstOrNull { it.id == planChoice }
    HalaqatiAlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("إدارة حالة الطالب") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(student.fullName, style = MaterialTheme.typography.titleMedium)
                Text("الحالة الحالية: " + (states.firstOrNull { it.first == student.status }?.second ?: student.status))
                Text("تغيير الحالة لا يحذف الحضور أو التسميعات أو التقارير أو مراحل الخطة أو ارتباطات أولياء الأمور.")
                if (pending) StateNotice("يوجد طلب محفوظ لهذا الطالب. راجع مركز المزامنة قبل طلب جديد.", "warning")
                else if (loading) Text("جارٍ قراءة سجل الخطط…")
                else {
                    HalaqatiLazySelectField(label = "الحالة الجديدة", selectedKey = target,
                        options = states.filter { it.first != student.status }, onSelected = { target = it; planChoice = "" },
                        modifier = Modifier.fillMaxWidth(), searchable = false)
                    if (needsChoice) {
                        Text("اختر طريقة العودة", style = MaterialTheme.typography.titleSmall)
                        HalaqatiLazySelectField(label = "الخطة", selectedKey = planChoice,
                            options = listOf("new" to "تفعيل دون استئناف؛ إعداد خطة أو متابعة جديدة") +
                                eligible.map { it.id to "استئناف: ${it.title} — حتى ${it.endDate}" },
                            onSelected = { planChoice = it }, modifier = Modifier.fillMaxWidth(), searchable = true)
                        if (plans.any { it.status == "paused" && it.studentStatusPausedAt != null && it.endDate < today.toString() }) {
                            StateNotice("توجد خطة سابقة منتهية. تبقى بتواريخها الأصلية؛ اختر إعداد متابعة جديدة وحدد تواريخها من الخطط الذكية.", "info")
                        }
                        if (eligible.isEmpty()) Text("لا توجد خطة متوقفة مؤهلة للاستئناف تلقائيًا؛ لا تُستأنف الخطة اليدوية أو المؤرشفة أو المنتهية.")
                        if (planChoice == "new") Text("بعد تأكيد المزامنة افتح الخطط الذكية لاختيار البداية والتواريخ والهدف يدويًا. لا تُنشأ خطة تلقائيًا.")
                    } else if (target in StudentLifecycleRules.nonActiveStatuses) {
                        Text("يتوقف ظهور الطالب في الجلسات الجديدة وتُوقف خططه الفردية الفعالة، وتبقى البيانات التاريخية محفوظة.")
                    }
                    Text("يُحفظ الطلب على الجهاز؛ الاستعادة والاستئناف بعد تأكيد الخادم.")
                }
                error?.let { StateNotice(it, "error") }
            }
        },
        confirmButton = {
            Button(enabled = !loading && !pending && !saving && target.isNotBlank() &&
                (!needsChoice || planChoice == "new" || selected != null), onClick = {
                saving = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { AppGraph.repo.requestStudentStatusChange(student.id, target, selected) }
                        onQueued()
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { error = e.message ?: "تعذر حفظ طلب الحالة" }
                    finally { saving = false }
                }
            }) { Text(if (saving) "جاري الحفظ…" else "حفظ الطلب") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("إلغاء") } },
    )
}
