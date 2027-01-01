package com.mohammedsamir.halaqati.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.model.SessionRow
import com.mohammedsamir.halaqati.model.Student
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.ui.components.AppTopBar
import com.mohammedsamir.halaqati.ui.components.GoldenFeatureHero
import com.mohammedsamir.halaqati.ui.components.HalaqaCardData
import com.mohammedsamir.halaqati.ui.components.HalaqaManagementCard
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradients
import com.mohammedsamir.halaqati.ui.components.HomeShortcuts
import com.mohammedsamir.halaqati.ui.components.PatternLevel
import com.mohammedsamir.halaqati.ui.components.TodayHeroCard
import com.mohammedsamir.halaqati.ui.components.nourPattern
import com.mohammedsamir.halaqati.ui.screens.DonorImpactContent
import com.mohammedsamir.halaqati.ui.screens.DonorImpactData
import com.mohammedsamir.halaqati.ui.screens.GoldenSessionCard
import com.mohammedsamir.halaqati.ui.screens.GoldenStudentCard
import com.mohammedsamir.halaqati.ui.screens.GuardianAchievementsContent
import com.mohammedsamir.halaqati.ui.screens.GuardianCompetitionContent
import com.mohammedsamir.halaqati.ui.screens.OrgCenter
import com.mohammedsamir.halaqati.ui.screens.OrgCenterCard
import com.mohammedsamir.halaqati.ui.screens.OrgHalaqa
import com.mohammedsamir.halaqati.ui.screens.OrgPerson
import com.mohammedsamir.halaqati.ui.screens.ProgramDailyContent
import com.mohammedsamir.halaqati.ui.screens.ProgramDay
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

internal enum class GuideRoute { TEACHER, SUPERVISOR, ADMIN, GUARDIAN, DONOR, PROGRAM }

/** General pages are public explanations; role pages only launch a guide for the selected role. */
internal fun guideForPage(page: StoryboardPage, role: Int): GuideRoute? {
    if (page.scene == 0 || page.scene == 6 || page.scene == 10) return null
    if (page.title == "التسميع والتلاوة والتجويد") return null
    if (page.destinations.isEmpty()) return null
    return when (roleTypes.getOrNull(role)) {
        UserRole.TEACHER -> GuideRoute.TEACHER
        UserRole.SUPERVISOR -> GuideRoute.SUPERVISOR
        UserRole.ADMIN -> GuideRoute.ADMIN
        UserRole.GUARDIAN, UserRole.STUDENT -> GuideRoute.GUARDIAN
        UserRole.OBSERVER -> GuideRoute.DONOR
        else -> null
    }
}

private val sampleStudents = listOf(
    Student("tour-student-1", "طالب تدريبي ١", categoryId = "tour-category", halaqaId = "tour-halaqa", nationalId = "تدريبي", dateOfBirth = "2014-01-01"),
    Student("tour-student-2", "طالب تدريبي ٢", track = "tathbit", halaqaId = "tour-halaqa", nationalId = "تدريبي", dateOfBirth = "2013-01-01"),
)

@Composable
internal fun GuidedEntry(page: StoryboardPage, route: GuideRoute, onOpen: () -> Unit) {
    // Do not draw a replica of an authenticated page; open the shared production view.
    val c = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = c.surfaceContainerLow,
        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
        shadowElevation = 2.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(HalaqatiDesignColors.Hero)
                    .nourPattern(PatternLevel.Card, Color.White)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = HalaqatiDesignColors.GoldCtaBg,
                    contentColor = HalaqatiDesignColors.GoldCtaInk,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = page.title.substringAfter("• "),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = "واجهة من حلقاتي ببيانات تدريبية محلية",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFE3ECE7),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = HalaqatiDesignColors.Hero,
                    border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                ) {
                    Text(
                        text = "دون حساب",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = when (route) {
                        GuideRoute.TEACHER -> "ابدأ من لوحة اليوم، ثم افتح الجلسة واختر الطالب وجرّب المصحف."
                        GuideRoute.SUPERVISOR -> "افتح تفاصيل الحلقة وراجع بيانات الطلاب دون تعديلها."
                        GuideRoute.ADMIN -> "افتح المركز والحلقات واطلع على تفاصيل الكادر."
                        GuideRoute.GUARDIAN -> "غيّر الطالب والفترة في شاشة الإنجازات والمنافسة الأصلية."
                        GuideRoute.DONOR -> "تصفّح صفحة الأثر والتقرير وسجل الدعم، وجرّب الاقتراح المحلي."
                        GuideRoute.PROGRAM -> "افتح لوحة البرنامج الأصلية ثم جرّب التقييم التربوي."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.onSurface,
                )
                Button(
                    onClick = onOpen,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HalaqatiDesignColors.GoldCtaBg,
                        contentColor = HalaqatiDesignColors.GoldCtaInk,
                    ),
                ) {
                    Text("افتح الجولة التفاعلية", fontWeight = FontWeight.Bold)
                }
                Text(
                    text = "عرض تدريبي فقط • دون اتصال أو حفظ بيانات حقيقية",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.onSurfaceVariant,
                )
            }
        }
    }
}

