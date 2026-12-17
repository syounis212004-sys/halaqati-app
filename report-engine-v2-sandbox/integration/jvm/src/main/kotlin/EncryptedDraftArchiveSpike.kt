package com.mohammedsamir.halaqati.reportspike.integration

import com.mohammedsamir.halaqati.domain.report.v2.ReportCanonicalHasherV2
import java.io.*
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Isolated JVM encrypted draft persistence. Not Android Keystore, Storage RLS or official archive. */
class EncryptedDraftArchiveSpike(
    private val directory: File,
    private val keyForAccount: (String) -> SecretKey?,
    private val authorize: (Binding) -> Lease?,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    data class Binding(val accountId:String,val scopeDigest:String,val permissionEpoch:String,val engineVersion:String,val requestKey:String)
    data class Lease(val binding:Binding,val allowed:Boolean,val online:Boolean,val frozen:Boolean,val revoked:Boolean,val deviceProtected:Boolean,val expiresAtMs:Long)
    data class Receipt(val id:String,val sha256:String,val byteCount:Int,val official:Boolean=false)
    private val random=SecureRandom()
    private val maxBytes=32*1024*1024
    private fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it.toInt() and 255)}
    private fun valid(b:Binding,l:Lease?)=l!=null&&l.binding==b&&l.allowed&&l.online&&!l.frozen&&!l.revoked&&l.deviceProtected&&l.expiresAtMs>clock()
    private fun requireBinding(b:Binding) {
        require(listOf(b.accountId,b.scopeDigest,b.permissionEpoch,b.engineVersion,b.requestKey).all{it.isNotBlank()&&it.length<=512})
    }
    private fun aad(b:Binding,id:String)=ReportCanonicalHasherV2.canonicalizeJcs(mapOf("version" to 1,"id" to id,"account" to b.accountId,
        "scope" to b.scopeDigest,"epoch" to b.permissionEpoch,"engine" to b.engineVersion,"request" to b.requestKey)).toByteArray(Charsets.UTF_8)
    private fun file(id:String):File {
        require(UUID.fromString(id).toString()==id)
        val root=directory.canonicalFile
        val f=File(root,id+".draft").canonicalFile
        require(f.parentFile==root)
        return f
    }
    /** Only accepts test artifacts with a caller-supplied digest; does not certify file format. */
    fun create(b:Binding,bytes:ByteArray,expectedHash:String):Receipt? {
        var temp:File?=null
        try {
            requireBinding(b);require(bytes.size in 1..maxBytes)
            val before=authorize(b);if(!valid(b,before))return null
            val copied=bytes.copyOf();val sha=digest(copied);require(sha==expectedHash)
            val key=keyForAccount(b.accountId)?:return null
            val id=UUID.randomUUID().toString()
            val root=directory.canonicalFile
            if(!root.isDirectory&&!root.mkdirs())return null
            val dest=file(id);val nonce=ByteArray(12).also(random::nextBytes)
            val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key,GCMParameterSpec(128,nonce));cipher.updateAAD(aad(b,id))
            val payload=ByteArrayOutputStream().also{buf->DataOutputStream(buf).use{out->out.writeUTF(sha);out.writeInt(copied.size);out.write(copied)}}.toByteArray()
            val encrypted=cipher.doFinal(payload)
            // Persistent OS lock inode: never delete a lock on age, never steal a live lock.
            // All cooperating writers use the same private directory lock.
            RandomAccessFile(File(root,".archive.lock"),"rw").use { lock ->
                val held=lock.channel.tryLock()?:return null
                held.use {
                    if(dest.exists())return null
                    temp=File.createTempFile(".draft-",".tmp",root)
                    FileOutputStream(temp!!).use { out -> out.write(byteArrayOf(1));out.write(nonce);out.write(encrypted);out.flush();out.fd.sync() }
                    val after=authorize(b)
                    if(!valid(b,after)||before!!.expiresAtMs<=clock()||dest.exists())return null
                    if(!temp!!.renameTo(dest))return null
                    return Receipt(id,sha,copied.size)
                }
            }
        }catch(_:Exception){return null}
        finally{temp?.delete()}
    }
    fun read(b:Binding,id:String):ByteArray? {
        try {
            requireBinding(b);val before=authorize(b);if(!valid(b,before))return null
            val key=keyForAccount(b.accountId)?:return null
            val f=file(id);if(!f.isFile||f.length() !in 30L..(maxBytes+256L))return null
            val raw=FileInputStream(f).use{input->
                val out=ByteArrayOutputStream();val buf=ByteArray(8192)
                while(true){val n=input.read(buf);if(n<0)break;if(out.size()+n>maxBytes+256)return null;out.write(buf,0,n)}
                out.toByteArray()
            }
            if(raw[0]!=1.toByte())return null
            val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,raw.copyOfRange(1,13)));cipher.updateAAD(aad(b,id))
            val bytes=DataInputStream(ByteArrayInputStream(cipher.doFinal(raw.copyOfRange(13,raw.size)))).use{input->
                val sha=input.readUTF();val size=input.readInt();require(size in 1..maxBytes&&size==input.available())
                ByteArray(size).also{input.readFully(it);require(digest(it)==sha)}
            }
            val after=authorize(b)
            if(!valid(b,after)||before!!.expiresAtMs<=clock())return null
            return bytes
        }catch(_:Exception){return null}
    }
}
