package com.mohammedsamir.halaqati.data.report
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=android.app.Application::class)
class ReviewedReportArchiveTest {
 private val circle="00000000-0000-0000-0000-000000000011"
 private fun row()=JSONObject().put("artifactId","00000000-0000-0000-0000-000000000001")
  .put("circleId",circle).put("format","pdf").put("sha256","a".repeat(64)).put("byteCount",12).put("publishedAt","2026-12-12T12:00:00+00:00")
 private fun decode(row:JSONObject)=ReviewedReportArchive.decode(JSONArray().put(row).toString(),circle)
 @Test fun strictIndex() {
  assertEquals("application/pdf",decode(row()).single().mime)
  assertTrue(ReviewedReportArchive.decode("[]",circle).isEmpty())
  for (bad in listOf(row().put("circleId","foreign"),row().put("format","html"),row().put("sha256","bad"),row().put("byteCount",0),
   row().put("objectName","private"),row().put("publishedAt","invalid"))) {
   assertTrue(runCatching { decode(bad) }.isFailure)
  }
  assertTrue(runCatching { ReviewedReportArchive.decode(JSONArray().put(row()).put(row()).toString(),circle) }.isFailure)
 }
}
