package app.starlingmap.engine

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyImportTest {
    private val dir: File = Files.createTempDirectory("idb").toFile()

    @After fun clean() {
        dir.deleteRecursively()
    }

    private fun store(name: String, vararg parts: ByteArray) =
        File(dir, name).writeBytes(parts.fold(ByteArray(0)) { a, b -> a + Crypto.randomBytes(37) + b } + Crypto.randomBytes(9))

    @Test fun theSameMemberComesOutOfTheFiles() {
        val a = Vectors.identity("A")
        // Someone else's keys come first: they are read, and refused.
        store("000003.log", Vectors.signingBlob("B"), Vectors.agreementBlob("B"), Vectors.agreementBlob("A"), Vectors.signingBlob("A"))
        val got = KeyImport.find(dir, a.pk, a.epk)!!
        assertEquals(a.memberId, got.memberId)
        assertTrue(Wire.verify(a.alg, a.pk, got.sign("x"), "x"))
        val eph = Crypto.ephemeral()
        val w = Crypto.sealTo(eph.privateKey, a.epk, "c", "m", Wire.utf8("hi"))!!
        assertEquals("hi", String(Crypto.openSealed(got, eph.pub, "c", "m", w)!!))
    }

    @Test fun halfAnIdentityOrADamagedOneIsNone() {
        val a = Vectors.identity("A")
        assertNull(KeyImport.find(dir, a.pk, a.epk))
        store("1.log", Vectors.signingBlob("A"))
        assertNull(KeyImport.find(dir, a.pk, a.epk))
        store("2.log", Vectors.agreementBlob("A").also { it[50] = (it[50] + 1).toByte() })
        assertNull(KeyImport.find(dir, a.pk, a.epk))
        File(dir, "3.log").writeBytes(Vectors.agreementBlob("A").copyOf(100))
        assertNull(KeyImport.find(dir, a.pk, a.epk))
        store("4.log", Vectors.agreementBlob("A"))
        assertEquals("the two halves may lie in different files", a.memberId, KeyImport.find(dir, a.pk, a.epk)?.memberId)
    }
}
