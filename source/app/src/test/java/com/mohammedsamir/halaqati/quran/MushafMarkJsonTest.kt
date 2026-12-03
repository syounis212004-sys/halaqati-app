package com.mohammedsamir.halaqati.quran

import android.app.Application
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MushafMarkJsonTest {
    @Test fun roundTripRestoresBaselineAndSpanSequence() {
        val a = MushafEngine.Session(2)
        a.markSpan(listOf("2:1:1","2:1:2"), MushafEngine.MarkType.Mistake)
        val payload = MushafMarkJson.encode(a.marksSnapshot(), null)
        val b = MushafEngine.Session(2)
        b.restore(requireNotNull(MushafMarkJson.decode(payload)))
        assertEquals(a.marksSnapshot(),b.marksSnapshot())
        assertFalse(b.canUndo)
        b.markSpan(listOf("2:2:1"), MushafEngine.MarkType.Prompt)
        assertTrue(b.marksSnapshot().last().span > a.marksSnapshot().last().span)
        b.undo()
        assertEquals(a.marksSnapshot(), b.marksSnapshot())
        b.eraseWords(b.marksSnapshot().map { it.id })
        assertEquals(emptyList<MushafEngine.Mark>(), MushafMarkJson.decode(MushafMarkJson.encode(b.marksSnapshot(),payload)))
        assertNull(MushafMarkJson.decode(null))
        assertNull(MushafMarkJson.decode(payload.put("version",2)))
    }
}
