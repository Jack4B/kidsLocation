package app.starlingmap.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CourierTest {
    private val epoch = 2980471L
    private val now = epoch * Wire.EPOCH_MS + 5000
    private val me = Vectors.identity("A")
    private val seed = ByteArray(32) { 9 }
    private val gen = Rekey.open(seed.copyOf(), 0, epoch - 3)
    private val fix = Courier.Fix(44.98123, -93.27456, 12.0, 0.5)

    private fun handover(vararg more: Pair<String, Any?>): Map<String, Any?> = mapOf(
        "pk" to Wire.b64u(me.pk), "epk" to Wire.b64u(me.epk), "ch" to gen.channel, "relay" to "https://relay.example",
        "e0" to epoch - 3, "ck" to Wire.b64u(Ratchet.chainInit(seed)), "last" to now + 50, "fences" to emptyList<Any>(),
        "base" to mapOf("t" to "loc", "name" to "Ana", "mode" to "precise", "ask" to "x", "due" to null),
    ) + more

    private fun make(vararg more: Pair<String, Any?>) = Courier.from(handover(*more), now) { _, _ -> me }

    private fun mode(m: String, t: String = "loc") = "base" to mapOf("t" to t, "name" to "Ana", "mode" to m)

    @Test fun aReceiverCannotTellItFromThePage() {
        val post = make()!!.post(fix, now)!!
        val ts = post.long("ts")
        assertEquals("after the page's own last post", now + 51, ts)
        val base = Wire.sigBase(gen.channel, me.memberId, epoch, ts, post.str("n"), post.str("c"))
        assertTrue(Wire.verify(me.alg, me.pk, Vectors.b64(post["sig"]), base))
        val key = gen.ratchet.keyFor(epoch, me.memberId, now)!!
        val got = Crypto.open(key, gen.channel, me.memberId, epoch, ts, Vectors.b64(post["n"]), Vectors.b64(post["c"]))!!
        assertEquals(mapOf("v" to 2L, "ts" to ts, "t" to "loc", "name" to "Ana", "mode" to "precise", "lat" to 44.98123, "lon" to -93.27456, "acc" to 12L, "bat" to 0.5).keys, got.keys)
        assertEquals(ts, got["ts"])
        assertEquals(44.98123, got["lat"])
    }

    @Test fun timeAlwaysGoesForwardAndTheKeyFollowsTheClock() {
        val c = make()!!
        val a = c.post(fix, now)!!
        val b = c.post(fix, now - 60_000)!!
        assertTrue(b.long("ts") > a.long("ts"))
        assertEquals(epoch + 2, c.post(fix, now + 2 * Wire.EPOCH_MS)!!["e"])
        assertNull("too long asleep to catch up", c.post(fix, now + 4400 * Wire.EPOCH_MS))
    }

    @Test fun aPrivatePlaceAndACoarsePositionStayHidden() {
        val fences = "fences" to listOf(listOf(44.982, -93.275, 250), listOf(10.0, 10.0, 100))
        val inside = make(fences, mode("precise"))!!.message(fix, now)
        assertEquals(44.982, inside["lat"])
        assertEquals(-93.275, inside["lon"])
        assertFalse("acc" in inside)
        val sos = make(fences, mode("precise", "sos"))!!.message(fix, now)
        assertEquals("an SOS says where you are", 44.98123, sos["lat"])
        val coarse = make(fences, mode("coarse"))!!.message(fix, now)
        assertEquals(44.98, coarse["lat"])
        assertEquals(-93.27, coarse["lon"])
        assertFalse("acc" in coarse)
        // Halves go up, as Math.round in the page.
        assertEquals(-93.12, Courier.grid(-93.125), 0.0)
        assertEquals(0.13, Courier.grid(0.125), 0.0)
    }

    @Test fun aBrokenHandoverIsRefused() {
        assertNotNull(make())
        for (bad in listOf(
            "ch" to "x", "ck" to "AA", "relay" to "http://relay.example", "relay" to "", "e0" to -1, "e0" to 1L, "pk" to "a+",
            "fences" to null, "fences" to listOf(listOf(1.0, 2.0)), "fences" to listOf(listOf(1.0, "x", 3)),
            "base" to mapOf("t" to "rekey", "mode" to "precise"), "base" to mapOf("t" to "loc"),
        )) assertNull(bad.toString(), make(bad))
        assertNull(Courier.from(handover(), now) { _, _ -> null })
    }
}
