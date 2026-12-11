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
