package com.mohammedsamir.halaqati.data

/**
 * Pure Kotlin student import engine (zero Android UI / JSON dependencies).
 * Shared by Import Center preview, commit, and JVM unit tests so preview counts
 * always match commit behavior.
 */
enum class StudentImportMode(val labelAr: String, val descriptionAr: String) {
    ADD_NEW("إضافة جدد فقط", "إضافة الطلاب الجدد فقط وتخطي الموجودين"),
    FILL_BLANK("استكمال الفارغة", "ملء الحقول الفارغة للموجودين فقط دون الكتابة فوق القيم الحالية"),
    UPDATE_EXISTING("تحديث الموجودين", "تحديث بيانات الموجودين فقط دون لمس الحالة أو الحلقة أو الخطط"),
    ADD_AND_FILL("إضافة + استكمال", "إضافة الطلاب الجدد واستكمال الحقول الفارغة للموجودين"),
}

enum class StudentImportRowStatus(val labelAr: String, val badgeKind: String) {
    READY_NEW("جديد", "success"),
    READY_FILL("استكمال", "info"),
    READY_UPDATE("تحديث", "info"),
    NEEDS_REVIEW("يحتاج مراجعة", "warning"),
    SKIPPED_DUPLICATE("متطابق/تخطي", "info"),
    INVALID("مرفوض/مراجعة", "warning"),
}

enum class DuplicateResolution(val labelAr: String) {
    AS_NEW("طالب جديد"),
    MERGE_EXISTING("دمج/استكمال السجل الموجود"),
}

data class StudentImportDefaults(
    val trackCode: String? = null,
    val categoryName: String? = null,
    val gender: String? = null,
)

data class StudentImportRowOverride(
    val fullName: String? = null,
    val nationalId: String? = null,
    val dateOfBirth: String? = null,
    val guardianPhone: String? = null,
    val phone: String? = null,
    val track: String? = null,
    val category: String? = null,
    val gender: String? = null,
    val guardianEmail: String? = null,
)

enum class StudentImportCommitStatus {
    QUEUED_LOCAL_PENDING_SYNC,
    CONFIRMED_SERVER,
}

data class StudentImportMapping(
    val fullName: Int? = null,
    val track: Int? = null,
    val category: Int? = null,
    val gender: Int? = null,
    val nationalId: Int? = null,
    val dateOfBirth: Int? = null,
    val schoolGrade: Int? = null,
    val phone: Int? = null,
    val guardianEmail: Int? = null,
    val guardianPhone: Int? = null,
    val address: Int? = null,
    val notes: Int? = null,
) {
    companion object {
        fun detect(headers: List<String>): StudentImportMapping = StudentImportEngine.detectMapping(headers)
    }
}

/** Minimal pure snapshot of an existing student needed for matching and diffing. */
data class ExistingStudentSnapshot(
    val id: String,
    val fullName: String,
    val halaqaId: String? = null,
    val trackCode: String? = null,
    val categoryId: String? = null,
    val gender: String? = null,
    val nationalId: String? = null,
    val dateOfBirth: String? = null,
    val schoolGrade: String? = null,
    val phone: String? = null,
    val guardianEmail: String? = null,
    val guardianPhone: String? = null,
    val address: String? = null,
    val notes: String? = null,
)

data class ParsedStudentRow(
    val fullName: String,
    val normalizedName: String,
    val trackCode: String? = null,
    val categoryName: String = "",
    val gender: String? = null,
    val nationalId: String = "",
    val dateOfBirth: String? = null,
    val schoolGrade: String = "",
    val phone: String = "",
    val guardianEmail: String = "",
    val guardianPhone: String = "",
    val address: String = "",
    val notes: String = "",
)

data class StudentImportIssue(
    val field: String,
    val messageAr: String,
)

