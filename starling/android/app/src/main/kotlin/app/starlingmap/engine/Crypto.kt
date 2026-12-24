package app.starlingmap.engine

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.bouncycastle.math.ec.rfc8032.Ed25519

// The two keypairs a member is. Ed25519 signs (P-256 for an identity made on an
// old WebView), P-256 agrees on the keys a re-key is sealed under.
class Identity(val pk: ByteArray, val epk: ByteArray, private val signer: (ByteArray) -> ByteArray, val agree: PrivateKey) {
    val alg: String = requireNotNull(Wire.algOf(pk)) { "bad signing key" }
    val memberId: String = Wire.memberId(pk, epk)

    fun sign(base: String): ByteArray = signer(Wire.utf8(base))

    companion object {
        fun ed25519(seed: ByteArray, epk: ByteArray, agree: PrivateKey): Identity {
            require(seed.size == 32)
            val own = seed.copyOf()
            val pk = ByteArray(32).also { Ed25519.generatePublicKey(own, 0, it, 0) }
            return Identity(pk, epk, { m -> ByteArray(64).also { Ed25519.sign(own, 0, m, 0, m.size, it, 0) } }, agree)
        }

        fun p256(key: PrivateKey, pk: ByteArray, epk: ByteArray, agree: PrivateKey) = Identity(
            pk,
            epk,
            { m ->
                Wire.rawSig(
                    Signature.getInstance("SHA256withECDSA").run {
                        initSign(key)
                        update(m)
                        sign()
                    },
                )
            },
            agree,
        )
    }
}

class Ephemeral(val privateKey: PrivateKey, val pub: ByteArray)

class Sealed(val n: ByteArray, val c: ByteArray)

// The Kotlin side of app/js/crypto.js: sealing, signing, key wrapping, invitations.
object Crypto {
    private val random = SecureRandom()

    fun randomBytes(n: Int): ByteArray = ByteArray(n).also { random.nextBytes(it) }

    fun zero(b: ByteArray?) {
        b?.fill(0)
    }

