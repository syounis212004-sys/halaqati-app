package com.mohammedsamir.halaqati.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StudentImportEngineTest {

    @Test
    fun normalizesArabicAndExtendedDigitsPreservingLeadingZeros() {
        assertEquals("0059912345", ImportRules.normalizeDigits("٠٠٥٩٩١٢٣٤٥"))
        assertEquals("0059912345", ImportRules.normalizeDigits("۰۰۵۹۹۱۲۳۴۵"))
        assertEquals("00123456789", ImportRules.normalizeNationalId(" ٠٠-١٢٣ ٤٥٦ ٧٨٩ "))
        assertEquals("+970599123456", ImportRules.normalizePhone("+٩٧٠ ٥٩٩-١٢٣-٤٥٦"))
        assertEquals("0599123456", ImportRules.normalizePhone("٠٥٩٩ ١٢٣ ٤٥٦"))
    }

    @Test
    fun validatesOptionalEmailStrictly() {
        assertTrue(ImportRules.isValidEmail(""))
        assertTrue(ImportRules.isValidEmail("   "))
        assertTrue(ImportRules.isValidEmail("parent.name+1@example.com"))
        assertFalse(ImportRules.isValidEmail("not-an-email"))
        assertFalse(ImportRules.isValidEmail("parent@example"))
        assertFalse(ImportRules.isValidEmail("parent @example.com"))
    }

    @Test
    fun rejectsInvalidDatesStrictlyAndAcceptsLeapDay() {
        assertNull(ImportRules.date("2026-02-31"))
        assertNull(ImportRules.date("31/02/2026"))
        assertNull(ImportRules.date("2023-02-29"))
        assertEquals(LocalDate.of(2024, 2, 29), ImportRules.date("2024-02-29"))
        assertEquals(LocalDate.of(2024, 2, 29), ImportRules.date("٢٩/٠٢/٢٠٢٤"))
    }

    @Test
    fun exactFirstMatchingPreventsGuardianNameHijackingStudentName() {
        val headers = listOf("اسم ولي الأمر", "جوال ولي الأمر", "اسم الطالب", "جوال الطالب", "المسار", "الملاحظات")
        val mapping = StudentImportEngine.detectMapping(headers)
        assertEquals(2, mapping.fullName)
        assertEquals(3, mapping.phone)
        assertEquals(1, mapping.guardianPhone)
        assertEquals(4, mapping.track)
        assertEquals(5, mapping.notes)
        // Ensure no duplicate column assignments across detected fields.
        val assigned = listOfNotNull(
            mapping.fullName, mapping.phone, mapping.guardianPhone, mapping.track, mapping.notes,
        )
        assertEquals(assigned.size, assigned.toSet().size)
    }

    @Test
    fun sameNameWithDifferentNationalIdsAreBothAcceptedAsNew() {
        val mapping = StudentImportMapping(fullName = 0, nationalId = 1, track = 2)
        val rows = listOf(
            listOf("محمد أحمد علي", "401000001", "الحفظ العام"),
            listOf("محمد أحمد علي", "401000002", "الحفظ العام"),
        )
        val analysis = StudentImportEngine.analyze(
            rows = rows,
            mapping = mapping,
            existingStudents = emptyList(),
            halaqaId = "h1",
            mode = StudentImportMode.ADD_AND_FILL,
        )
        assertEquals(2, analysis.readyNew)
        assertEquals(0, analysis.skippedDuplicate)
        assertEquals(0, analysis.invalid)
        assertEquals("import-student:h1:nid:401000001", analysis.rows[0].dedupeKey)
        assertEquals("import-student:h1:nid:401000002", analysis.rows[1].dedupeKey)
    }

    @Test
    fun detectsDuplicateNationalIdWithinFileAndAgainstExisting() {
        val existing = listOf(
            ExistingStudentSnapshot(
                id = "s-existing",
                fullName = "خالد عمر",
                halaqaId = "h1",
                trackCode = "general_hifz",
                nationalId = "004010001",
            ),
        )
        val mapping = StudentImportMapping(fullName = 0, nationalId = 1, track = 2)
        val rows = listOf(
            listOf("خالد عمر", "٠٠٤٠١٠٠٠١", "الحفظ العام"),
            listOf("طالب أول", "402000001", "الحفظ العام"),
            listOf("طالب ثانٍ", "402000001", "الحفظ العام"),
        )
        val analysis = StudentImportEngine.analyze(
            rows = rows,
            mapping = mapping,
            existingStudents = existing,
            halaqaId = "h1",
            mode = StudentImportMode.ADD_NEW,
        )
        assertEquals(StudentImportRowStatus.SKIPPED_DUPLICATE, analysis.rows[0].status)
        assertEquals(StudentImportRowStatus.READY_NEW, analysis.rows[1].status)
        assertEquals(StudentImportRowStatus.INVALID, analysis.rows[2].status)
        assertTrue(analysis.rows[2].summaryReasonAr.contains("مكرر"))
    }

    @Test
    fun fillBlankPopulatesEmptyFieldsWithoutOverwritingExistingOrTouchingStatusOrHalaqa() {
        val existing = listOf(
            ExistingStudentSnapshot(
                id = "s1",
                fullName = "أحمد سامي",
                halaqaId = "h1",
                trackCode = "general_hifz",
                nationalId = "403000001",
                phone = "0591111111",
                guardianPhone = "",
                notes = null,
            ),
        )
        val mapping = StudentImportMapping(
            fullName = 0,
            nationalId = 1,
            phone = 2,
            guardianPhone = 3,
            notes = 4,
        )
        val rows = listOf(
            listOf("أحمد سامي", "403000001", "0599999999", "0592222222", "طالب متميز"),
        )
        val analysis = StudentImportEngine.analyze(
            rows = rows,
            mapping = mapping,
            existingStudents = existing,
            halaqaId = "h1",
            mode = StudentImportMode.FILL_BLANK,
        )
        assertEquals(1, analysis.readyFill)
        val fields = analysis.rows[0].fieldsToWrite
        assertEquals("0592222222", fields["guardian_phone"])
        assertEquals("طالب متميز", fields["notes"])
        assertNull(fields["phone"]) // must NOT overwrite existing phone
        assertNull(fields["status"]) // must NOT touch status
        assertNull(fields["halaqa_id"]) // must NOT touch halaqa_id
    }

    @Test
    fun warnsOnUnknownGenderRejectsInvalidEmailAndRejectsInvalidTrack() {
        val mapping = StudentImportMapping(
            fullName = 0,
            track = 1,
            gender = 2,
            guardianEmail = 3,
            dateOfBirth = 4,
        )
        val rows = listOf(
            listOf("سعيد محمود", "الحفظ العام", "غير محدد", "parent@example.com", "2024-02-29"),
            listOf("ياسر حسن", "مسار خاطئ", "ذكر", "bad-email", "2026-02-31"),
            listOf("بدر علي", "", "ذكر", "", ""),
        )
        val analysis = StudentImportEngine.analyze(
            rows = rows,
            mapping = mapping,
            existingStudents = emptyList(),
            halaqaId = "h1",
            mode = StudentImportMode.ADD_AND_FILL,
        )
        assertEquals(StudentImportRowStatus.READY_NEW, analysis.rows[0].status)
        assertNull(analysis.rows[0].parsed?.gender)
        assertTrue(analysis.rows[0].warnings.isNotEmpty())

        assertEquals(StudentImportRowStatus.INVALID, analysis.rows[1].status)
        assertNotNull(analysis.rows[1].errors.find { it.field == "المسار" })
        assertNotNull(analysis.rows[1].errors.find { it.field == "بريد ولي الأمر" })
        assertNotNull(analysis.rows[1].errors.find { it.field == "تاريخ الميلاد" })

        assertEquals(StudentImportRowStatus.INVALID, analysis.rows[2].status)
        assertNotNull(analysis.rows[2].errors.find { it.field == "المسار" })
    }

    @Test
    fun commitSummaryFormatsTruthfulLocalPendingSyncMessage() {
        val summary = StudentImportCommitSummary(
            commitStatus = StudentImportCommitStatus.QUEUED_LOCAL_PENDING_SYNC,
            addedNew = 3,
            filled = 2,
            skippedDuplicate = 1,
            invalid = 1,
            failed = 0,
        )
        assertEquals(
            "حُفظ محليًا بانتظار المزامنة: 3 · استُكمل: 2 · متطابق/تُخطّي: 1 · مرفوض/يحتاج مراجعة: 1",
            summary.formatArabic(),
        )
    }
}