data class StudentImportRowResult(
    val rowNumber: Int,
    val status: StudentImportRowStatus,
    val parsed: ParsedStudentRow? = null,
    val matchedStudentId: String? = null,
    val matchedStudentName: String? = null,
    val fieldsToWrite: Map<String, String> = emptyMap(),
    val errors: List<StudentImportIssue> = emptyList(),
    val warnings: List<StudentImportIssue> = emptyList(),
    val dedupeKey: String? = null,
    val isIncomplete: Boolean = false,
    val missingFields: List<String> = emptyList(),
    val needsDuplicateReview: Boolean = false,
) {
    val summaryReasonAr: String
        get() = when {
            errors.isNotEmpty() -> errors.joinToString(" · ") { "${it.field}: ${it.messageAr}" }
            warnings.isNotEmpty() -> warnings.joinToString(" · ") { "${it.field}: ${it.messageAr}" }
            status == StudentImportRowStatus.READY_NEW ->
                if (isIncomplete) "جاهز للإضافة (بيانات ناقصة: ${missingFields.joinToString("، ")})" else "جاهز للإضافة"
            status == StudentImportRowStatus.READY_FILL ->
                if (fieldsToWrite.isEmpty()) "لا توجد حقول فارغة للاستكمال" else "استكمال ${fieldsToWrite.size} حقل"
            status == StudentImportRowStatus.READY_UPDATE ->
                if (fieldsToWrite.isEmpty()) "لا توجد تغييرات للحفظ" else "تحديث ${fieldsToWrite.size} حقل"
            status == StudentImportRowStatus.NEEDS_REVIEW -> "يحتاج مراجعة يدوية"
            status == StudentImportRowStatus.SKIPPED_DUPLICATE -> "سجل مطابق/مكرر"
            else -> ""
        }
}

data class StudentImportAnalysis(
    val mode: StudentImportMode,
    val rows: List<StudentImportRowResult>,
) {
    val readyNew: Int = rows.count { it.status == StudentImportRowStatus.READY_NEW }
    val readyFill: Int = rows.count { it.status == StudentImportRowStatus.READY_FILL }
    val readyUpdate: Int = rows.count { it.status == StudentImportRowStatus.READY_UPDATE }
    val needsReview: Int = rows.count { it.status == StudentImportRowStatus.NEEDS_REVIEW }
    val skippedDuplicate: Int = rows.count { it.status == StudentImportRowStatus.SKIPPED_DUPLICATE }
    val invalid: Int = rows.count { it.status == StudentImportRowStatus.INVALID }
    val incompleteCount: Int = rows.count {
        it.isIncomplete && (
            it.status == StudentImportRowStatus.READY_NEW ||
                it.status == StudentImportRowStatus.READY_FILL ||
                it.status == StudentImportRowStatus.READY_UPDATE
            )
    }
    val actionableCount: Int get() = readyNew + readyFill + readyUpdate
    val errorRows: List<StudentImportRowResult> get() = rows.filter { it.status == StudentImportRowStatus.INVALID }
    val warningRows: List<StudentImportRowResult> get() = rows.filter { it.warnings.isNotEmpty() }
    val duplicateReviewRows: List<StudentImportRowResult> get() =
        rows.filter { it.status == StudentImportRowStatus.NEEDS_REVIEW && it.needsDuplicateReview }
}

data class StudentImportCommitSummary(
    val commitStatus: StudentImportCommitStatus,
    val addedNew: Int = 0,
    val filled: Int = 0,
    val updated: Int = 0,
    val skippedDuplicate: Int = 0,
    val invalid: Int = 0,
    val failed: Int = 0,
    val errors: List<String> = emptyList(),
) {
    val reviewOrRejected: Int get() = invalid + failed

    fun formatArabic(): String {
        val lead = if (commitStatus == StudentImportCommitStatus.CONFIRMED_SERVER) {
            "اعتُمد على الخادم: $addedNew"
        } else {
            "حُفظ محليًا بانتظار المزامنة: $addedNew"
        }
        val parts = mutableListOf(lead)
        if (filled > 0 || updated == 0) {
            parts.add("استُكمل: $filled")
        }
        if (updated > 0) {
            parts.add("حُدّث: $updated")
        }
        parts.add("متطابق/تُخطّي: $skippedDuplicate")
        parts.add("مرفوض/يحتاج مراجعة: $reviewOrRejected")
        return parts.joinToString(" · ")
    }
}

