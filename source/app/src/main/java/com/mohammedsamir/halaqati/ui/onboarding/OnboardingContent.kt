package com.mohammedsamir.halaqati.ui.onboarding

import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.ui.navigation.AppDestination

data class StoryboardPage(
    val title: String,
    val subtitle: String,
    val scene: Int,
    val labels: List<String> = emptyList(),
    val destinations: List<AppDestination> = emptyList(),
)

internal const val ROLE_PICKER_PAGE = 6
internal const val MUSHAF_INTRO_PAGE = 3
internal val roles = listOf("المحفظ", "المشرف", "ولي الأمر", "مسؤول النظام", "المانح", "الطالب")
internal val roleOrder = listOf(3, 1, 0, 2, 5, 4)
internal val roleTypes = listOf(UserRole.TEACHER, UserRole.SUPERVISOR, UserRole.GUARDIAN, UserRole.ADMIN, UserRole.OBSERVER, UserRole.STUDENT)
internal val roleDescriptions = listOf(
    "جلسات التسميع ومتابعة الطلاب",
    "زيارات إشرافية وأداء الحلقات",
    "خطط أبنائي وتقاريرهم وإنجازاتهم",
    "الهيكل الإداري والحسابات والصلاحيات",
    "المكرّمون والدعم والأثر",
    "ملفي ومصحف أخطائي وترتيبي",
)

private val generalPages = listOf(
    StoryboardPage("مرحبًا بك في حلقاتي", "رفيق رحلة تعليم القرآن الكريم، من أول جلسة إلى آخر إنجاز.", 0),
    StoryboardPage("منظومة مترابطة", "تعرّف على ارتباط الأطر والأشخاص، مع استقلال الأطر عند الحاجة.", 5),
    StoryboardPage("إدارة حلقتك بسهولة", "الطلاب والفئات والحضور والجلسات والبرامج في مساحة عمل منظمة.", 1, listOf("الطلاب", "الحضور", "الجلسات", "البرامج")),
    StoryboardPage("التسميع والتلاوة والتجويد", "جرّب أدوات المصحف الحقيقي ومواضع التصحيح، دون تسجيل بيانات.", 2),
    StoryboardPage("من الخطة إلى الإنجاز", "تابع الحفظ والسرد والتثبيت، واقرأ التقارير اليومية والأسبوعية.", 9, listOf("الحفظ", "السرد", "التثبيت")),
    StoryboardPage("أنشطة وبرامج تربوية", "تابع المشاركة والحضور والتقييم في البرنامج التعليمي أو التأهيلي.", 7),
    StoryboardPage("اكتشف حلقاتي من منظورك", "اختر الدور للتعرّف إلى أدواته. لا يمنحك الاختيار أي صلاحيات.", 6, roles),
)

