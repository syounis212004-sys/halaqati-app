package com.mohammedsamir.halaqati.ui.screens

import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportStudioCatalogTest {
    @Test fun catalogContainsEveryFamilyExactlyOnce() {
        assertEquals(ReportTypeV2.entries.toSet(), reportStudioCatalog.keys)
        assertEquals(19, reportStudioCatalog.size)
        assertTrue(reportStudioCatalog.values.all { it.isNotBlank() })
    }
    @Test fun previewRequiresAnExplicitScopeAndSupportedEvidenceFamily() {
        assertTrue(canOpenStudioLivePreview(ReportTypeV2.SUMMARY_COMPACT, "circle"))
        assertTrue(canOpenStudioLivePreview(ReportTypeV2.ATTENDANCE, "circle"))
        assertFalse(canOpenStudioLivePreview(ReportTypeV2.ATTENDANCE, "all"))
        assertFalse(canOpenStudioLivePreview(ReportTypeV2.ATTENDANCE, ""))
        assertTrue(canOpenStudioLivePreview(ReportTypeV2.RECITATION_LOG, "circle"))
        assertTrue(canOpenStudioLivePreview(ReportTypeV2.RECITATION_MATRIX, "circle"))
        assertTrue(canOpenStudioLivePreview(ReportTypeV2.BEHAVIOR_GROUP, "circle"))
        assertTrue(canOpenStudioLivePreview(ReportTypeV2.POINTS, "circle"))
        assertTrue(canOpenStudioLivePreview(ReportTypeV2.PLANS, "circle"))
        ReportTypeV2.entries.filter { it !in setOf(ReportTypeV2.SUMMARY_COMPACT, ReportTypeV2.ATTENDANCE, ReportTypeV2.RECITATION_LOG, ReportTypeV2.RECITATION_MATRIX, ReportTypeV2.BEHAVIOR_GROUP, ReportTypeV2.POINTS, ReportTypeV2.PLANS) }.forEach {
            assertFalse(canOpenStudioLivePreview(it, "circle"))
        }
    }
}
