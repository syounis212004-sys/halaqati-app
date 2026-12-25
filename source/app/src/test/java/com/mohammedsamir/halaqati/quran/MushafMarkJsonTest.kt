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
    @Test fun promptOnVowelCountsOnceAndKeepsItsVisualPosition() {
        val session = MushafEngine.Session(2)
        val focus = MushafEngine.InkFocus(2, 1614)
        session.markWord("2:2:2", MushafEngine.MarkType.Prompt, MushafEngine.MarkKind.Harakah, 2, focus)
        assertEquals(1, session.totals().prompts)
        val payload = MushafMarkJson.encode(session.marksSnapshot(), null)
        val restored = requireNotNull(MushafMarkJson.decode(payload))
        assertEquals(session.marksSnapshot(), restored)
        assertEquals(1, MushafEngine.tally(restored).prompts)
        session.markWord("2:2:2", MushafEngine.MarkType.Prompt, MushafEngine.MarkKind.Harakah, 2, MushafEngine.InkFocus(3, 1616))
        assertEquals(1, session.totals().prompts)
        session.undo()
        assertEquals(focus, session.marksSnapshot().single().focus)
        val row = payload.getJSONArray("marks").getJSONObject(0)
        row.remove("whole_prompt")
        assertEquals(0.5, MushafEngine.tally(requireNotNull(MushafMarkJson.decode(payload))).promptsExact, 0.0)
        row.put("dk_index", -1)
        assertNull(MushafMarkJson.decode(payload))
    }

    @Test fun preserveDifferentDrawingVersionAndRejectInvalidMetadata() {
        val session = MushafEngine.Session(2)
        session.markWord("2:2:1", MushafEngine.MarkType.Prompt, MushafEngine.MarkKind.Harakah, 2,
            MushafEngine.InkFocus(0,1614,"previous-map"))
        val payload = MushafMarkJson.encode(session.marksSnapshot(), null)
        val decoded = requireNotNull(MushafMarkJson.decode(payload)).single()
        assertEquals("previous-map", decoded.focus?.version)
        val old = requireNotNull(decoded.focus)
        assertEquals(false, old.matchesGlyph(old.code))
        val current = old.copy(version = MushafEngine.DK_VERSION)
        assertEquals(false, current.matchesGlyph(null))
        assertEquals(false, current.matchesGlyph(current.code + 1))
        assertEquals(true, current.matchesGlyph(current.code))
        val row = payload.getJSONArray("marks").getJSONObject(0)
        row.put("whole_prompt","true")
        assertNull(MushafMarkJson.decode(payload))
        row.put("whole_prompt",true).put("kind","AyahStart")
        assertNull(MushafMarkJson.decode(payload))
    }
    @Test fun editingAnotherWordPreservesExactLegacyRow() {
        val s = MushafEngine.Session(2)
        s.markWord("2:2:1",MushafEngine.MarkType.Prompt,MushafEngine.MarkKind.Harakah,2,MushafEngine.InkFocus(1,1614))
        val old = MushafMarkJson.encode(s.marksSnapshot(),null)
        val row = old.getJSONArray("marks").getJSONObject(0)
        row.remove("dk_version")
        row.remove("whole_prompt")
        s.restore(requireNotNull(MushafMarkJson.decode(old)))
        s.markSpan(listOf("2:2:1","2:2:2"),MushafEngine.MarkType.Prompt)
        assertEquals(1.5,s.totals().promptsExact,0.0)
        val next = MushafMarkJson.encode(s.marksSnapshot(),old)
        assertEquals(row.toString(),next.getJSONArray("marks").getJSONObject(0).toString())
    }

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
