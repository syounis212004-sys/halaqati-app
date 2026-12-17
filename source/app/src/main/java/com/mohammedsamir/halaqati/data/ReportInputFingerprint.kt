package com.mohammedsamir.halaqati.data

import java.security.MessageDigest

/** Length framing keeps exact input boundaries, including empty fields, distinct. */
internal object ReportInputFingerprint {
    fun digest(parts: Sequence<String>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        parts.forEach { part ->
            val bytes = part.toByteArray(Charsets.UTF_8)
            digest.update(bytes.size.toString().toByteArray(Charsets.UTF_8))
            digest.update(0.toByte())
            digest.update(bytes)
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
