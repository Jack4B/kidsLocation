package app.starlingmap.engine

// Who posted a message, as the relay hands it over.
class Sender(val memberId: String, val pk: String, val epk: String)

// The Kotlin side of app/js/membership.js: whom a joining phone believes, and
// whether a circle agrees about who is in it.
object Membership {
    fun welcomeContext(by: String, g: Long, e0: Long) = "${Wire.PROTO}/welcome|$by|$g|$e0"

    // The keys must be the ones the sender's id names and the ones the link commits to.
    fun inviterMatches(commit: ByteArray?, from: Sender?): Boolean {
        if (commit == null || commit.size != 16 || from == null) return false
        val pk = Wire.unb64u(from.pk) ?: return false
        val epk = Wire.unb64u(from.epk) ?: return false
        if (Wire.memberId(pk, epk) != from.memberId) return false
        return java.security.MessageDigest.isEqual(commit, Crypto.inviterCommitment(pk, epk))
    }

    class Head(val g: Long, val e0: Long, val n: Long, val name: String)

    fun readWelcome(obj: Map<String, Any?>?, epoch: Long?): Head? {
        if (obj == null || obj["t"] != "welcome" || epoch == null) return null
        val g = Json.safeInt(obj["g"])?.takeIf { it >= 0 } ?: return null
        // Bounded by the epoch it was sent in: an old e0 would make the new chain destroy itself.
        val e0 = Json.safeInt(obj["e0"])?.takeIf { it >= 0 && Math.abs(it - epoch) <= Wire.MAX_SKEW_EPOCHS } ?: return null
        val n = Json.safeInt(obj["n"])?.takeIf { it in 1..64 } ?: return null
        if (obj["eph"] !is String || obj["w"] !is String) return null
        return Head(g, e0, n, Wire.cleanText(obj["name"], 24).trim())
    }

    class Welcome(val head: Head, val seed: ByteArray, val inviter: Sender)

    private fun unwrap(id: Identity, channel: String, obj: Map<String, Any?>, context: String): ByteArray? {
        val eph = Wire.unb64u(obj["eph"])?.takeIf { it.size == Wire.ECDH_PK_LEN } ?: return null
        val wrapped = Wire.unb64u(obj["w"]) ?: return null
        return Crypto.openSealed(id, eph, channel, id.memberId, wrapped, context)
    }

    // The sender is checked before anything they wrote is handled as a key.
    fun openWelcome(id: Identity, channel: String, commit: ByteArray?, from: Sender?, obj: Map<String, Any?>?, epoch: Long?): Welcome? {
        val head = readWelcome(obj, epoch) ?: return null
        if (!inviterMatches(commit, from)) return null
        val seed = unwrap(id, channel, obj!!, welcomeContext(from!!.memberId, head.g, head.e0)) ?: return null
        return if (seed.size == 32) Welcome(head, seed, from) else null
    }

    fun openRecord(id: Identity, channel: String, welcome: Welcome, from: Sender?, obj: Map<String, Any?>?): Map<String, Any?>? {
        if (obj == null || obj["t"] != "member" || from?.memberId != welcome.inviter.memberId) return null
        val raw = unwrap(id, channel, obj, welcomeContext(welcome.inviter.memberId, welcome.head.g, welcome.head.e0)) ?: return null
        return Json.readObject(String(raw, Charsets.UTF_8))
    }

    // The ids this phone hashes to compare with a rotator, who hashed the circle without themselves.
    fun rosterView(pinned: Collection<String>, self: String, by: String): List<String> = pinned.filter { it != by } + self

    fun rosterConverged(pinned: Collection<String>, self: String, by: String, rh: String?): Boolean =
        !rh.isNullOrEmpty() && rh == Wire.rosterHash(rosterView(pinned, self, by))
}
