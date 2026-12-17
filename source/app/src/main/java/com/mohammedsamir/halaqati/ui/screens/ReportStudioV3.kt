package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import com.mohammedsamir.halaqati.ui.theme.CairoFamily
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2 as Type
import com.mohammedsamir.halaqati.documents.ReportDocumentType as Document

internal fun Type.document(program: Boolean): String? = when (this) {
    Type.SUMMARY_COMPACT -> if (program) null else Document.HALAQA
    Type.PROGRAM -> if (program) Document.HALAQA else null
    Type.ATTENDANCE -> Document.ATTENDANCE
    Type.RECITATION_MATRIX -> Document.RECITATIONS
    Type.POINTS -> if (program) null else Document.POINTS
    Type.LEADERS -> if (program) null else Document.LEADERS
    Type.WEEKLY -> if (program) null else Document.WEEKLY
    Type.GUARDIAN -> if (program) null else Document.STUDENTS
    else -> null
}

private val categories = listOf("الكل", "الأداء العام", "التسميع والخطط", "الطلاب والتربية", "البرامج والتكريم")
private val cards = mapOf(
    Type.SUMMARY_COMPACT to Triple(1, Icons.Default.Assessment, "نظرة عامة على الحلقة"),
    Type.SUMMARY_ANALYTIC to Triple(1, Icons.Default.Insights, "تحليل مؤشرات الأداء"),
    Type.RECITATION_MATRIX to Triple(2, Icons.Default.GridView, "الطلاب حسب الجلسات"),
    Type.RECITATION_LOG to Triple(2, Icons.Default.MenuBook, "تفاصيل كل تسميع"),
    Type.WEEKLY to Triple(1, Icons.Default.DateRange, "متابعة الأسبوع"),
    Type.MONTHLY to Triple(1, Icons.Default.CalendarMonth, "حصيلة الشهر"),
    Type.PLANS to Triple(2, Icons.Default.Checklist, "خطط الحفظ والتثبيت"),
    Type.INDIVIDUAL to Triple(3, Icons.Default.Person, "ملف الطالب"),
    Type.GUARDIAN to Triple(3, Icons.Default.FamilyRestroom, "متابعة الأبناء"),
    Type.STUDENT_TREND to Triple(3, Icons.Default.TrendingUp, "الإنجاز عبر الزمن"),
    Type.ATTENDANCE to Triple(1, Icons.Default.FactCheck, "الالتزام بالجلسات"),
    Type.BEHAVIOR_INDIVIDUAL to Triple(3, Icons.Default.PersonOutline, "ملاحظات الطالب"),
    Type.BEHAVIOR_GROUP to Triple(3, Icons.Default.Groups, "ملاحظات الحلقة"),
    Type.POINTS to Triple(1, Icons.Default.Stars, "رصيد الطلاب"),
    Type.LEADERS to Triple(1, Icons.Default.Leaderboard, "ترتيب الطلاب"),
    Type.AWARDS to Triple(4, Icons.Default.EmojiEvents, "الجوائز والإنجازات"),
    Type.PROGRAM to Triple(4, Icons.Default.School, "متابعة البرنامج"),
    Type.COURSE_COMPLETION to Triple(4, Icons.Default.TaskAlt, "إتمام الدورات"),
    Type.COMPETITION to Triple(4, Icons.Default.Flag, "نتائج المسابقات"),
)

@Composable
internal fun StudioTheme(content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val colors = if (scheme.background.luminance() < .5f) scheme.copy(
        background = Color(0xFF101416), surface = Color(0xFF1B2325),
        surfaceContainer = Color(0xFF242E30), primary = Color(0xFFA0DDC8),
        onPrimary = Color(0xFF13392E), primaryContainer = Color(0xFF203A32),
        outlineVariant = Color(0xFF30393A), onSurface = Color(0xFFEEF2F1),
        onSurfaceVariant = Color(0xFFA8B6B3), tertiary = Color(0xFFD4BA80)
    ) else scheme.copy(background = Color(0xFFF4F7F6), surface = Color.White,
        primary = Color(0xFF176E57), onPrimary = Color.White, primaryContainer = Color(0xFFDFF3EB))
    MaterialTheme(colorScheme = colors) {
        Surface(color = colors.background, content = content)
    }
}

