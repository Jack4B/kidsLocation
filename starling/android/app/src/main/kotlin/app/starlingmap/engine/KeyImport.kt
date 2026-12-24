package app.starlingmap.engine

import java.io.File
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import org.bouncycastle.math.ec.rfc8032.Ed25519

// Moves the identity from the page to the Kotlin engine without changing who
// the member is. The page's private keys cannot be exported by script, but the
// WebView stores them in this app's own private folder, as PKCS8. They are read
// from there, by this app only, and proven against the public keys the page
// already published. Anything unproven is ignored; null means the page keeps
// doing the work.
//
// A copy split across a storage block is not found. The page then writes the
// identity record again and the search is repeated.
object KeyImport {
    private val ED25519 = unhex("302e020100300506032b657004220420")
    private val P256 = unhex("308187020100301306072a8648ce3d020106082a8648ce3d030107046d306b0201010420")
    private const val P256_LEN = 138
    private const val MAX_FILE = 32L * 1024 * 1024

    fun find(root: File, pk: ByteArray, epk: ByteArray): Identity? {
        if (Wire.algOf(pk) == null || Wire.ecPublic(epk) == null) return null
        var seed: ByteArray? = null
        var signing: PrivateKey? = null
        var agree: PrivateKey? = null
        // The newest file first: the identity was just written there.
        val files = root.walkTopDown().filter { it.isFile && it.length() in 1..MAX_FILE }.sortedByDescending { it.lastModified() }
        for (f in files) {
            val data = runCatching { f.readBytes() }.getOrNull() ?: continue
            if (pk.size == 32 && seed == null) {
                seed = matches(data, ED25519).firstNotNullOfOrNull { at ->
                    val from = at + ED25519.size
                    if (from + 32 > data.size) null else data.copyOfRange(from, from + 32).takeIf { publicOf(it).contentEquals(pk) }
                }
            }
            for (at in matches(data, P256)) {
                if (at + P256_LEN > data.size) continue
                val der = data.copyOfRange(at, at + P256_LEN)
                val key = runCatching { KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(der)) }.getOrNull()
                if (key != null && agree == null && belongs(key, epk)) agree = key
                if (key != null && pk.size == 65 && signing == null && belongs(key, pk)) signing = key
                der.fill(0)
            }
            data.fill(0)
            val a = agree ?: continue
            seed?.let { s -> return Identity.ed25519(s, epk, a).also { s.fill(0) } }
            signing?.let { return Identity.p256(it, pk, epk, a) }
        }
        return null
    }

    private fun unhex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun publicOf(seed: ByteArray) = ByteArray(32).also { Ed25519.generatePublicKey(seed, 0, it, 0) }

    // A key belongs to a public key when what it signs verifies there.
    private fun belongs(key: PrivateKey, pub: ByteArray): Boolean = runCatching {
        val probe = Crypto.randomBytes(32)
        val sig = Signature.getInstance("SHA256withECDSA").run {
            initSign(key)
            update(probe)
            sign()
        }
        Signature.getInstance("SHA256withECDSA").run {
            initVerify(Wire.ecPublic(pub))
            update(probe)
            verify(sig)
        }
    }.getOrDefault(false)

    private fun matches(data: ByteArray, head: ByteArray): Sequence<Int> = sequence {
        var i = 0
        while (i <= data.size - head.size) {
            var k = 0
            while (k < head.size && data[i + k] == head[k]) k++
            if (k == head.size) yield(i)
            i++
        }
    }
}