/** Local route state only. No authenticated navigation, repository, Room, account or production callbacks. */
@Composable
internal fun GuidedProductTour(route: GuideRoute, onExit: () -> Unit) {
    var step by rememberSaveable(route) { mutableIntStateOf(0) }
    var notice by rememberSaveable(route) { mutableStateOf("") }
    var mushaf by remember { mutableIntStateOf(0) }
    val reduced = LocalReducedMotion.current
    val end = when (route) { GuideRoute.TEACHER -> 4; GuideRoute.GUARDIAN, GuideRoute.PROGRAM -> 1; else -> 0 }
    val next = { if (step < end) { step++; notice = "" } else onExit() }
    BackHandler {
        if (mushaf != 0) mushaf = 0 else if (step > 0) step-- else onExit()
    }
    if (mushaf != 0) {
        key(mushaf) { DemoMushafContent(tilawah = mushaf == 2, onDismiss = { mushaf = 0; step = 4 }) }
        return
    }
    val instruction = when (route) {
        GuideRoute.TEACHER -> listOf("اضغط فتح جلسة اليوم في بطاقة الرئيسية.", "افتح جلسة اليوم من سجل الجلسات.", "وسّع بطاقة الطالب، ثم اضغط تسميع اليوم.", "اختر وضع الحفظ أو التلاوة والتجويد.", "هذه نهاية التدريب. لم يُحفظ أي تسميع خارج الجولة.")[step]
        GuideRoute.SUPERVISOR -> "اضغط بطاقة الحلقة لعرض المحفظ والمشرف والفئات."
        GuideRoute.ADMIN -> "اضغط المركز لعرض الحلقات والكادر المرتبط به."
        GuideRoute.GUARDIAN -> if (step == 0) "غيّر الفترة أو الطالب في شاشة الإنجازات." else "غيّر المسار والفترة ونطاق المنافسة."
        GuideRoute.DONOR -> "تصفّح التقرير وسجل عطائك. جميع الأمثلة محلية."
        GuideRoute.PROGRAM -> if (step == 0) "اضغط جلسات اليوم في لوحة البرنامج." else "حرّك شريط التقييم الأصلي؛ لا تُرسل النتيجة."
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            CoachBar(instruction, step, end, onExit)
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp)) {
                val body: @Composable (Int) -> Unit = { current ->
                    when (route) {
                        GuideRoute.TEACHER -> TeacherGuide(current, onAdvance = { step = it; notice = "" }, onMushaf = { mushaf = it }, onNotice = { notice = it })
                        GuideRoute.SUPERVISOR -> HalaqaGuide(readOnly = true, onNotice = { notice = it })
                        GuideRoute.ADMIN -> OrganizationGuide(onNotice = { notice = it })
                        GuideRoute.GUARDIAN -> GuardianGuide(current)
                        GuideRoute.DONOR -> DonorGuide(onNotice = { notice = it })
                        GuideRoute.PROGRAM -> if (current == 0) {
                            ProgramDailyContent(
                                scopeName = "برنامج تأهيلي تدريبي", hasScope = true,
                                data = ProgramDay(18, 2, 16, 2, 12, listOf("tour-student-1" to "طالب تدريبي ١")),
                                error = false, role = UserRole.TEACHER,
                                navigate = { if (it == "session_today" || it == "sessions") step = 1 else notice = "هذا المسار محمي؛ الجولة لا تفتح حسابًا فعليًا." },
                                onRefresh = { notice = "تم تحديث المثال المحلي" },
                            )
                        } else {
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) { EducationDemo() }
                        }
                    }
                }
                if (reduced) body(step) else AnimatedContent(targetState = step, modifier = Modifier.fillMaxSize(), label = "guided-screen") { current -> body(current) }
            }
            if (notice.isNotBlank()) Text(notice, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { if (step > 0) step-- else onExit() }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("رجوع") }
                Button(onClick = next, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text(if (step == end) "إنهاء التدريب" else "التالي") }
            }
        }
    }
}