    // HKDF-SHA-256 with a salt of 32 zero bytes, as everywhere in the protocol.
    fun hkdf(secret: ByteArray, info: String, len: Int): ByteArray {
        fun mac(key: ByteArray) = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }
        val prk = mac(ByteArray(32)).doFinal(secret)
        val out = ByteArray(len)
        var block = ByteArray(0)
        var at = 0
        var i = 1
        val expand = mac(prk)
        while (at < len) {
            expand.update(block)
            expand.update(Wire.utf8(info))
            block = expand.doFinal(byteArrayOf(i++.toByte()))
            val take = minOf(block.size, len - at)
            block.copyInto(out, at, 0, take)
            at += take
        }
        zero(prk)
        return out
    }

    private fun gcm(mode: Int, key: ByteArray, iv: ByteArray, aad: ByteArray, data: ByteArray): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            updateAAD(aad)
            doFinal(data)
        }

    fun encrypt(key: ByteArray, iv: ByteArray, aad: ByteArray, data: ByteArray) = gcm(Cipher.ENCRYPT_MODE, key, iv, aad, data)

    fun decrypt(key: ByteArray, iv: ByteArray, aad: ByteArray, data: ByteArray): ByteArray? =
        runCatching { gcm(Cipher.DECRYPT_MODE, key, iv, aad, data) }.getOrNull()

    // Four random bytes, then ts: the counter never repeats under one key, and
    // the guard covers a device whose storage was rolled back.
    fun nonceFor(ts: Long): ByteArray = ByteBuffer.allocate(12).put(randomBytes(4)).putLong(ts).array()

    // Every message is padded with spaces to the same length, so the relay
    // cannot tell a position from a re-key by its size.
    fun seal(key: ByteArray, channel: String, member: String, epoch: Long, ts: Long, obj: Map<String, Any?>, nonce: ByteArray = nonceFor(ts)): Sealed {
        val json = Wire.utf8(Json.write(obj))
        require(json.size <= Wire.PAD_LEN) { "message too large" }
        val padded = json.copyOf(Wire.PAD_LEN)
        padded.fill(' '.code.toByte(), json.size)
        return Sealed(nonce, encrypt(key, nonce, Wire.aad(channel, member, epoch, ts), padded))
    }

    // The decoded object, or null for anything that fails to authenticate.
    fun open(key: ByteArray, channel: String, member: String, epoch: Long, ts: Long, n: ByteArray, c: ByteArray): Map<String, Any?>? {
        if (n.size != 12) return null
        val pt = decrypt(key, n, Wire.aad(channel, member, epoch, ts), c) ?: return null
        return Json.readObject(String(pt, Charsets.UTF_8))
    }

    fun post(id: Identity, channel: String, epoch: Long, sealed: Sealed, ts: Long): Map<String, Any?> {
        val n = Wire.b64u(sealed.n)
        val c = Wire.b64u(sealed.c)
        return linkedMapOf(
            "m" to id.memberId,
            "alg" to id.alg,
            "pk" to Wire.b64u(id.pk),
            "epk" to Wire.b64u(id.epk),
            "e" to epoch,
            "ts" to ts,
            "n" to n,
            "c" to c,
            "sig" to Wire.b64u(id.sign(Wire.sigBase(channel, id.memberId, epoch, ts, n, c))),
        )
    }

    // ------------------------------------------------------ key wrapping

    fun ephemeral(): Ephemeral {
        val kp = KeyPairGenerator.getInstance("EC").run {
            initialize(ECGenParameterSpec("secp256r1"), random)
            generateKeyPair()
        }
        return Ephemeral(kp.private, Wire.ecRaw(kp.public as ECPublicKey))
    }

    private fun wrapKey(own: PrivateKey, peer: ByteArray, channel: String, member: String): ByteArray? {
        val pub = Wire.ecPublic(peer) ?: return null
        val shared = KeyAgreement.getInstance("ECDH").run {
            init(own)
            doPhase(pub, true)
            generateSecret()
        }
        return hkdf(shared, "${Wire.PROTO}/wrap|$channel|$member", 32).also { zero(shared) }
    }

    private fun wrapAad(channel: String, member: String, context: String) = Wire.utf8("${Wire.PROTO}/rekey|$channel|$member|$context")

    // Nonce, then ciphertext. The context is everything the message around the
    // wrap claims, so nobody can lift a wrap into a message that says otherwise.
    fun sealTo(own: PrivateKey, peer: ByteArray, channel: String, member: String, data: ByteArray, context: String = ""): ByteArray? {
        val key = wrapKey(own, peer, channel, member) ?: return null
        val n = randomBytes(12)
        return (n + encrypt(key, n, wrapAad(channel, member, context), data)).also { zero(key) }
    }

    fun openSealed(id: Identity, peer: ByteArray, channel: String, member: String, wrapped: ByteArray, context: String = ""): ByteArray? {
        if (wrapped.size <= 12) return null
        val key = runCatching { wrapKey(id.agree, peer, channel, member) }.getOrNull() ?: return null
        return decrypt(key, wrapped.copyOf(12), wrapAad(channel, member, context), wrapped.copyOfRange(12, wrapped.size)).also { zero(key) }
    }

    // ------------------------------------------------------- invitations

    fun inviteChannel(secret: ByteArray): String = Wire.hex(hkdf(secret, "${Wire.PROTO}/invite-channel", 16))

    fun inviteKey(secret: ByteArray): ByteArray = hkdf(secret, "${Wire.PROTO}/invite-enc", 32)

    // Half a hash of the inviter's two keys, carried in the link.
    fun inviterCommitment(pk: ByteArray, epk: ByteArray): ByteArray = Wire.sha256(Wire.utf8("${Wire.PROTO}/inviter"), pk, epk).copyOf(16)

    fun inviteFragment(secret: ByteArray, commit: ByteArray, relay: String = ""): String {
        val head = "#j=${Wire.b64u(secret)}.${Wire.b64u(commit)}"
        return if (relay.isEmpty()) head else "$head.${Wire.b64u(Wire.utf8(relay))}"
    }

    class Invite(val secret: ByteArray, val commit: ByteArray, val relay: String)

    private val INVITE = Regex("#j=([A-Za-z0-9_-]{43})\\.([A-Za-z0-9_-]{22})(?:\\.([A-Za-z0-9_-]{1,2732}))?")

    // A link without the commitment, or with a relay not written exactly as we
    // would write it, is refused whole.
    fun parseInvite(hash: String?): Invite? {
        val m = INVITE.matchEntire(hash ?: return null) ?: return null
        val secret = Wire.unb64u(m.groupValues[1])?.takeIf { it.size == 32 } ?: return null
        val commit = Wire.unb64u(m.groupValues[2])?.takeIf { it.size == 16 } ?: return null
        var relay = ""
        if (m.groups[3] != null) {
            val bytes = Wire.unb64u(m.groupValues[3]) ?: return null
            val raw = runCatching {
                Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
            }.getOrNull() ?: return null
            relay = normalizeRelay(raw) ?: return null
            if (relay != raw) return null
        }
        return Invite(secret, commit, relay)
    }

    fun normalizeRelay(value: String?): String? {
        val s = value?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: return null
        val u = runCatching { java.net.URI(s).normalize() }.getOrNull() ?: return null
        if (!"https".equals(u.scheme, ignoreCase = true)) return null
        if (u.userInfo != null || u.query != null || u.fragment != null) return null
        val host = u.host?.lowercase() ?: return null
        val port = if (u.port == -1 || u.port == 443) "" else ":${u.port}"
        return "https://$host$port${(u.rawPath ?: "").trimEnd('/')}"
    }

    // --------------------------------------------------- emergency beacon

    fun helpChannel(secret: ByteArray): String = Wire.hex(hkdf(secret, "${Wire.PROTO}/help-channel-id", 16))

    fun helpKey(secret: ByteArray): ByteArray = hkdf(secret, "${Wire.PROTO}/help-enc", 32)

    fun beaconFragment(secret: ByteArray, expiresAt: Long, owner: String) = "#b=${Wire.b64u(secret)}.$expiresAt.$owner"

    class Beacon(val secret: ByteArray, val expiresAt: Long, val owner: String)

    private val BEACON = Regex("#b=([A-Za-z0-9_-]{43})\\.([0-9]{1,15})\\.([0-9a-f]{32})")

    fun parseBeacon(hash: String?): Beacon? {
        val m = BEACON.matchEntire(hash ?: return null) ?: return null
        val secret = Wire.unb64u(m.groupValues[1])?.takeIf { it.size == 32 } ?: return null
        return Beacon(secret, m.groupValues[2].toLong(), m.groupValues[3])
    }
}
