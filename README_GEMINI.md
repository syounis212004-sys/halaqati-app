# Focused Android mushaf review
Source commit d35ab50f50b4148f53b7dd427a568e3293f10af3. Development branch audit/android-v29130-month-rollover.
Review-only source subset. No APK/assets/data/config secrets. Not a buildable archive.
Check Gemini's P0/P1 findings against this newer source, especially nullable marks vs explicit empty marks, undo/span restore, readonly gestures/preferences, stale session cache, revisions, role scope and legacy clients. Read the Web companion archive and production metadata separately.

- source/app/build.gradle.kts
- source/app/src/androidTest/java/com/mohammedsamir/halaqati/ui/MushafMarkRenderingTest.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/data/HalaqatiRepository.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/data/LocalCache.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/data/MobileCoreHead.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/data/MobileDeltaCursor.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/data/MobileDeltaJson.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/data/MobileDeltaMerge.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/data/OfflineQueue.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/data/StudentGuardianRules.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/data/SupabaseApi.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/model/Models.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/quran/MushafEngine.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/quran/MushafOfflinePlan.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/quran/TilawahMarkJson.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/quran/TilawahMarks.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/ui/guardian/GuardianHomeScreen.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/ui/guardian/GuardianHomeViewModel.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/ui/guardian/GuardianUiState.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/ui/screens/GuardianParityScreens.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/ui/screens/MushafDkPage.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/ui/screens/MushafDock.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/ui/screens/MushafHomeScreen.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/ui/screens/MushafJump.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/ui/screens/MushafScreen.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/ui/screens/RecitationDialog.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/ui/screens/StudentFollowUpScreen.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/ui/screens/StudentProfileScreen.kt
- source/app/src/main/java/com/mohammedsamir/halaqati/ui/screens/TilawahMushafTools.kt
- source/app/src/test/java/com/mohammedsamir/halaqati/quran/MushafEngineTest.kt
- source/app/src/test/java/com/mohammedsamir/halaqati/quran/MushafJuzPagesTest.kt
- source/app/src/test/java/com/mohammedsamir/halaqati/quran/TilawahMarksTest.kt
- source/app/src/test/java/com/mohammedsamir/halaqati/ui/MushafReaderPolishTest.kt
- source/app/src/test/java/com/mohammedsamir/halaqati/ui/guardian/GuardianMistakesTest.kt
- source/migration/20261128120000_guardian_link_review_scope.sql
- source/migration/20261128120200_guardian_overview_primary_scope.sql
- source/migration/20261128120800_guardian_activity_overview_v12.sql
- source/migration/manual/v29135_scoped_delta.sql
- source/migration/tests/guardian_activity_overview_v12.sql
- source/migration/tests/guardian_link_review_scope.sql
- source/migration/tests/guardian_overview_primary_scope.sql
- source/migration/tests/v29135_scoped_delta.sql
- source/offline-db/src/main/java/com/mohammedsamir/halaqati/data/OfflineDatabase.kt