@Composable
private fun CoachBar(instruction: String, step: Int, end: Int, onExit: () -> Unit) {
    val reduced = LocalReducedMotion.current
    val entrance = remember { Animatable(1f) }
    LaunchedEffect(instruction, reduced) {
        if (!reduced) {
            entrance.snapTo(.94f)
            entrance.animateTo(1f, tween(350))
        } else entrance.snapTo(1f)
    }
    Surface(Modifier.fillMaxWidth().padding(8.dp).graphicsLayer { scaleX = entrance.value; scaleY = entrance.value },
        shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("تدريب محلي • ${step + 1}/${end + 1}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = onExit) { Text("خروج من التدريب") }
            }
            Text(instruction, style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(progress = { (step + 1f) / (end + 1f) }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun TeacherGuide(step: Int, onAdvance: (Int) -> Unit, onMushaf: (Int) -> Unit, onNotice: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val today = remember { LocalDate.now().toString() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (step) {
            0 -> {
                AppTopBar("لوحة اليوم", kicker = "المحفظ • تدريب محلي")
                TodayHeroCard(
                    icon = Icons.Default.PlayArrow, title = "جلسة اليوم", subtitle = "تابع حضور الطلاب والتسميع",
                    loaded = true, offDay = false, waitingForSession = false, present = 18, waiting = 6,
                    heard = 12, onStart = { onAdvance(1) },
                )
                HomeShortcuts(showPlans = true, role = UserRole.TEACHER, navigate = { destination ->
                    when (destination) {
                        "sessions" -> onAdvance(1)
                        "students" -> onAdvance(2)
                        "quran" -> onAdvance(3)
                        else -> onNotice("هذه الوظيفة متاحة بعد تسجيل الدخول؛ التدريب يشرح مسار التسميع.")
                    }
                })
            }
            1 -> {
                AppTopBar("الجلسات", kicker = "سجل الجلسات اليومية")
                GoldenSessionCard(
                    session = SessionRow("tour-session", "tour-halaqa", today, "tasmee", "جلسة الحفظ • تدريب", "active"),
                    onClick = { onAdvance(2) }, onEdit = { onNotice("تعديل تجريبي فقط") },
                    onArchive = { onNotice("الأرشفة لا تنفّذ في التدريب") }, onRestore = { onNotice("استعادة تجريبية فقط") },
                    onDelete = { onNotice("الحذف محمي، ولا يُنفذ في التدريب") },
                )
            }
            2 -> {
                AppTopBar("الطلاب", kicker = "طلاب الجلسة التدريبية")
                sampleStudents.forEach { student ->
                    GoldenStudentCard(
                        student = student, halaqaName = "حلقة تدريبية", categoryName = "فئة نموذجية", secondaryHalaqaNames = emptyList(),
                        snapshot = null, monthStats = JSONObject().put("hifz_pages", 8).put("review_pages", 12).put("absent", 1),
                        programContext = false, expanded = expanded == student.id,
                        onToggle = { expanded = if (expanded == student.id) null else student.id },
                        onOpenProfile = { onNotice("ملف الطالب الكامل محمي بعد الدخول") },
                        onRecitation = { onAdvance(3) },
                        onPlan = { onNotice("الخطط الفعلية محمية بعد الدخول") },
                        onEdit = { onNotice("لا تُعدّل بيانات الطلاب في التدريب") }, localPreview = true,
                    )
                }
            }
            3 -> {
                AppTopBar("التسميع والتلاوة")
                OnboardingMushafDemo(onMushaf)
            }
            else -> {
                AppTopBar("انتهاء التدريب")
                GoldenFeatureHero("أحسنت", "جرّبت أدوات المصحف الحقيقي. لم تُرسل أي نتيجة.", badge = "محلي")
                Button(onClick = { onAdvance(3) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("إعادة تجربة المصحف") }
            }
        }
    }
}

@Composable
private fun HalaqaGuide(readOnly: Boolean, onNotice: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AppTopBar("الحلقات والفئات", kicker = "عرض تدريبي من واجهة الإدارة")
        HalaqaManagementCard(
            data = HalaqaCardData(
                name = "حلقة تدريبية",
                typeLabel = "حلقة أساسية",
                statusLabel = "نشطة",
                statusActive = true,
                place = "مركز تدريبي",
                schedule = "بعد العصر",
                programMeta = "",
                studentCount = 24,
                categoryCount = 2,
                supervisorCount = 1,
                supervisors = "مشرف تدريبي",
                teachers = "محفظ تدريبي",
                gradient = HalaqatiGradients.Deep,
            ),
            expanded = expanded, onToggle = { expanded = !expanded },
            logo = { Image(painterResource(R.drawable.launcher_legacy), null, Modifier.size(44.dp)) },
            menu = {}, notice = {}, details = { Text("الفئات: الحفظ والتثبيت") },
            actions = {
                if (readOnly) OutlinedButton(onClick = { onNotice("يمكنك المتابعة ضمن نطاق الإشراف بعد تسجيل الدخول.") }) { Text("متابعة الحلقة") }
            },
        )
    }
}

@Composable
private fun OrganizationGuide(onNotice: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val center = remember {
        val teacher = OrgPerson("tour-teacher", "محفظ تدريبي", null, "teacher", "tour-association", false)
        val supervisor = OrgPerson("tour-supervisor", "مشرف تدريبي", null, "supervisor", "tour-association", false)
        OrgCenter("tour-center", "مركز تدريبي", "center", null,
            listOf(OrgHalaqa("tour-halaqa", "حلقة تدريبية", "tour-association", "tour-center", listOf(teacher), listOf(supervisor), 24)))
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AppTopBar("الهيكل الإداري", kicker = "مسؤول النظام • تدريب")
        OrgCenterCard(center, open, false, { open = !open }, null, null, onMove = { onNotice("النقل محمي") }, localPreview = true)
    }
}

private fun sampleAchievements(id: String, from: String, to: String): Pair<JSONObject, JSONArray> {
    val days = runCatching { java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(from), LocalDate.parse(to)).toInt() + 1 }.getOrDefault(7).coerceIn(1, 90)
    val child = sampleStudents.first { it.id == id }
    val ranks = JSONObject()
    listOf("hifz", "review", "sard", "tathbit").forEachIndexed { index, track ->
        ranks.put(track, JSONObject().put("pages", days * (index + 1) / 4.0))
    }
    val dashboard = JSONObject().put("ranks", ranks).put("attendance", JSONObject().put("present", days * 3 / 4).put("absent", 1).put("excused", 0).put("late", 1))
    val badges = JSONArray().put(JSONObject().put("title", if (child.track == "tathbit") "إنجاز التثبيت" else "إنجاز الحفظ").put("description", "شارة تدريبية، لا تُمنح لطالب حقيقي").put("period_month", to.take(7)))
    return dashboard to badges
}

@Composable
private fun GuardianGuide(step: Int) {
    if (step == 0) {
        GuardianAchievementsContent(loadChildren = { sampleStudents }, loadAchievements = { id, from, to -> sampleAchievements(id, from, to) })
    } else {
        GuardianCompetitionContent(fetchChildren = { sampleStudents }, loadBoard = { id, track, _, from, to ->
            val count = sampleAchievements(id, from, to).first.optJSONObject("ranks")?.optJSONObject(track)?.optDouble("pages") ?: 0.0
            JSONArray().put(JSONObject().put("rank", 1).put("student_id", id).put("student_name", sampleStudents.first { it.id == id }.fullName).put("pages", count).put("safety", 92).put("is_current", true))
        })
    }
}

@Composable
private fun DonorGuide(onNotice: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        AppTopBar("أثري", kicker = "المانح • تدريب محلي")
        Box(Modifier.weight(1f)) {
            DonorImpactContent(
                load = { month -> DonorImpactData(
                    impact = JSONObject().put("pledges", 3).put("delivered", 2).put("beneficiaries", 24).put("months", JSONArray().put(month.toString())),
                    pledges = listOf(JSONObject().put("title", "كفالة تدريبية").put("period", month.toString()).put("status", "delivered")),
                    news = listOf(JSONObject().put("title", "إنجاز تدريبي").put("body", "نموذج لخبر الحلقة").put("created_at", "$month-01")),
                    report = JSONObject().put("students", 24).put("sessions", 16).put("hifz_pages", 48).put("review_pages", 80).put("attendance_pct", 90).put("winners", 3),
                ) },
                onSuggest = { "تمت تجربة الاقتراح محليًا، لم يُرسل" },
                onShare = { onNotice("هذه مشاركة تدريبية؛ لم يُفتح تطبيق خارجي.") },
                training = true,
            )
        }
    }
}
