package app.starlingmap.engine

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// Sends a position in the page's place while the page is frozen or gone. The
// page hands over what a position post needs each time it posts one itself
// (docs/SILNIK-KOTLIN.md); the message that comes out is the one the page would
// have written, from the same member on the same channel.
//
// In memory only, like the page's own live keys. Single-threaded, as Ratchet is.
class Courier private constructor(
    private val id: Identity,
    val channel: String,
    val relay: String,
    private val ratchet: Ratchet,
    private val base: Map<String, Any?>,
    private val fences: List<Fence>,
    private var lastTs: Long,
) {
    class Fence(val lat: Double, val lon: Double, val radius: Double)

    class Fix(val lat: Double, val lon: Double, val acc: Double?, val battery: Double?)

    val memberId get() = id.memberId

    // The signed post for this fix, or null when there is no key for now.
    fun post(fix: Fix, now: Long): Map<String, Any?>? {
        // The page posted with its own clock too; ours must come after both.
        val ts = maxOf(now, lastTs + 1)
        val epoch = ratchet.currentEpoch(ts) ?: return null
        val key = ratchet.keyFor(epoch, id.memberId, ts) ?: return null
        lastTs = ts
        val sealed = Crypto.seal(key, channel, id.memberId, epoch, ts, message(fix, ts))
        return Crypto.post(id, channel, epoch, sealed, ts)
    }

    fun message(fix: Fix, ts: Long): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        out["v"] = 2
        out["ts"] = ts
        out.putAll(base)
        val coarse = base["mode"] == "coarse"
        // A private place gives out its own middle, except in an SOS, as fenceSnap in places.js.
        val fence = if (coarse || base["t"] == "sos") null else inside(fix.lat, fix.lon)
        out["lat"] = if (coarse) grid(fix.lat) else fence?.lat ?: fix.lat
        out["lon"] = if (coarse) grid(fix.lon) else fence?.lon ?: fix.lon
        if (fence == null && base["mode"] == "precise" && fix.acc != null && fix.acc.isFinite()) out["acc"] = fix.acc
        if (fix.battery != null) out["bat"] = fix.battery
        return out
    }

    private fun inside(lat: Double, lon: Double): Fence? =
        fences.map { it to meters(lat, lon, it.lat, it.lon) }.filter { (f, d) -> d <= f.radius }.minByOrNull { it.second }?.first

    fun destroy() = ratchet.destroy()

    companion object {
        // Only what a position post may carry from the page; never a question or an answer to one.
        private val BASE = listOf("t", "name", "emoji", "hue", "mode", "cadence", "st", "due")
        private const val EARTH_R = 6371008.8

        // Null for a handover that is not whole: the page then keeps doing all the work.
        fun from(o: Map<String, Any?>, now: Long, identity: (pk: ByteArray, epk: ByteArray) -> Identity?): Courier? {
            val pk = Wire.unb64u(o["pk"]) ?: return null
            val epk = Wire.unb64u(o["epk"]) ?: return null
            val channel = o["ch"]?.takeIf(Wire::isId) as String? ?: return null
            val relay = o["relay"] as? String ?: return null
            if (Crypto.normalizeRelay(relay) != relay) return null
            val e0 = Json.safeInt(o["e0"])?.takeIf { it >= 0 } ?: return null
            val ck = Wire.unb64u(o["ck"])?.takeIf { it.size == 32 } ?: return null
            val given = o["base"] as? Map<*, *> ?: return null
            if (given["t"] != "loc" && given["t"] != "sos") return null
            if (given["mode"] != "precise" && given["mode"] != "coarse") return null
            // One fence we cannot read is a place someone wanted hidden: refuse the lot.
            val fences = (o["fences"] as? List<*> ?: return null).map { f ->
                val n = (f as? List<*>)?.map { Json.number(it) ?: return null }?.takeIf { it.size == 3 } ?: return null
                Fence(n[0]!!, n[1]!!, n[2]!!)
            }
            val id = identity(pk, epk) ?: return null
            val base = BASE.filter { given[it] != null }.associateWith { given[it] }
            val ratchet = Ratchet(e0, ck, 1)
            // Keep one key, the current one: this side never reads the past.
            if (ratchet.syncToClock(now) == null) return null
            return Courier(id, channel, relay, ratchet, base, fences, Json.safeInt(o["last"]) ?: 0)
        }

        // As coarsePos in fmt.js: about a kilometre.
        fun grid(v: Double): Double = floor(v * 100 + 0.5) / 100

        fun meters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val rad = Math.PI / 180
            val a = sq(sin((lat2 - lat1) * rad / 2)) + cos(lat1 * rad) * cos(lat2 * rad) * sq(sin((lon2 - lon1) * rad / 2))
            return 2 * EARTH_R * asin(min(1.0, sqrt(a)))
        }

        private fun sq(x: Double) = x * x
    }
}
