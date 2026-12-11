package com.mohammedsamir.halaqati.documents.reports.v2.archive

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.UUID

class AndroidDraftArchiveV2Test {
    @Test fun keystoreDraftRoundTripRejectsRevocationAndOtherScope() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val binding = AndroidDraftArchiveV2.Binding(UUID.randomUUID().toString(), "scope", "epoch", "engine", "request")
        val bytes = "sensitive synthetic report".toByteArray()
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
        var revoked = false
        var now = 1000L
        fun archive() = AndroidDraftArchiveV2(context, { b ->
            AndroidDraftArchiveV2.Lease(b, allowed = true, online = true, frozen = false, revoked = revoked, deviceProtected = true, expiresAtMs = 2000)
        }, { now })
        val store = archive()
        try {
            assertNull(store.create(binding, bytes, "0".repeat(64)))
            val receipt = checkNotNull(store.create(binding, bytes, hash))
            assertArrayEquals(bytes, archive().read(binding, receipt.id))
            assertFalse(receipt.official)
            val artifact = File(store.accountDirectory(binding.accountId), receipt.id + ".draft")
            assertFalse(artifact.readBytes().toString(Charsets.ISO_8859_1).contains(bytes.toString(Charsets.UTF_8)))
            assertNull(store.read(binding.copy(scopeDigest = "unrelated"), receipt.id))
            assertNull(store.read(binding.copy(accountId = UUID.randomUUID().toString()), receipt.id))
            assertNull(store.read(binding, "../escape"))
            revoked = true
            assertNull(store.read(binding, receipt.id))
            assertNull(store.create(binding, bytes, hash))
            revoked = false
            now = 2000
            assertNull(store.read(binding, receipt.id))
            now = 1000
            val tampered = artifact.readBytes()
            tampered[tampered.lastIndex] = (tampered.last().toInt() xor 1).toByte()
            artifact.writeBytes(tampered)
            assertNull(store.read(binding, receipt.id))
        } finally {
            store.accountDirectory(binding.accountId).deleteRecursively()
            java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(store.keyAlias(binding.accountId)) }
        }
    }
}
