@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.model.Student
import com.mohammedsamir.halaqati.quran.QuranMetadata
import com.mohammedsamir.halaqati.ui.components.HalaqatiLazySelectField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

@Composable
internal fun KhatmApprovalDialog(student: Student, onDismiss: () -> Unit, onQueued: () -> Unit) {
    val scope = rememberCoroutineScope()
    val request by rememberSaveable(student.id) { mutableStateOf(UUID.randomUUID().toString()) }
    var surah by rememberSaveable { mutableStateOf("") }
    var ayah by rememberSaveable { mutableStateOf("") }
    var target by rememberSaveable { mutableStateOf("") }
    var route by rememberSaveable { mutableStateOf("forward_surahs_forward_ayahs") }
    var continuous by rememberSaveable { mutableStateOf(true) }
    var reason by rememberSaveable { mutableStateOf("") }
    var confirmed by rememberSaveable { mutableStateOf(false) }
    var weekdays by remember { mutableStateOf(setOf(0,1,2,3,4)) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var transitionOnlyAvailable by remember(student.id) { mutableStateOf(false) }
    var deferConfiguration by rememberSaveable(student.id) { mutableStateOf(false) }
    LaunchedEffect(student.id) {
        transitionOnlyAvailable = try {
            withContext(Dispatchers.IO) { AppGraph.repo.khatmTransitionOnlyAvailable() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (!transitionOnlyAvailable) deferConfiguration = false
    }
    val s = surah.toIntOrNull()
    val a = ayah.toIntOrNull()
    val p = target.toDoubleOrNull()
    val validPlan = s != null && a != null && a in 1..QuranMetadata.maxAyah(s) && p != null && p.isFinite() && p>0 && p<=604 && weekdays.isNotEmpty()
    val valid = reason.isNotBlank() && confirmed && (if (deferConfiguration) transitionOnlyAvailable else validPlan)
    AlertDialog(onDismissRequest = { if (!saving) onDismiss() },title={Text("اعتماد ختم القرآن")}, text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("اعتماد ${student.fullName} بعد تحقق المحفظ من إتمام القرآن. يبقى تاريخ الحفظ دون تغيير.")
            if (transitionOnlyAvailable) {
                Row {
                    Checkbox(checked=deferConfiguration,onCheckedChange={deferConfiguration=it})
                    Text("اعتماد الختم الآن وإعداد خطة التثبيت لاحقًا")
                }
                if (deferConfiguration) Text("تؤرشف خطط الحفظ الفردية الجارية مع حفظ السجل، ولا تُنشأ خطة تثبيت حتى يحدد المحفظ بدايتها وهدفها وأيامها.")
            }
            if (!deferConfiguration) {
                HalaqatiLazySelectField(label="بداية التثبيت",selectedKey=surah,options=(1..114).map { it.toString() to QuranMetadata.surahName(it) },onSelected={surah=it;ayah=""},modifier=Modifier.fillMaxWidth(),searchable=true)
                OutlinedTextField(value=ayah,onValueChange={ayah=it},label={Text("رقم الآية")},singleLine=true,modifier=Modifier.fillMaxWidth())
                OutlinedTextField(value=target,onValueChange={target=it},label={Text("الهدف الشهري بالصفحات")},singleLine=true,modifier=Modifier.fillMaxWidth())
                HalaqatiLazySelectField(label="الاتجاه",selectedKey=route,options=listOf("forward_surahs_forward_ayahs" to "من الفاتحة إلى الناس","reverse_surahs_forward_ayahs" to "من الناس إلى الفاتحة"),onSelected={route=it},modifier=Modifier.fillMaxWidth(),searchable=false)
                Row { Checkbox(checked=continuous,onCheckedChange={continuous=it});Text("التثبيت المستمر") }
                Text("أيام التسميع")
                listOf("الأحد","الاثنين","الثلاثاء","الأربعاء","الخميس","الجمعة","السبت").forEachIndexed { i,label ->
                    Row { Checkbox(checked=i in weekdays,onCheckedChange={weekdays=if(it) weekdays+i else weekdays-i});Text(label) }
                }
            }
            OutlinedTextField(value=reason,onValueChange={reason=it.take(1000)},label={Text("سبب الاعتماد / كيفية التحقق")},modifier=Modifier.fillMaxWidth())
            Row { Checkbox(checked=confirmed,onCheckedChange={confirmed=it});Text("أقر بأنني تحققت من إتمام حفظ القرآن كاملًا") }
            Text("يُحفظ الطلب محليًا ويُعتمد عند تأكيد الخادم، دون تغيير المسار قبل المزامنة.")
            error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
        }
    },confirmButton={
        TextButton(enabled=valid&&!saving,onClick={
            saving=true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        if (deferConfiguration) AppGraph.repo.requestKhatmTransition(student.id, request, reason)
                        else AppGraph.repo.requestKhatmApproval(student.id,request,"general_hifz",requireNotNull(s),requireNotNull(a),route,requireNotNull(p),continuous,reason,weekdays)
                    }
                    onQueued()
                } catch(e:CancellationException){throw e} catch(e:Exception){error=e.message?:"تعذر حفظ الطلب"} finally {saving=false}
            }
        }){Text(if(saving) "جاري الحفظ…" else "حفظ طلب الاعتماد")}
    },dismissButton={TextButton(enabled=!saving,onClick=onDismiss){Text("إلغاء")}})
}
