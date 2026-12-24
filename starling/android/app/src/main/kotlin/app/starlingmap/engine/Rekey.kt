package app.starlingmap.engine

class Generation(val g: Long, val e0: Long, val channel: String, val ratchet: Ratchet)

class PinnedKey(val memberId: String, val epk: ByteArray)

// The Kotlin side of app/js/rekey.js: how a circle heals and how it drops someone.
object Rekey {
    // Turns a seed into a live generation and wipes the seed.
    fun open(seed: ByteArray, g: Long, e0: Long, historyEpochs: Int = Ratchet.DEFAULT_HISTORY_EPOCHS): Generation {
        require(seed.size == 32) { "bad seed" }
        require(g >= 0) { "bad generation" }
        require(e0 >= 0) { "bad generation epoch" }
        val anchor = Ratchet.anchor(seed)
        val channel = Ratchet.channel(anchor)
        val ck0 = Ratchet.chainInit(seed)
        Crypto.zero(anchor)
        Crypto.zero(seed)
        return Generation(g, e0, channel, Ratchet(e0, ck0, historyEpochs))
    }

    // Everything the message claims, bound into each wrap.
    fun context(by: String, g: Long, e0: Long, me: Long, rh: String?, rm: List<String>): String =
        "$by|$g|$e0|$me|${rh ?: ""}|${rm.sorted().joinToString(",")}"

    class Built(val g: Long, val e0: Long, val seed: ByteArray, val rh: String, val posts: List<Map<String, Any?>>, val epoch: Long)

    // One message for each member who stays, on the current channel. Null when the chain is gone.
    fun build(id: Identity, gen: Generation, recipients: List<PinnedKey>, removed: List<String> = emptyList(), now: Long): Built? {
        val epoch = gen.ratchet.currentEpoch(now) ?: return null
        val ns = Crypto.randomBytes(32)
        val seed = gen.ratchet.nextSeed(ns, epoch) ?: return null
        val e0 = Ratchet.epochAt(now)
        val g = gen.g + 1
        val rh = Wire.rosterHash(recipients.map { it.memberId })
        val rm = removed.filter(Wire::isId)
        val context = context(id.memberId, g, e0, epoch, rh, rm)
        val posts = recipients.map { r ->
            val eph = Crypto.ephemeral()
            val w = requireNotNull(Crypto.sealTo(eph.privateKey, r.epk, gen.channel, r.memberId, ns, context)) { "bad agreement key" }
            linkedMapOf(
                "t" to "rekey", "g" to g, "e0" to e0, "me" to epoch, "to" to r.memberId,
                "eph" to Wire.b64u(eph.pub), "w" to Wire.b64u(w), "rm" to rm, "rh" to rh,
            )
        }
        Crypto.zero(ns)
        return Built(g, e0, seed, rh, posts, epoch)
    }

    class Applied(val seed: ByteArray, val g: Long, val e0: Long, val rh: String?, val removed: List<String>, val by: String)

    // `epoch` comes from the signed header, `sender` is someone already pinned.
    // Each bound below closes a way for one member to wipe or split the circle;
    // the reasons are written out in rekey.js.
    fun apply(id: Identity, gen: Generation, msg: Map<String, Any?>?, epoch: Long, sender: String): Applied? {
        if (msg == null || msg["t"] != "rekey" || msg["to"] != id.memberId || !Wire.isId(sender)) return null
        val g = Json.safeInt(msg["g"]) ?: return null
        if (g != gen.g + 1) return null
        val e0 = Json.safeInt(msg["e0"]) ?: return null
        if (e0 < 0 || Math.abs(e0 - epoch) > Wire.MAX_SKEW_EPOCHS) return null
        val me = Json.safeInt(msg["me"]) ?: return null
        if (me < 0 || me > epoch) return null
        val eph = Wire.unb64u(msg["eph"]) ?: return null
        val wrapped = Wire.unb64u(msg["w"]) ?: return null
        if (eph.size != Wire.ECDH_PK_LEN) return null
        val rh = msg["rh"] as? String
        val rm = (msg["rm"] as? List<*>).orEmpty().filterIsInstance<String>().filter(Wire::isId)
        val ns = Crypto.openSealed(id, eph, gen.channel, id.memberId, wrapped, context(sender, g, e0, me, rh, rm)) ?: return null
        if (ns.size != 32) return null
        val seed = gen.ratchet.nextSeed(ns, me)
        Crypto.zero(ns)
        return seed?.let { Applied(it, g, e0, rh, rm, sender) }
    }

    fun rosterAgrees(claimed: String?, ids: Collection<String>): Boolean = claimed.isNullOrEmpty() || claimed == Wire.rosterHash(ids)
}
