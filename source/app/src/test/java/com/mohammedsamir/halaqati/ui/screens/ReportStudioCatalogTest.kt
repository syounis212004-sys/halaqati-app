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
    @Test fun previewRequiresAnExplicitScopeAndOnlySupportsAttendance() {
        assertTrue(canOpenStudioLivePreview(ReportTypeV2.ATTENDANCE, "circle"))
        assertFalse(canOpenStudioLivePreview(ReportTypeV2.ATTENDANCE, "all"))
        assertFalse(canOpenStudioLivePreview(ReportTypeV2.ATTENDANCE, ""))
        ReportTypeV2.entries.filter { it != ReportTypeV2.ATTENDANCE }.forEach {
            assertFalse(canOpenStudioLivePreview(it, "circle"))
        }
    }
}
