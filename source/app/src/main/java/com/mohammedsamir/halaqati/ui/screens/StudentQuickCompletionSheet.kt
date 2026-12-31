package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.model.Student
import com.mohammedsamir.halaqati.ui.components.HalaqatiDatePickerDialog
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradientIconMedallion
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val STRICT_ISO_DATE = Regex("^\\d{4}-\\d{2}-\\d{2}$")

internal fun missingStudentFields(student: Student): List<String> = buildList {
    if (student.nationalId.isNullOrBlank()) add("national_id")
    if (student.dateOfBirth.isNullOrBlank()) add("date_of_birth")
    if (student.guardianPhone.isNullOrBlank()) add("guardian_phone")
    if (student.categoryId.isNullOrBlank()) add("category_id")
}

internal fun missingStudentFieldLabel(field: String): String = when (field) {
    "national_id" -> "رقم الهوية"
    "date_of_birth" -> "تاريخ الميلاد"
    "guardian_phone" -> "جوال ولي الأمر"
    "category_id" -> "الفئة"
    else -> field
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudentQuickCompletionSheet(
    students: List<Student>,
    categoriesByHalaqa: Map<String, List<Pair<String, String>>>,
    onSaveStudent: suspend (student: Student, updatedFields: Map<String, String>) -> Result<Unit>,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var currentIndex by remember(students) { mutableIntStateOf(0) }
    var savedCount by remember(students) { mutableIntStateOf(0) }
    var skippedCount by remember(students) { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var showDobPicker by remember { mutableStateOf(false) }

    QuickActionSheet(onDismissRequest = { if (!saving) onDismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (students.isEmpty() || currentIndex >= students.size) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HalaqatiGradientIconMedallion(
                        gradientColors = listOf(HalaqatiDesignColors.Hero, MaterialTheme.colorScheme.primary),
                        ringColor = HalaqatiDesignColors.AntiqueGold,
                        iconVector = Icons.Default.CheckCircle,
                        sizeDp = 42.dp,
                        iconSizeDp = 22.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (students.isEmpty()) "لا توجد بيانات ناقصة" else "اكتملت جولة الاستكمال",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (students.isEmpty()) {
                                "جميع الطلاب الحاليين لديهم البيانات الأساسية مكتملة."
                            } else {
                                "تم حفظ $savedCount · تم تخطي $skippedCount"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HalaqatiDesignColors.Hero,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(
                        text = "إغلاق",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(8.dp))
                return@QuickActionSheet
            }

            val student = students[currentIndex]
            val missing = remember(student.id, student.nationalId, student.dateOfBirth, student.guardianPhone, student.categoryId) {
                missingStudentFields(student)
            }
            val categoryOptions = remember(student.halaqaId, categoriesByHalaqa) {
                student.halaqaId?.let { categoriesByHalaqa[it] }.orEmpty()
            }

            var nationalId by remember(student.id) { mutableStateOf(student.nationalId.orEmpty()) }
            var dateOfBirth by remember(student.id) { mutableStateOf(student.dateOfBirth.orEmpty().take(10)) }
            var guardianPhone by remember(student.id) { mutableStateOf(student.guardianPhone.orEmpty()) }
            var selectedCategoryId by remember(student.id) { mutableStateOf(student.categoryId.orEmpty()) }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HalaqatiGradientIconMedallion(
                    gradientColors = listOf(HalaqatiDesignColors.Hero, MaterialTheme.colorScheme.primary),
                    ringColor = HalaqatiDesignColors.AntiqueGold,
                    iconVector = Icons.Default.PersonSearch,
                    sizeDp = 40.dp,
                    iconSizeDp = 20.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "إكمال البيانات الناقصة",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${currentIndex + 1} من ${students.size}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = { if (!saving) onDismiss() },
                    modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
                ) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق")
                }
            }

            LinearProgressIndicator(
                progress = { ((currentIndex + 1).toFloat() / students.size.toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = HalaqatiDesignColors.AntiqueGold,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = student.fullName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (missing.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            missing.forEach { field ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = HalaqatiDesignColors.GoldSoft,
                                    border = BorderStroke(1.dp, HalaqatiDesignColors.Gold),
                                ) {
                                    Text(
                                        text = "ناقص: ${missingStudentFieldLabel(field)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = HalaqatiDesignColors.Ink,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = nationalId,
                onValueChange = { value ->
                    nationalId = value.filter { it.isDigit() }
                    errorText = null
                },
                label = { Text("رقم الهوية") },
                leadingIcon = { Icon(Icons.Default.Badge, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                enabled = !saving,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = dateOfBirth,
                onValueChange = { value ->
                    dateOfBirth = value.trim()
                    errorText = null
                },
                label = { Text("تاريخ الميلاد (YYYY-MM-DD)") },
                leadingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                trailingIcon = {
                    IconButton(
                        onClick = { showDobPicker = true },
                        enabled = !saving,
                        modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
                    ) {
                        Icon(Icons.Default.CalendarMonth, contentDescription = "اختيار التاريخ")
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                enabled = !saving,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = guardianPhone,
                onValueChange = { value ->
                    guardianPhone = value.filter { it.isDigit() }
                    errorText = null
                },
                label = { Text("جوال ولي الأمر") },
                leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                enabled = !saving,
                modifier = Modifier.fillMaxWidth(),
            )

            if (categoryOptions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "الفئة",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        categoryOptions.forEach { (catId, catName) ->
                            val selected = selectedCategoryId == catId
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (!saving) {
                                        selectedCategoryId = catId
                                        errorText = null
                                    }
                                },
                                label = {
                                    Text(
                                        text = catName,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                            )
                        }
                    }
                }
            }

            errorText?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = {
                        if (!saving) {
                            errorText = null
                            skippedCount += 1
                            currentIndex += 1
                        }
                    },
                    enabled = !saving,
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(
                        text = "تخطي",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Button(
                    onClick = {
                        val nid = nationalId.trim()
                        val dob = dateOfBirth.trim()
                        val phone = guardianPhone.trim()
                        val cat = selectedCategoryId.trim()

                        if (nid.isNotEmpty() && !nid.all { it.isDigit() }) {
                            errorText = "رقم الهوية يجب أن يحتوي على أرقام فقط."
                            return@Button
                        }
                        if (phone.isNotEmpty() && !phone.all { it.isDigit() }) {
                            errorText = "رقم الجوال يجب أن يحتوي على أرقام فقط."
                            return@Button
                        }
                        if (dob.isNotEmpty()) {
                            val validDate = STRICT_ISO_DATE.matches(dob) && runCatching { LocalDate.parse(dob) }.isSuccess
                            if (!validDate) {
                                errorText = "تاريخ الميلاد يجب أن يكون بصيغة YYYY-MM-DD."
                                return@Button
                            }
                        }

                        val updates = buildMap {
                            if (nid.isNotEmpty() && nid != student.nationalId.orEmpty()) put("national_id", nid)
                            if (dob.isNotEmpty() && dob != student.dateOfBirth.orEmpty().take(10)) put("date_of_birth", dob)
                            if (phone.isNotEmpty() && phone != student.guardianPhone.orEmpty()) put("guardian_phone", phone)
                            if (cat.isNotEmpty() && cat != student.categoryId.orEmpty()) put("category_id", cat)
                        }

                        if (updates.isEmpty()) {
                            errorText = null
                            skippedCount += 1
                            currentIndex += 1
                            return@Button
                        }

                        scope.launch {
                            saving = true
                            errorText = null
                            try {
                                val res = onSaveStudent(student, updates)
                                res.onSuccess {
                                    savedCount += 1
                                    currentIndex += 1
                                }.onFailure { err ->
                                    errorText = err.message ?: "تعذر حفظ بيانات الطالب"
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                errorText = e.message ?: "تعذر حفظ بيانات الطالب"
                            } finally {
                                saving = false
                            }
                        }
                    },
                    enabled = !saving,
                    modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HalaqatiDesignColors.Hero,
                        contentColor = Color.White,
                    ),
                ) {
                    if (saving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color.White,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = "حفظ والتالي",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                TextButton(
                    onClick = { if (!saving) onDismiss() },
                    enabled = !saving,
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) {
                    Text(
                        text = "إغلاق",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))

            if (showDobPicker) {
                val initialDate = runCatching { LocalDate.parse(dateOfBirth.trim()) }
                    .getOrElse { LocalDate.now().minusYears(10) }
                HalaqatiDatePickerDialog(
                    initial = initialDate,
                    title = "اختر تاريخ الميلاد",
                    onDismiss = { showDobPicker = false },
                    onConfirm = { picked ->
                        dateOfBirth = picked.toString()
                        errorText = null
                        showDobPicker = false
                    },
                )
            }
        }
    }
}