object StudentImportEngine {

    /** Normalizes header text for exact-first column matching. */
    fun normalizeHeader(value: String): String = value
        .trim()
        .lowercase()
        .replace('أ', 'ا')
        .replace('إ', 'ا')
        .replace('آ', 'ا')
        .replace('ة', 'ه')
        .replace(Regex("[^a-z0-9\u0600-\u06ff]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    fun normalizeName(value: String): String = normalizeHeader(value)

    /**
     * Exact-first column matcher: tries exact normalized header match across all aliases
     * BEFORE falling back to substring match. Skips indices already claimed by other fields.
     */
    fun matchColumn(
        normalizedHeaders: List<String>,
        usedIndices: Set<Int> = emptySet(),
        vararg aliases: String,
    ): Int? {
        val normalizedAliases = aliases.map(::normalizeHeader).filter { it.isNotBlank() }
        if (normalizedAliases.isEmpty()) return null

        // Pass 1: exact normalized match.
        normalizedAliases.forEach { alias ->
            for (i in normalizedHeaders.indices) {
                if (i !in usedIndices && normalizedHeaders[i] == alias) return i
            }
        }

        // Pass 2: substring match only when no exact match succeeded.
        normalizedAliases.forEach { alias ->
            for (i in normalizedHeaders.indices) {
                if (i !in usedIndices && normalizedHeaders[i].contains(alias)) return i
            }
        }
        return null
    }

    /**
     * Detects student import columns with exact-first matching and conflict prevention.
     * Specific guardian/secondary fields are matched before generic fields so
     * "اسم ولي الأمر" cannot hijack "اسم الطالب", and "جوال ولي الأمر" cannot hijack "جوال الطالب".
     */
    fun detectMapping(headers: List<String>): StudentImportMapping {
        val n = headers.map(::normalizeHeader)
        val used = mutableSetOf<Int>()
        fun claim(vararg aliases: String): Int? =
            matchColumn(n, used, *aliases)?.also { used.add(it) }

        val guardianEmail = claim(
            "بريد ولي الامر", "ايميل ولي الامر", "guardian email", "guardian_email", "parent email",
        )
        val guardianPhone = claim(
            "جوال ولي الامر", "هاتف ولي الامر", "رقم ولي الامر", "تلفون ولي الامر",
            "guardian phone", "guardian_phone", "parent phone",
        )
        val nationalId = claim(
            "رقم الهويه", "الهويه الوطنيه", "الهويه", "رقم السجل",
            "national id", "national_id", "id number", "id_number",
        )
        val dateOfBirth = claim(
            "تاريخ الميلاد", "الميلاد", "date of birth", "date_of_birth", "birth date", "dob",
        )
        val schoolGrade = claim(
            "المرحله الدراسيه", "الصف الدراسي", "الصف", "school grade", "school_grade", "grade",
        )
        val fullName = claim(
            "اسم الطالب", "الاسم الكامل", "الاسم الرباعي", "الاسم الثلاثي", "الاسم",
            "student name", "student_name", "full name", "full_name", "name",
        )
        val phone = claim(
            "جوال الطالب", "هاتف الطالب", "رقم الطالب", "الجوال", "الهاتف", "رقم الجوال",
            "student phone", "phone", "mobile",
        )
        val track = claim("المسار", "مسار الطالب", "track", "track_code")
        val category = claim("الفئه", "مجموعه", "category", "category_name")
        val gender = claim("الجنس", "النوع", "gender", "sex")
        val address = claim("العنوان", "السكن", "address")
        val notes = claim("الملاحظات", "ملاحظات", "ملاحظه", "notes", "note")

        return StudentImportMapping(
            fullName = fullName,
            track = track,
            category = category,
            gender = gender,
            nationalId = nationalId,
            dateOfBirth = dateOfBirth,
            schoolGrade = schoolGrade,
            phone = phone,
            guardianEmail = guardianEmail,
            guardianPhone = guardianPhone,
            address = address,
            notes = notes,
        )
    }

    /** Recognizes gender values; returns null for blank or unrecognized strings. */
    fun parseGender(raw: String): String? {
        val n = normalizeHeader(raw)
        if (n.isBlank()) return null
        return when {
            n in setOf("ذكر", "male", "m", "بنين", "طالب") || n.contains("ذكر") -> "male"
            n in setOf("انثى", "انثي", "female", "f", "بنات", "طالبه") || n.contains("انث") -> "female"
            else -> null
        }
    }

    /**
     * Analyzes all rows against existing students using the chosen [mode].
     * Produces a single unified result used for both preview and commit.
     */
    fun analyze(
        rows: List<List<String>>,
        mapping: StudentImportMapping,
        existingStudents: List<ExistingStudentSnapshot>,
        halaqaId: String,
        mode: StudentImportMode = StudentImportMode.ADD_AND_FILL,
        defaults: StudentImportDefaults = StudentImportDefaults(),
        rowOverrides: Map<Int, StudentImportRowOverride> = emptyMap(),
        rowResolutions: Map<Int, DuplicateResolution> = emptyMap(),
    ): StudentImportAnalysis {
        val nameIndex = mapping.fullName
        if (nameIndex == null) {
            val missing = rows.mapIndexed { idx, _ ->
                StudentImportRowResult(
                    rowNumber = idx + 2,
                    status = StudentImportRowStatus.INVALID,
                    errors = listOf(StudentImportIssue("اسم الطالب", "عمود اسم الطالب غير محدد")),
                )
            }
            return StudentImportAnalysis(mode = mode, rows = missing)
        }

        val existingByNationalId = existingStudents
            .mapNotNull { s ->
                val nid = ImportRules.normalizeNationalId(s.nationalId.orEmpty())
                if (nid.isBlank()) null else nid to s
            }
            .groupBy({ it.first }, { it.second })

        val existingByName = existingStudents
            .groupBy { normalizeName(it.fullName) }

        val defaultTrackParsed = defaults.trackCode?.takeIf { it.isNotBlank() }?.let { ImportRules.studentTrack(it) }
        val defaultCategory = defaults.categoryName?.trim().orEmpty()
        val defaultGenderParsed = defaults.gender?.takeIf { it.isNotBlank() }?.let { parseGender(it) }

        val seenNationalIdsInFile = mutableMapOf<String, Int>()
        val seenNamesWithoutIdInFile = mutableMapOf<String, Int>()

        val results = rows.mapIndexed { idx, row ->
            val rowNumber = idx + 2
            val override = rowOverrides[rowNumber]
            val errors = mutableListOf<StudentImportIssue>()
            val warnings = mutableListOf<StudentImportIssue>()

            fun cell(index: Int?): String = index?.let { row.getOrNull(it) }.orEmpty().trim()

            val fullName = (override?.fullName ?: cell(nameIndex)).trim()
            val normalizedName = normalizeName(fullName)
            val rawTrack = (override?.track ?: cell(mapping.track)).trim()
            val rawCategoryCell = (override?.category ?: cell(mapping.category)).trim()
            val rawCategory = rawCategoryCell.ifBlank { defaultCategory }
            val rawGender = (override?.gender ?: cell(mapping.gender)).trim()
            val rawNationalId = (override?.nationalId ?: cell(mapping.nationalId)).trim()
            val rawDob = (override?.dateOfBirth ?: cell(mapping.dateOfBirth)).trim()
            val schoolGrade = cell(mapping.schoolGrade)
            val rawPhone = (override?.phone ?: cell(mapping.phone)).trim()
            val guardianEmail = (override?.guardianEmail ?: cell(mapping.guardianEmail)).trim()
            val rawGuardianPhone = (override?.guardianPhone ?: cell(mapping.guardianPhone)).trim()
            val address = cell(mapping.address)
            val notes = cell(mapping.notes)

            if (fullName.length < 2) {
                errors.add(
                    StudentImportIssue(
                        "اسم الطالب",
                        if (fullName.isBlank()) "اسم الطالب فارغ" else "اسم الطالب أقل من حرفين",
                    ),
                )
            }

            val nationalId = if (rawNationalId.isBlank()) {
                ""
            } else {
                ImportRules.parseNationalIdStrict(rawNationalId) ?: run {
                    errors.add(StudentImportIssue("رقم الهوية", "رقم الهوية يحتوي حروفًا أو رموزًا غير صالحة"))
                    ""
                }
            }

            val phone = if (rawPhone.isBlank()) {
                ""
            } else {
                ImportRules.parsePhoneStrict(rawPhone) ?: run {
                    errors.add(StudentImportIssue("جوال الطالب", "رقم جوال الطالب يحتوي حروفًا أو رموزًا غير صالحة"))
                    ""
                }
            }

            val guardianPhone = if (rawGuardianPhone.isBlank()) {
                ""
            } else {
                ImportRules.parsePhoneStrict(rawGuardianPhone) ?: run {
                    errors.add(StudentImportIssue("جوال ولي الأمر", "رقم جوال ولي الأمر يحتوي حروفًا أو رموزًا غير صالحة"))
                    ""
                }
            }

            if (!ImportRules.isValidEmail(guardianEmail)) {
                errors.add(StudentImportIssue("بريد ولي الأمر", "صيغة البريد الإلكتروني غير صالحة"))
            }

            val parsedDob = if (rawDob.isBlank()) {
                null
            } else {
                ImportRules.date(rawDob)?.toString() ?: run {
                    errors.add(StudentImportIssue("تاريخ الميلاد", "تاريخ غير صالح: $rawDob"))
                    null
                }
            }

            val parsedGender = if (rawGender.isBlank()) {
                defaultGenderParsed
            } else {
                parseGender(rawGender) ?: run {
                    warnings.add(StudentImportIssue("الجنس", "قيمة غير معروفة ($rawGender) ولن تُحفظ تلقائيًا"))
                    null
                }
            }

            // Apply default track ONLY when the cell/column is blank; still reject explicit unrecognized values.
            val parsedTrack = if (rawTrack.isBlank()) {
                defaultTrackParsed
            } else {
                ImportRules.studentTrack(rawTrack) ?: run {
                    errors.add(StudentImportIssue("المسار", "مسار غير معروف: $rawTrack"))
                    null
                }
            }

            // Duplicate national ID inside file.
            if (nationalId.isNotBlank()) {
                val prevRow = seenNationalIdsInFile[nationalId]
                if (prevRow != null) {
                    errors.add(StudentImportIssue("رقم الهوية", "مكرر داخل الملف (ظهر في صف $prevRow)"))
                } else {
                    seenNationalIdsInFile[nationalId] = rowNumber
                }
            }

            // Match existing student: national_id takes priority so two different students
            // with the same full name and different national_id are never conflated.
            val resolution = rowResolutions[rowNumber]
            var needsDuplicateReview = false
            var duplicateCandidateSingle: ExistingStudentSnapshot? = null
            var duplicateMatchCount = 0

            val matchedExisting: ExistingStudentSnapshot? = if (nationalId.isNotBlank()) {
                val matches = existingByNationalId[nationalId].orEmpty()
                if (matches.size > 1) {
                    errors.add(StudentImportIssue("رقم الهوية", "رقم الهوية مرتبط بأكثر من طالب حالي"))
                    null
                } else {
                    matches.firstOrNull()
                }
            } else if (normalizedName.isNotBlank()) {
                val matches = existingByName[normalizedName].orEmpty()
                duplicateMatchCount = matches.size
                if (matches.isEmpty()) {
                    null
                } else when (resolution) {
                    DuplicateResolution.AS_NEW -> null
                    DuplicateResolution.MERGE_EXISTING -> {
                        if (matches.size > 1) {
                            errors.add(StudentImportIssue("اسم الطالب", "يوجد أكثر من طالب بنفس الاسم؛ أضف رقم الهوية لتحديده"))
                            null
                        } else {
                            matches.first()
                        }
                    }
                    null -> {
                        needsDuplicateReview = true
                        duplicateCandidateSingle = matches.singleOrNull()
                        null
                    }
                }
            } else {
                null
            }

            val parsed = ParsedStudentRow(
                fullName = fullName,
                normalizedName = normalizedName,
                trackCode = parsedTrack,
                categoryName = rawCategory,
                gender = parsedGender,
                nationalId = nationalId,
                dateOfBirth = parsedDob,
                schoolGrade = schoolGrade,
                phone = phone,
                guardianEmail = guardianEmail,
                guardianPhone = guardianPhone,
                address = address,
                notes = notes,
            )

            // Validate required track when row will create a new student.
            val isNewCandidate = matchedExisting == null && !needsDuplicateReview
            if (isNewCandidate && (mode == StudentImportMode.ADD_NEW || mode == StudentImportMode.ADD_AND_FILL)) {
                if (rawTrack.isBlank() && parsedTrack == null) {
                    errors.add(StudentImportIssue("المسار", "المسار مطلوب لإضافة طالب جديد"))
                }
            }

            val missingFields = computeMissingFields(parsed, matchedExisting)
            val isIncomplete = missingFields.isNotEmpty()

            if (errors.isNotEmpty()) {
                return@mapIndexed StudentImportRowResult(
                    rowNumber = rowNumber,
                    status = StudentImportRowStatus.INVALID,
                    parsed = parsed,
                    matchedStudentId = matchedExisting?.id,
                    matchedStudentName = matchedExisting?.fullName,
                    errors = errors,
                    warnings = warnings,
                    isIncomplete = isIncomplete,
                    missingFields = missingFields,
                )
            }

            if (needsDuplicateReview) {
                val msg = if (duplicateMatchCount == 1) {
                    "يوجد طالب بنفس الاسم بدون رقم هوية؛ اختر (طالب جديد) أو (دمج بالموجود)"
                } else {
                    "يوجد $duplicateMatchCount طلاب بنفس الاسم؛ أضف رقم الهوية أو اختر (طالب جديد)"
                }
                return@mapIndexed StudentImportRowResult(
                    rowNumber = rowNumber,
                    status = StudentImportRowStatus.NEEDS_REVIEW,
                    parsed = parsed,
                    matchedStudentId = duplicateCandidateSingle?.id,
                    matchedStudentName = duplicateCandidateSingle?.fullName,
                    warnings = warnings + StudentImportIssue("تشابه اسم", msg),
                    isIncomplete = isIncomplete,
                    missingFields = missingFields,
                    needsDuplicateReview = true,
                )
            }

            // Duplicate check inside file for rows without national_id.
            if (nationalId.isBlank() && isNewCandidate && resolution != DuplicateResolution.AS_NEW) {
                val prevRow = seenNamesWithoutIdInFile[normalizedName]
                if (prevRow != null) {
                    return@mapIndexed StudentImportRowResult(
                        rowNumber = rowNumber,
                        status = StudentImportRowStatus.SKIPPED_DUPLICATE,
                        parsed = parsed,
                        warnings = warnings + StudentImportIssue(
                            "اسم الطالب",
                            "مكرر داخل الملف بدون رقم هوية (ظهر في صف $prevRow)",
                        ),
                        isIncomplete = isIncomplete,
                        missingFields = missingFields,
                    )
                }
                seenNamesWithoutIdInFile[normalizedName] = rowNumber
            }

            val idKeySegment = when {
                nationalId.isNotBlank() -> "nid:$nationalId"
                resolution == DuplicateResolution.AS_NEW -> "name:$normalizedName:row:$rowNumber"
                else -> "name:$normalizedName"
            }

            if (matchedExisting != null) {
                val effectiveMode = if (resolution == DuplicateResolution.MERGE_EXISTING && mode == StudentImportMode.ADD_NEW) {
                    StudentImportMode.FILL_BLANK
                } else {
                    mode
                }
                when (effectiveMode) {
                    StudentImportMode.ADD_NEW -> StudentImportRowResult(
                        rowNumber = rowNumber,
                        status = StudentImportRowStatus.SKIPPED_DUPLICATE,
                        parsed = parsed,
                        matchedStudentId = matchedExisting.id,
                        matchedStudentName = matchedExisting.fullName,
                        warnings = warnings + StudentImportIssue(
                            "مطابقة",
                            if (nationalId.isNotBlank()) "رقم الهوية مسجل مسبقاً" else "الطالب موجود مسبقاً",
                        ),
                        isIncomplete = isIncomplete,
                        missingFields = missingFields,
                    )

                    StudentImportMode.FILL_BLANK, StudentImportMode.ADD_AND_FILL -> {
                        val toWrite = computeBlankFillFields(matchedExisting, parsed)
                        if (toWrite.isEmpty()) {
                            StudentImportRowResult(
                                rowNumber = rowNumber,
                                status = StudentImportRowStatus.SKIPPED_DUPLICATE,
                                parsed = parsed,
                                matchedStudentId = matchedExisting.id,
                                matchedStudentName = matchedExisting.fullName,
                                warnings = warnings + StudentImportIssue("استكمال", "لا توجد حقول فارغة للاستكمال"),
                                isIncomplete = isIncomplete,
                                missingFields = missingFields,
                            )
                        } else {
                            StudentImportRowResult(
                                rowNumber = rowNumber,
                                status = StudentImportRowStatus.READY_FILL,
                                parsed = parsed,
                                matchedStudentId = matchedExisting.id,
                                matchedStudentName = matchedExisting.fullName,
                                fieldsToWrite = toWrite,
                                warnings = warnings,
                                dedupeKey = "import-student:$halaqaId:fill:${matchedExisting.id}",
                                isIncomplete = isIncomplete,
                                missingFields = missingFields,
                            )
                        }
                    }

                    StudentImportMode.UPDATE_EXISTING -> {
                        val toWrite = computeUpdateFields(matchedExisting, parsed)
                        if (toWrite.isEmpty()) {
                            StudentImportRowResult(
                                rowNumber = rowNumber,
                                status = StudentImportRowStatus.SKIPPED_DUPLICATE,
                                parsed = parsed,
                                matchedStudentId = matchedExisting.id,
                                matchedStudentName = matchedExisting.fullName,
                                warnings = warnings + StudentImportIssue("تحديث", "البيانات مطابقة ولا توجد تغييرات"),
                                isIncomplete = isIncomplete,
                                missingFields = missingFields,
                            )
                        } else {
                            StudentImportRowResult(
                                rowNumber = rowNumber,
                                status = StudentImportRowStatus.READY_UPDATE,
                                parsed = parsed,
                                matchedStudentId = matchedExisting.id,
                                matchedStudentName = matchedExisting.fullName,
                                fieldsToWrite = toWrite,
                                warnings = warnings,
                                dedupeKey = "import-student:$halaqaId:update:${matchedExisting.id}",
                                isIncomplete = isIncomplete,
                                missingFields = missingFields,
                            )
                        }
                    }
                }
            } else {
                // No existing match.
                when (mode) {
                    StudentImportMode.FILL_BLANK, StudentImportMode.UPDATE_EXISTING -> StudentImportRowResult(
                        rowNumber = rowNumber,
                        status = StudentImportRowStatus.SKIPPED_DUPLICATE,
                        parsed = parsed,
                        warnings = warnings + StudentImportIssue("الوضع", "طالب غير موجود؛ لن يُضاف في هذا الوضع"),
                        isIncomplete = isIncomplete,
                        missingFields = missingFields,
                    )

                    StudentImportMode.ADD_NEW, StudentImportMode.ADD_AND_FILL -> {
                        val toWrite = computeNewStudentFields(parsed)
                        StudentImportRowResult(
                            rowNumber = rowNumber,
                            status = StudentImportRowStatus.READY_NEW,
                            parsed = parsed,
                            fieldsToWrite = toWrite,
                            warnings = warnings,
                            dedupeKey = "import-student:$halaqaId:$idKeySegment",
                            isIncomplete = isIncomplete,
                            missingFields = missingFields,
                        )
                    }
                }
            }
        }

        return StudentImportAnalysis(mode = mode, rows = results)
    }

    /** Returns Arabic labels for core profile fields missing from both incoming row and existing record. */
    private fun computeMissingFields(
        parsed: ParsedStudentRow,
        existing: ExistingStudentSnapshot? = null,
    ): List<String> = buildList {
        if (parsed.nationalId.isBlank() && existing?.nationalId.isNullOrBlank()) add("رقم الهوية")
        if (parsed.dateOfBirth.isNullOrBlank() && existing?.dateOfBirth.isNullOrBlank()) add("تاريخ الميلاد")
        if (parsed.guardianPhone.isBlank() && existing?.guardianPhone.isNullOrBlank()) add("جوال ولي الأمر")
        if (parsed.categoryName.isBlank() && existing?.categoryId.isNullOrBlank()) add("الفئة")
    }

    private fun computeNewStudentFields(parsed: ParsedStudentRow): Map<String, String> = buildMap {
        put("full_name", parsed.fullName)
        parsed.trackCode?.let { put("track_code", it) }
        parsed.gender?.let { put("gender", it) }
        if (parsed.nationalId.isNotBlank()) put("national_id", parsed.nationalId)
        parsed.dateOfBirth?.let { put("date_of_birth", it) }
        if (parsed.schoolGrade.isNotBlank()) put("school_grade", parsed.schoolGrade)
        if (parsed.phone.isNotBlank()) put("phone", parsed.phone)
        if (parsed.guardianEmail.isNotBlank()) put("guardian_email", parsed.guardianEmail)
        if (parsed.guardianPhone.isNotBlank()) put("guardian_phone", parsed.guardianPhone)
        if (parsed.address.isNotBlank()) put("address", parsed.address)
        if (parsed.notes.isNotBlank()) put("notes", parsed.notes)
    }

    /** Only populates fields that are currently blank on [existing]. Never touches status/halaqa_id. */
    private fun computeBlankFillFields(
        existing: ExistingStudentSnapshot,
        parsed: ParsedStudentRow,
    ): Map<String, String> = buildMap {
        fun fill(key: String, current: String?, incoming: String?) {
            if (current.isNullOrBlank() && !incoming.isNullOrBlank()) put(key, incoming)
        }
        fill("track_code", existing.trackCode, parsed.trackCode)
        fill("category", existing.categoryId, parsed.categoryName)
        fill("gender", existing.gender, parsed.gender)
        fill("national_id", existing.nationalId, parsed.nationalId)
        fill("date_of_birth", existing.dateOfBirth, parsed.dateOfBirth)
        fill("school_grade", existing.schoolGrade, parsed.schoolGrade)
        fill("phone", existing.phone, parsed.phone)
        fill("guardian_email", existing.guardianEmail, parsed.guardianEmail)
        fill("guardian_phone", existing.guardianPhone, parsed.guardianPhone)
        fill("address", existing.address, parsed.address)
        fill("notes", existing.notes, parsed.notes)
    }

    /** Updates non-blank incoming fields that differ from [existing]. Never touches status/halaqa_id. */
    private fun computeUpdateFields(
        existing: ExistingStudentSnapshot,
        parsed: ParsedStudentRow,
    ): Map<String, String> = buildMap {
        fun update(key: String, current: String?, incoming: String?) {
            if (!incoming.isNullOrBlank() && incoming != current.orEmpty().trim()) put(key, incoming)
        }
        update("full_name", existing.fullName, parsed.fullName)
        update("track_code", existing.trackCode, parsed.trackCode)
        if (parsed.categoryName.isNotBlank() && existing.categoryId.isNullOrBlank()) {
            put("category", parsed.categoryName)
        }
        update("gender", existing.gender, parsed.gender)
        update("national_id", ImportRules.normalizeNationalId(existing.nationalId.orEmpty()), parsed.nationalId)
        update("date_of_birth", existing.dateOfBirth, parsed.dateOfBirth)
        update("school_grade", existing.schoolGrade, parsed.schoolGrade)
        update("phone", ImportRules.normalizePhone(existing.phone.orEmpty()), parsed.phone)
        update("guardian_email", existing.guardianEmail, parsed.guardianEmail)
        update("guardian_phone", ImportRules.normalizePhone(existing.guardianPhone.orEmpty()), parsed.guardianPhone)
        update("address", existing.address, parsed.address)
        update("notes", existing.notes, parsed.notes)
    }
}
