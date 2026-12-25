package com.mohammedsamir.halaqati.reportstudio

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.zip.ZipInputStream
import java.io.ByteArrayInputStream

/** Run on private debug candidate with generated fixtures; not a production user/session test. */
class ReportStudioDeviceTest {
    @get:Rule val compose=createAndroidComposeRule<ReportStudioDebugActivity>()
    @Test fun nativeCatalogSearchAndProtectedGuardian(){
        compose.onNodeWithText("البحث في 19 تقريرًا").performTextInput("ولي الأمر")
        compose.onNodeWithText("ولي الأمر · محجوب حتى التفويض").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithText("البحث في 19 تقريرًا").performTextClearance()
        compose.onNodeWithText("البحث في 19 تقريرًا").performTextInput("الشهري")
        compose.onNodeWithText("الشهري",substring=false).performClick()
        compose.onNodeWithText("Excel",substring=false).assertIsDisplayed()
        compose.onNodeWithText("Word",substring=false).assertIsDisplayed()
        compose.onNodeWithText("عرض PDF اختباري ثابت").performClick()
        compose.waitUntil(15000){compose.onAllNodesWithContentDescription("صفحة PDF 1").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithContentDescription("صفحة PDF 1").assertIsDisplayed()
    }
    @Test fun nativeP6ExportsAreRealOfficePackages(){
        for(format in listOf("xlsx","docx")){
            val bytes=StudioFixtureExport.bytes(compose.activity,StudioExportRequest("monthly",format))
            val names=mutableSetOf<String>()
            ZipInputStream(ByteArrayInputStream(bytes)).use{z->while(true){val e=z.nextEntry?:break;names.add(e.name);z.closeEntry()}}
            assertTrue(names.contains("[Content_Types].xml"))
            assertTrue(names.contains(if(format=="xlsx")"xl/workbook.xml" else "word/document.xml"))
        }
    }
}