@Composable
internal fun StudioPicker(selected: Type, program: Boolean, preferences: ReportPreferences? = null, choose: (Type) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableIntStateOf(0) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    var favorites by remember(preferences) { mutableStateOf(preferences?.ids("stars").orEmpty()) }
    var recent by remember(preferences) { mutableStateOf(preferences?.ids("recent").orEmpty()) }
    val options = if (preferences == null) categories else categories + listOf("المفضلة", "الأخيرة")
    val pool = if (category == 6) recent.mapNotNull { id -> reportStudioCatalog.keys.find { it.wireName == id } }
        else reportStudioCatalog.keys.toList()
    val matches = pool.filter { type ->
        (category == 0 || cards.getValue(type).first == category || (category == 5 && type.wireName in favorites)) &&
            (reportStudioCatalog.getValue(type).contains(query.trim()) || type.wireName.contains(query.trim(), true))
    }
    val overview = category == 0 && query.isBlank()
    val visible = if (!overview || expanded) matches else {
        val main = if (program) listOf(Type.PROGRAM, Type.ATTENDANCE, Type.RECITATION_MATRIX, Type.PLANS)
            else matches.take(4)
        if (selected in main) main else main.take(3) + selected
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("اختيار التقرير", Modifier.weight(1f), fontFamily = CairoFamily, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            if (preferences != null) {
                val id = selected.wireName
                IconToggleButton(id in favorites, { enabled ->
                    favorites = if (enabled) favorites + id else favorites - id
                    preferences.store("stars", favorites)
                }) {
                    Icon(if (id in favorites) Icons.Default.Star else Icons.Default.StarBorder,
                        "المفضلة · " + reportStudioCatalog.getValue(selected))
                }
            }
        }
        OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true,
            shape = RoundedCornerShape(14.dp), leadingIcon = { Icon(Icons.Default.Search, null) },
            placeholder = { Text("ابحث في ${reportStudioCatalog.size} تقريرًا") },
            trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Default.Close, "مسح") } })
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { index, label ->
                FilterChip(category == index, { category = index }, { Text(label) }, shape = RoundedCornerShape(24.dp))
            }
        }
        if (visible.isEmpty()) Text("لا توجد نتائج مطابقة ضمن هذه الفئة")
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = when {
                LocalDensity.current.fontScale > 1.35f && maxWidth < 440.dp -> 1
                maxWidth >= 720.dp -> 4
                else -> 2
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                visible.chunked(columns).forEach { row ->
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { type ->
                            val checked = selected == type
                            val (_, image, caption) = cards.getValue(type)
                            Surface(onClick = {
                                recent = (listOf(type.wireName) + recent).distinct().take(8)
                                preferences?.store("recent", recent)
                                choose(type)
                            }, selected = checked,
                                modifier = Modifier.weight(1f).fillMaxHeight(), shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, if (checked) colors.primary else colors.outlineVariant),
                                color = if (checked) colors.primaryContainer else colors.surface, contentColor = colors.onSurface) {
                                Column(Modifier.padding(12.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Icon(image, null, tint = colors.primary)
                                        if (checked) Icon(Icons.Default.CheckCircle, "محدد", tint = colors.primary)
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text(reportStudioCatalog.getValue(type), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    Text(caption, color = colors.onSurfaceVariant, fontSize = 12.sp)
                                }
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (overview) TextButton({ expanded = !expanded }, Modifier.fillMaxWidth()) {
            Text(if (expanded) "عرض أقل" else "عرض جميع التقارير (${matches.size})")
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
        }
    }
}

internal class ReportPreferences(context: android.content.Context, account: String, role: String, program: Boolean) {
    private val prefs = context.getSharedPreferences("studio-v3", android.content.Context.MODE_PRIVATE)
    private val prefix = "$account/$role/$program/"

    fun load(type: String, fallback: NativeReportStyle): NativeReportStyle {
        val raw = prefs.getString(prefix + type, null) ?: return fallback
        return runCatching {
            val value = org.json.JSONObject(raw)
            val columns = value.getJSONArray("columns")
            fallback.copy(
                title = value.getString("title"), footer = value.getString("footer"),
                orientation = ReportOrientation.valueOf(value.getString("orientation")),
                fontFamily = value.getString("font"), fontScale = value.getDouble("scale").toFloat(),
                primaryColor = value.getLong("primary"), textColor = value.getLong("text"),
                logoMode = value.getString("logo"), includeTeacher = value.getBoolean("teacher"),
                includePhotos = value.getBoolean("photos"), includeBirthDate = value.getBoolean("birth"),
                visibleColumns = (0 until columns.length()).map { columns.getString(it) }.toSet().intersect(fallback.visibleColumns)
            )
        }.getOrDefault(fallback)
    }

    fun save(type: String, style: NativeReportStyle) {
        val value = org.json.JSONObject().put("title", style.title).put("footer", style.footer)
            .put("orientation", style.orientation.name).put("font", style.fontFamily)
            .put("scale", style.fontScale.toDouble()).put("primary", style.primaryColor)
            .put("text", style.textColor).put("logo", style.logoMode).put("teacher", style.includeTeacher)
            .put("photos", style.includePhotos).put("birth", style.includeBirthDate)
            .put("columns", org.json.JSONArray(style.visibleColumns))
        prefs.edit().putString(prefix + type, value.toString()).apply()
    }

    fun ids(key: String) = prefs.getString(prefix + key, "").orEmpty().split(",").filter(String::isNotEmpty)
    fun store(key: String, values: List<String>) = prefs.edit().putString(prefix + key, values.joinToString(",")).apply()
}

@Composable
internal fun StudioHeading(modifier: Modifier = Modifier) {
    Text("استوديو التقارير", modifier, fontWeight = FontWeight.Bold,
        fontSize = 25.sp, lineHeight = 36.sp, fontFamily = CairoFamily)
}

@Composable
internal fun StudioScopeCard(name: String, details: String, onClick: () -> Unit) {
    OutlinedCard(onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.DateRange, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(name, fontWeight = FontWeight.Bold)
                Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Default.Tune, "تعديل النطاق")
        }
    }
}
