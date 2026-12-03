package com.mohammedsamir.halaqati.data

import org.junit.Assert.*
import org.junit.Test

class ReportInputFingerprintTest {
    @Test fun fingerprintTracksOrderAndInputBoundaries() {
        val a = ReportInputFingerprint.digest(sequenceOf("a","bc","قرآن"))
        assertEquals(a, ReportInputFingerprint.digest(sequenceOf("a","bc","قرآن")))
        assertNotEquals(a, ReportInputFingerprint.digest(sequenceOf("ab","c","قرآن")))
        assertNotEquals(a, ReportInputFingerprint.digest(sequenceOf("bc","a","قرآن")))
        assertNotEquals(a, ReportInputFingerprint.digest(sequenceOf("a","bc","قرآن","")))
    }
}
