package com.mohammedsamir.halaqati.ui.screens

import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2

internal val reportStudioCatalog = mapOf(
    ReportTypeV2.SUMMARY_COMPACT to "الشامل المختصر",
    ReportTypeV2.SUMMARY_ANALYTIC to "الشامل التحليلي",
    ReportTypeV2.RECITATION_MATRIX to "مصفوفة التسميع",
    ReportTypeV2.RECITATION_LOG to "سجل التسميع",
    ReportTypeV2.WEEKLY to "الأسبوعي",
    ReportTypeV2.MONTHLY to "الشهري",
    ReportTypeV2.PLANS to "الخطط",
    ReportTypeV2.INDIVIDUAL to "الفردي",
    ReportTypeV2.GUARDIAN to "ولي الأمر",
    ReportTypeV2.STUDENT_TREND to "تطور الطالب",
    ReportTypeV2.ATTENDANCE to "الحضور والغياب",
    ReportTypeV2.BEHAVIOR_INDIVIDUAL to "التقييم التربوي الفردي",
    ReportTypeV2.BEHAVIOR_GROUP to "التقييم التربوي الجماعي",
    ReportTypeV2.POINTS to "النقاط",
    ReportTypeV2.LEADERS to "الأوائل",
    ReportTypeV2.AWARDS to "التكريم",
    ReportTypeV2.PROGRAM to "البرامج",
    ReportTypeV2.COURSE_COMPLETION to "إكمال الدورات",
    ReportTypeV2.COMPETITION to "المسابقات",
)

internal fun canOpenStudioLivePreview(type: ReportTypeV2, scopeId: String): Boolean =
    type in com.mohammedsamir.halaqati.data.report.liveEvidenceFamilies && scopeId.isNotBlank() && scopeId != "all"

/** Seven navigation families; original wire types and permissions remain authoritative. */
internal val emeraldReportFamilies = linkedMapOf(
    "التقرير الشامل" to listOf(ReportTypeV2.MONTHLY, ReportTypeV2.SUMMARY_COMPACT, ReportTypeV2.SUMMARY_ANALYTIC, ReportTypeV2.WEEKLY),
    "تقرير التسميع" to listOf(ReportTypeV2.RECITATION_MATRIX, ReportTypeV2.RECITATION_LOG),
    "تقرير الطالب" to listOf(ReportTypeV2.INDIVIDUAL, ReportTypeV2.STUDENT_TREND, ReportTypeV2.GUARDIAN),
    "تقرير الخطط" to listOf(ReportTypeV2.PLANS),
    "تقرير الحضور" to listOf(ReportTypeV2.ATTENDANCE),
    "التقرير التربوي" to listOf(ReportTypeV2.BEHAVIOR_GROUP, ReportTypeV2.BEHAVIOR_INDIVIDUAL),
    "الإنجازات والبرامج" to listOf(ReportTypeV2.POINTS, ReportTypeV2.LEADERS, ReportTypeV2.AWARDS, ReportTypeV2.PROGRAM, ReportTypeV2.COURSE_COMPLETION, ReportTypeV2.COMPETITION),
)

internal fun emeraldFamilyOptions(programMode: Boolean): Map<String, List<ReportTypeV2>> =
    emeraldReportFamilies.mapValues { (_, types) ->
        types.filter { if (programMode) it in setOf(ReportTypeV2.PROGRAM, ReportTypeV2.COURSE_COMPLETION, ReportTypeV2.ATTENDANCE, ReportTypeV2.COMPETITION, ReportTypeV2.BEHAVIOR_GROUP, ReportTypeV2.BEHAVIOR_INDIVIDUAL)
        else it !in setOf(ReportTypeV2.PROGRAM, ReportTypeV2.COURSE_COMPLETION) }
    }.filterValues { it.isNotEmpty() }
