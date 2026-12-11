package com.mohammedsamir.halaqati.reportspike.integration

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import javax.crypto.spec.SecretKeySpec

class EncryptedDraftArchiveSpikeTest {
    private val a=EncryptedDraftArchiveSpike.Binding("A","scope","epoch","engine","request")
    private val key=SecretKeySpec(ByteArray(32){(it+1).toByte()},"AES")
    private val bytes="Synthetic private student report sentinel".toByteArray()
    private val hash=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it.toInt() and 255)}
    private fun lease(b:EncryptedDraftArchiveSpike.Binding,until:Long=2000)=EncryptedDraftArchiveSpike.Lease(b,true,true,false,false,true,until)
    @Test fun persistentCiphertextAndAccountScopeBinding(){
        val dir=Files.createTempDirectory("report-draft-test").toFile()
        try {
            var now=1000L;var grant=lease(a)
            fun archive()=EncryptedDraftArchiveSpike(dir,{key},{grant},{now})
            val result=checkNotNull(archive().create(a,bytes,hash))
            assertFalse(result.official)
            val file=File(dir,result.id+".draft")
            assertFalse(file.readBytes().toString(Charsets.ISO_8859_1).contains(bytes.toString(Charsets.UTF_8)))
            assertArrayEquals(bytes,archive().read(a,result.id))
            // Even a deliberately shared test key cannot bypass the AAD scope.
            for(b in listOf(a.copy(accountId="B"),a.copy(scopeDigest="other"),a.copy(permissionEpoch="new"),a.copy(engineVersion="new"),a.copy(requestKey="other"))){
                grant=lease(b);assertNull(archive().read(b,result.id))
            }
            grant=lease(a).copy(frozen=true);assertNull(archive().read(a,result.id));assertTrue(file.exists())
            grant=lease(a);now=2000;assertNull(archive().read(a,result.id));assertTrue(file.exists())
            now=1000;val corrupted=file.readBytes();corrupted[corrupted.lastIndex]=(corrupted.last().toInt() xor 1).toByte();file.writeBytes(corrupted)
            assertNull(archive().read(a,result.id))
            assertNull(archive().read(a,"../escape"))
        } finally {dir.deleteRecursively()}
    }
    @Test fun revokeDuringCommitAndHashMismatchLeaveNoArtifact(){
        val dir=Files.createTempDirectory("report-draft-denied").toFile()
        try {
            var calls=0
            val archive=EncryptedDraftArchiveSpike(dir,{key},{b->lease(b).copy(revoked=++calls>1)},{1000})
            assertNull(archive.create(a,bytes,hash))
            assertTrue(dir.listFiles()!!.none{it.name.endsWith(".draft")||it.name.endsWith(".tmp")})
            val allowed=EncryptedDraftArchiveSpike(dir,{key},{b->lease(b)},{1000})
            assertNull(allowed.create(a,bytes,"0".repeat(64)))
            val first=checkNotNull(allowed.create(a,bytes,hash));val second=checkNotNull(allowed.create(a,bytes,hash))
            assertNotEquals(first.id,second.id);assertArrayEquals(bytes,allowed.read(a,first.id))
        } finally {dir.deleteRecursively()}
    }
}
