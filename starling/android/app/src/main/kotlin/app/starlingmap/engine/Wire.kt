package app.starlingmap.engine

import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECFieldFp
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.util.Base64
import org.bouncycastle.math.ec.rfc8032.Ed25519

// The Kotlin side of app/js/wire.js. The page and this file must agree to the
// byte; test/vectors/*.json holds both to the same recorded answers.
// Spec: docs/PROTOCOL.md. No Android in this package, so the JVM tests run it.
object Wire {
    const val PROTO = "starling/v2"
    const val PAD_LEN = 512
    const val TRAIL_CAP = 240
    const val MEMBER_CAP = 16
    const val TTL_MS = 24 * 60 * 60 * 1000L
    const val EPOCH_MS = 600_000L
    const val MAX_SKEW_EPOCHS = 2L
    const val ECDH_PK_LEN = 65

    private val B64U = Regex("[A-Za-z0-9_-]*")
    private val ID = Regex("[0-9a-f]{32}")

    fun utf8(s: String): ByteArray = s.toByteArray(Charsets.UTF_8)

    fun b64u(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    fun unb64u(s: Any?): ByteArray? {
        if (s !is String || !B64U.matches(s)) return null
        return runCatching { Base64.getUrlDecoder().decode(s) }.getOrNull()
    }

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    fun sha256(vararg parts: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").run {
            parts.forEach { update(it) }
            digest()
        }

    fun isId(s: Any?): Boolean = s is String && ID.matches(s)

    // Commits to both public keys: a member is their keys, and this names the pair.
    fun memberId(pk: ByteArray, epk: ByteArray): String = hex(sha256(utf8("$PROTO/member"), pk, epk)).substring(0, 32)

    // Six groups of five digits people read to each other.
    fun safetyNumber(pk: ByteArray, epk: ByteArray): String {
        val d = sha256(utf8("$PROTO/fp"), pk, epk)
        return (0 until 6).joinToString(" ") { g ->
            val n = ((d[g * 3].toInt() and 0xff) shl 16) or ((d[g * 3 + 1].toInt() and 0xff) shl 8) or (d[g * 3 + 2].toInt() and 0xff)
            (n % 100000).toString().padStart(5, '0')
        }
    }

    fun rosterHash(ids: Collection<String>): String = b64u(sha256(utf8("$PROTO/roster|${ids.sorted().joinToString(",")}")))

    fun sigBase(channel: String, member: String, e: Long, ts: Long, n: String, c: String) = "$PROTO|$channel|$member|$e|$ts|$n|$c"

    fun aad(channel: String, member: String, e: Long, ts: Long): ByteArray = utf8("$PROTO|$channel|$member|$e|$ts")

    // The key names its own algorithm; a field on the wire never does.
    fun algOf(pk: ByteArray): String? = when (pk.size) {
        32 -> "ed25519"
        65 -> "p256"
        else -> null
    }

    fun verify(alg: String?, pk: ByteArray, sig: ByteArray, base: String): Boolean {
        if (alg == null || alg != algOf(pk) || sig.size != 64) return false
        val data = utf8(base)
        return runCatching {
            if (alg == "ed25519") {
                Ed25519.verify(sig, 0, pk, 0, data, 0, data.size)
            } else {
                Signature.getInstance("SHA256withECDSA").run {
                    initVerify(ecPublic(pk) ?: return false)
                    update(data)
                    verify(derSig(sig))
                }
            }
        }.getOrDefault(false)
    }

    // C0 controls and lone surrogates grow to six bytes each in JSON, so they go.
    fun cleanText(v: Any?, max: Int): String {
        if (v !is String) return ""
        val out = StringBuilder()
        for (i in v.indices) if (!Character.isISOControl(v[i]) && !Json.loneSurrogate(v, i)) out.append(v[i])
        val cut = out.take(max).toString()
        return if (cut.isNotEmpty() && cut.last().isHighSurrogate()) cut.dropLast(1) else cut
    }

    // ------------------------------------------------------------- P-256

    val p256: ECParameterSpec by lazy {
        AlgorithmParameters.getInstance("EC").run {
            init(ECGenParameterSpec("secp256r1"))
            getParameterSpec(ECParameterSpec::class.java)
        }
    }

    // An uncompressed point that is really on the curve, or null. Providers
    // differ in whether they check, and a bad point must never reach an ECDH.
    fun ecPublic(raw: ByteArray?): ECPublicKey? {
        if (raw == null || raw.size != ECDH_PK_LEN || raw[0] != 4.toByte()) return null
        val x = BigInteger(1, raw.copyOfRange(1, 33))
        val y = BigInteger(1, raw.copyOfRange(33, 65))
        val p = (p256.curve.field as ECFieldFp).p
        if (x >= p || y >= p) return null
        val right = x.modPow(BigInteger.valueOf(3), p).add(p256.curve.a.multiply(x)).add(p256.curve.b).mod(p)
        if (y.multiply(y).mod(p) != right) return null
        return runCatching { KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(x, y), p256)) as ECPublicKey }.getOrNull()
    }

    fun ecRaw(key: ECPublicKey): ByteArray = byteArrayOf(4) + fixed32(key.w.affineX) + fixed32(key.w.affineY)

    private fun fixed32(n: BigInteger): ByteArray {
        val b = n.toByteArray()
        val out = ByteArray(32)
        val from = maxOf(0, b.size - 32)
        b.copyInto(out, 32 - (b.size - from), from)
        return out
    }

    // WebCrypto signs as r || s, Java as a DER sequence of the two.
    private fun derSig(raw: ByteArray): ByteArray {
        fun int(from: Int): ByteArray = BigInteger(1, raw.copyOfRange(from, from + 32)).toByteArray().let { byteArrayOf(2, it.size.toByte()) + it }
        val body = int(0) + int(32)
        return byteArrayOf(0x30, body.size.toByte()) + body
    }

    fun rawSig(der: ByteArray): ByteArray {
        // Both numbers are at most 33 bytes, so every length fits in one byte.
        val rLen = der[3].toInt()
        val sLen = der[5 + rLen].toInt()
        return fixed32(BigInteger(1, der.copyOfRange(4, 4 + rLen))) + fixed32(BigInteger(1, der.copyOfRange(6 + rLen, 6 + rLen + sLen)))
    }
}
