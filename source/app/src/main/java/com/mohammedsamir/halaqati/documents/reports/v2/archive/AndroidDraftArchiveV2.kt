package com.mohammedsamir.halaqati.documents.reports.v2.archive

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.mohammedsamir.halaqati.domain.report.v2.ReportCanonicalHasherV2
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Private Android draft archive only. The caller must reauthorize the binding against
 * the live account and scope at every callback; a cached permission is not sufficient.
 * No official approval, cloud archive, or public-file publication is provided here.
 */
internal class AndroidDraftArchiveV2(
    context: Context,
    private val authorize: (Binding) -> Lease?,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** AAD-bound metadata, not a proof that the snapshot or renderer is authorized. */
    data class ArtifactContext(
        val snapshotHash: String, val styleHash: String, val documentHash: String,
        val format: String, val revisionOf: String? = null,
    )
    data class Binding(val accountId: String, val scopeDigest: String, val permissionEpoch: String,
        val engineVersion: String, val requestKey: String, val artifact: ArtifactContext? = null)
    data class Lease(val binding: Binding, val allowed: Boolean, val online: Boolean, val frozen: Boolean, val revoked: Boolean, val deviceProtected: Boolean, val expiresAtMs: Long)
    data class Receipt(val id: String, val sha256: String, val byteCount: Int, val official: Boolean = false, val revisionOf: String? = null)

    private val directory = File(context.applicationContext.noBackupFilesDir, "report-v2-drafts")
    private fun valid(binding: Binding, lease: Lease?) = lease != null &&
        lease.binding == binding && lease.allowed && lease.online && !lease.frozen &&
        !lease.revoked && lease.deviceProtected && lease.expiresAtMs > clock()

    internal fun accountDirectory(accountId: String) =
        File(directory, ReportCanonicalHasherV2.sha256Hex(accountId))

    internal fun keyAlias(accountId: String) =
        "halaqati.report-v2.draft." + ReportCanonicalHasherV2.sha256Hex(accountId)

    private fun requireBinding(b: Binding) {
        require(listOf(b.accountId, b.scopeDigest, b.permissionEpoch, b.engineVersion, b.requestKey).all { it.isNotBlank() && it.length <= 512 })
        b.artifact?.let { a ->
            require(listOf(a.snapshotHash,a.styleHash,a.documentHash).all { HASH.matches(it) })
            require(a.format in setOf("pdf","xlsx","docx","png","csv","text"))
            a.revisionOf?.let { require(UUID.fromString(it).toString() == it) }
        }
    }

    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 255) }

    // Version 1 bytes and AAD stay readable; no migration or overwrite of old drafts.
    private fun version(b: Binding) = if(b.artifact==null) 1 else 2
    private fun aad(b: Binding, id: String): ByteArray {
        val base=mapOf("version" to version(b), "id" to id, "account" to b.accountId, "scope" to b.scopeDigest,
            "epoch" to b.permissionEpoch, "engine" to b.engineVersion, "request" to b.requestKey)
        val a=b.artifact
        val fields=if(a==null)base else base+("artifact" to mapOf(
            "snapshotHash" to a.snapshotHash,"styleHash" to a.styleHash,"documentHash" to a.documentHash,
            "format" to a.format,"revisionOf" to a.revisionOf))
        return ReportCanonicalHasherV2.canonicalizeJcs(fields).toByteArray(Charsets.UTF_8)
    }

    private fun artifact(root: File, id: String): File {
        require(UUID.fromString(id).toString() == id)
        val file = File(root, "$id.draft").canonicalFile
        require(file.parentFile == root.canonicalFile)
        return file
    }

    private fun key(accountId: String, create: Boolean): SecretKey? = synchronized(KEY_LOCK) {
        val alias = keyAlias(accountId)
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return@synchronized it }
        if (!create) return@synchronized null
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setKeySize(256).build())
            generateKey()
        }
    }

    fun create(binding: Binding, bytes: ByteArray, expectedHash: String): Receipt? {
        if(binding.artifact?.revisionOf!=null)return null
        return createInternal(binding,bytes,expectedHash,null)
    }

    /** Append a separately encrypted revision; never overwrite or orphan a parent.
     * Both bindings need independent live authorization. No official publication. */
    fun createRevision(parent: Binding, parentId: String, binding: Binding, bytes: ByteArray, expectedHash: String): Receipt? {
        if(parent.artifact==null || binding.artifact==null || binding.artifact.revisionOf!=parentId ||
            parent.artifact.format!=binding.artifact.format || parent.copy(artifact=null)!=binding.copy(artifact=null))return null
        return createInternal(binding,bytes,expectedHash,parent to parentId)
    }

    private fun createInternal(binding: Binding, bytes: ByteArray, expectedHash: String,
        parent: Pair<Binding,String>?): Receipt? {
        var temp: File? = null
        try {
            requireBinding(binding)
            require(bytes.size in 1..MAX_BYTES)
            val before = authorize(binding)
            if (!valid(binding, before)) return null
            if(parent!=null && read(parent.first,parent.second)==null)return null
            val copied = bytes.copyOf()
            val hash = digest(copied)
            require(hash == expectedHash)
            val key = key(binding.accountId, true) ?: return null
            val id = UUID.randomUUID().toString()
            val root = accountDirectory(binding.accountId)
            if (!root.isDirectory && !root.mkdirs()) return null
            val dest = artifact(root, id)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            // Android Keystore generates its own randomized IV in encrypt mode.
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            require(iv.size == 12)
            cipher.updateAAD(aad(binding, id))
            val payload = ByteArrayOutputStream().also { buffer ->
                DataOutputStream(buffer).use { out ->
                    out.writeUTF(hash)
                    out.writeInt(copied.size)
                    out.write(copied)
                }
            }.toByteArray()
            val encrypted = cipher.doFinal(payload)
            RandomAccessFile(File(root, ".archive.lock"), "rw").use { lock ->
                val held = lock.channel.tryLock() ?: return null
                held.use {
                    if (dest.exists()) return null
                    temp = File.createTempFile(".draft-", ".tmp", root)
                    FileOutputStream(temp!!).use { out ->
                        out.write(version(binding))
                        out.write(iv)
                        out.write(encrypted)
                        out.flush()
                        out.fd.sync()
                    }
                    if (!valid(binding, authorize(binding)) || before!!.expiresAtMs <= clock() || dest.exists()) return null
                    if(parent!=null && read(parent.first,parent.second)==null)return null
                    if (!valid(binding, authorize(binding)) || before.expiresAtMs <= clock()) return null
                    if (!temp!!.renameTo(dest)) return null
                    return Receipt(id, hash, copied.size, revisionOf=binding.artifact?.revisionOf)
                }
            }
        } catch (_: Exception) {
            return null
        } finally {
            temp?.delete()
        }
    }

    fun read(binding: Binding, id: String): ByteArray? {
        try {
            requireBinding(binding)
            val before = authorize(binding)
            if (!valid(binding, before)) return null
            val file = artifact(accountDirectory(binding.accountId), id)
            if (!file.isFile || file.length() !in 30L..(MAX_BYTES + 256L)) return null
            val key = key(binding.accountId, false) ?: return null
            val raw = FileInputStream(file).use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > MAX_BYTES + 256) return null
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            if (raw.size < 30 || raw[0] != version(binding).toByte()) return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, raw.copyOfRange(1, 13)))
            cipher.updateAAD(aad(binding, id))
            val bytes = DataInputStream(ByteArrayInputStream(cipher.doFinal(raw.copyOfRange(13, raw.size)))).use { input ->
                val hash = input.readUTF()
                val size = input.readInt()
                require(size in 1..MAX_BYTES && size == input.available())
                ByteArray(size).also { input.readFully(it); require(digest(it) == hash) }
            }
            if (!valid(binding, authorize(binding)) || before!!.expiresAtMs <= clock()) return null
            return bytes
        } catch (_: Exception) {
            return null
        }
    }

    private companion object {
        const val MAX_BYTES = 32 * 1024 * 1024
        val KEY_LOCK = Any()
        val HASH = Regex("[a-f0-9]{64}")
    }
}
