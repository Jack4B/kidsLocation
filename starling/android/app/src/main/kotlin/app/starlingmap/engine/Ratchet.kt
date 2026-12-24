package app.starlingmap.engine

// The Kotlin side of app/js/ratchet.js: the chain that destroys its own past.
// One key per ten minutes, each made from the one before it, which is then
// wiped, so a phone taken today cannot read what was sent yesterday.
//
// Not thread-safe: the engine drives it from one thread.
class Ratchet(val e0: Long, ck0: ByteArray, historyEpochs: Int = DEFAULT_HISTORY_EPOCHS) {
    companion object {
        const val MAX_CATCHUP_EPOCHS = 4320L // 30 days
        const val DEFAULT_HISTORY_EPOCHS = 6
        const val TRIM_HOLD_MS = 5 * 60 * 1000L

        fun epochAt(ms: Long): Long = Math.floorDiv(ms, Wire.EPOCH_MS)

        fun anchor(seed: ByteArray) = Crypto.hkdf(seed, "${Wire.PROTO}/anchor", 32)

        fun chainInit(seed: ByteArray) = Crypto.hkdf(seed, "${Wire.PROTO}/chain", 32)

        fun chainStep(ck: ByteArray) = Crypto.hkdf(ck, "${Wire.PROTO}/step", 32)

        fun channel(anchor: ByteArray): String = Wire.hex(Crypto.hkdf(anchor, "${Wire.PROTO}/channel-id", 16))

        fun messageKey(ck: ByteArray, member: String) = Crypto.hkdf(ck, "${Wire.PROTO}/msg|$member", 32)
    }

    private val chain = java.util.TreeMap<Long, ByteArray>()
    private val keys = HashMap<Pair<Long, String>, ByteArray>()
    private var window = maxOf(1, historyEpochs)
    private var sentEpoch = e0
    private var holdUntil = 0L

    // The newest epoch whose chain key is held.
    var head = e0
        private set
    var destroyed = false
        private set

    // While the relay backlog is read, positions keep to the window as it was when reading began.
    var backlogFloor: Long? = null
        private set

    init {
        require(e0 >= 0) { "bad generation epoch" }
        require(ck0.size == 32) { "bad chain key" }
        chain[e0] = ck0
    }

    val historyEpochs get() = window
    val trimHeld get() = holdUntil > 0
    val trimHeldUntil get() = holdUntil

    fun retainedEpochs(): List<Long> = chain.keys.toList()

    private fun forget(below: Long) {
        val old = chain.headMap(below)
        old.values.forEach(Crypto::zero)
        old.clear()
        keys.entries.removeAll { (k, v) -> (k.first < below).also { if (it) Crypto.zero(v) } }
    }

    // Against the clock, never against the newest epoch someone else claimed:
    // one phone with a fast clock would otherwise take everybody's window away.
    private fun trim(now: Long) {
        if (now < holdUntil) return
        holdUntil = 0
        backlogFloor = null
        forget(minOf(head, epochAt(now)) - window + 1)
    }

    fun holdTrim(now: Long) {
        // Never renewed: once a hold runs out, a trim happens before another can start.
        if (!destroyed && holdUntil == 0L) holdUntil = now + TRIM_HOLD_MS
    }

    fun holdForBacklog(now: Long) {
        holdTrim(now)
        if (now < holdUntil) backlogFloor = maxOf(backlogFloor ?: Long.MIN_VALUE, epochAt(now) - window + 1)
    }

    fun releaseTrim(now: Long) {
        holdUntil = 0
        trim(now)
    }

    fun setHistoryEpochs(n: Int, now: Long) {
        window = maxOf(1, n)
        holdUntil = 0
        trim(now)
    }

    // False for a jump past the cap, so a hostile epoch is a dropped message and not a busy phone.
    fun advanceTo(target: Long, now: Long): Boolean {
        if (destroyed) return false
        if (target <= head) return true
        if (target - head > MAX_CATCHUP_EPOCHS) return false
        var ck = chain.getValue(head)
        for (e in head + 1..target) {
            ck = chainStep(ck)
            chain[e] = ck
        }
        head = target
        trim(now)
        return true
    }

    // Exactly one key is ever tried for a message; null is a message to drop.
    fun keyFor(e: Long, member: String, now: Long): ByteArray? {
        if (destroyed || e < e0) return null
        if (e > epochAt(now) + Wire.MAX_SKEW_EPOCHS) return null
        if (e > head && !advanceTo(e, now)) return null
        val ck = chain[e] ?: return null
        return keys.getOrPut(e to member) { messageKey(ck, member) }
    }

    // The epoch this phone sends in: its own clock and its own last send, never a peer's.
    fun currentEpoch(now: Long): Long? {
        if (destroyed) return null
        val e = maxOf(sentEpoch, epochAt(now))
        if (!advanceTo(e, now)) return null
        sentEpoch = e
        return e
    }

    // On start and at every epoch. Too far behind to catch up means the kept
    // keys open nothing that still exists, so they go, and the caller says so.
    fun syncToClock(now: Long): Long? {
        val e = epochAt(now)
        if (e > head) {
            if (!advanceTo(e, now)) {
                destroy()
                return null
            }
        } else {
            trim(now)
        }
        return head
    }

    // The next generation's seed: our chain key at a named epoch mixed with the
    // rotator's fresh bytes. The chain key never leaves this class.
    fun nextSeed(ns: ByteArray, epoch: Long): ByteArray? {
        if (destroyed || ns.size != 32) return null
        val ck = chain[epoch] ?: return null
        val mixed = ck + ns
        return Crypto.hkdf(mixed, "${Wire.PROTO}/rekey", 32).also { Crypto.zero(mixed) }
    }

    class Snapshot(val e0: Long, val ck0: ByteArray)

    // The oldest key still held: enough to read the window again, and no more.
    fun snapshot(): Snapshot? = chain.firstEntry()?.let { Snapshot(it.key, it.value.copyOf()) }

    fun destroy() {
        destroyed = true
        chain.values.forEach(Crypto::zero)
        chain.clear()
        keys.values.forEach(Crypto::zero)
        keys.clear()
    }
}