private val rolePages = listOf(
    listOf(
        StoryboardPage("المحفظ • إدارة الحلقة", "طلابك وفئاتك وجلساتك اليومية في مكان واحد.", 1, listOf("الطلاب", "الحضور", "الجلسات"), listOf(AppDestination.Students, AppDestination.Halaqas, AppDestination.Sessions)),
        StoryboardPage("المحفظ • التلاوة والتجويد", "سجّل مواضع الخطأ والتلقين، واللحن الجلي والخفي، وتابع التصحيح.", 2, destinations = listOf(AppDestination.Mushaf, AppDestination.Sessions)),
        StoryboardPage("المحفظ • الخطط والإنجاز", "خطط الحفظ في الحلقة الأساسية، وتقارير التقدم والشهادات.", 9, listOf("الحفظ", "السرد", "التثبيت"), listOf(AppDestination.Plans, AppDestination.Reports, AppDestination.Certificates)),
    ),
    listOf(
        StoryboardPage("المشرف • متابعة الحلقات", "اطلع على الحلقات والمحفظين والطلاب ضمن نطاقك.", 1, listOf("الحلقات", "المحفظون", "الطلاب"), listOf(AppDestination.Halaqas, AppDestination.Supervision, AppDestination.Students)),
        StoryboardPage("المشرف • الزيارات الإشرافية", "نظّم زيارات المتابعة وراجع ملاحظاتها.", 8, listOf("زيارة مجدولة", "متابعة المحفظ", "مراجعة الملاحظات"), listOf(AppDestination.Visits, AppDestination.Supervision)),
        StoryboardPage("المشرف • التقارير", "قارن أداء الحلقات المسموح بمتابعتها.", 4, destinations = listOf(AppDestination.Reports, AppDestination.Insights)),
    ),
    listOf(
        StoryboardPage("ولي الأمر • خطط أبنائي", "اطلع على مقررات الأبناء المرتبطين بحسابك دون تعديلها.", 3, listOf("الحفظ", "المراجعة", "التثبيت"), listOf(AppDestination.Plans)),
        StoryboardPage("ولي الأمر • تقارير أبنائي", "اطلع على نتائج المتابعة والاختبارات.", 4, destinations = listOf(AppDestination.Reports, AppDestination.Exams)),
        StoryboardPage("ولي الأمر • الإنجازات", "تابع ملف الطالب والإنجازات الخاصة بأبنائك.", 8, listOf("ملف الطالب", "الاختبارات", "الإنجازات"), listOf(AppDestination.GuardianProfile, AppDestination.Exams, AppDestination.GuardianAchievements)),
    ),
    listOf(
        StoryboardPage("مسؤول النظام • الهيكل", "نظّم الجمعيات والمراكز والأطر حسب نطاق الإدارة.", 5, destinations = listOf(AppDestination.Org, AppDestination.Halaqas)),
        StoryboardPage("مسؤول النظام • الكادر والحسابات", "تابع الكادر وطلبات الاعتماد والصلاحيات ضمن نطاقك.", 8, listOf("الكادر", "طلبات الاعتماد", "الحسابات والصلاحيات"), listOf(AppDestination.Team, AppDestination.Approvals, AppDestination.Users)),
        StoryboardPage("مسؤول النظام • المتابعة والتقارير", "راجع مؤشرات الحلقات والبرامج وأداء الكادر.", 4, destinations = listOf(AppDestination.Reports, AppDestination.Insights)),
    ),
    listOf(
        StoryboardPage("المانح • المكرّمون", "اطلع على نماذج التكريم المعتمدة.", 8, listOf("المكرّمون", "التكريم", "متابعة الأثر"), listOf(AppDestination.DonorAwards)),
        StoryboardPage("المانح • الدعم", "تعرّف على صفحة الدعم. لا تُنفّذ الجولة تحويلًا أو دفعًا.", 8, listOf("الدعم", "متابعة الدعم", "السجل"), listOf(AppDestination.DonorSupport)),
        StoryboardPage("المانح • أثري", "اطلع على الإحصاءات والأثر المسموح بعرضه.", 4, destinations = listOf(AppDestination.DonorImpact, AppDestination.DonorStats)),
    ),
    listOf(
        StoryboardPage("الطالب • ملفي والتقارير", "تابع حفظك ومراجعتك وحضورك في حلقتك بسهولة.", 3, listOf("الحفظ", "المراجعة", "الحضور"), listOf(AppDestination.GuardianProfile)),
        StoryboardPage("الطالب • مصحف أخطائي", "راجع تلاوتك ومواضع التصحيح دون تعديل السجلات.", 2, destinations = listOf(AppDestination.Mushaf)),
        StoryboardPage("الطالب • المنافسة والتميز", "اطلع على ترتيبك في الحلقة والمسابقات.", 8, listOf("الترتيب", "المسابقات", "الإنجاز"), listOf(AppDestination.GuardianCompetition, AppDestination.Contests)),
    ),
)
private val closingPage = StoryboardPage("ابدأ رحلتك مع حلقاتي", "كل خطوة في رحلة القرآن تستحق المتابعة والاحتفاء.", 10)
internal val storyboardPages = generalPages + rolePages.flatten() + closingPage

internal fun pagesForRole(role: Int): List<StoryboardPage> =
    generalPages + (rolePages.getOrNull(role)?.plus(closingPage) ?: emptyList())

/** Screenshot/preview route for each real page; no second onboarding implementation. */
internal fun previewRoute(index: Int): Pair<Int, Int> {
    require(index in storyboardPages.indices)
    if (index < generalPages.size) return -1 to index
    if (index == storyboardPages.lastIndex) return 0 to pagesForRole(0).lastIndex
    val offset = index - generalPages.size
    val role = offset / 3
    return role to (generalPages.size + offset % 3)
}
