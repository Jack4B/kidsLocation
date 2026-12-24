package app.starlingmap.engine

import java.security.KeyPairGenerator
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineTest {
    private val epoch = 2980471L
    private fun at(e: Long) = e * Wire.EPOCH_MS
    private fun ratchet(history: Int = 6) = Ratchet(epoch, Ratchet.chainInit(ByteArray(32) { 7 }), history)

    // ------------------------------------------------------------- JSON

    @Test fun jsonIsWrittenTheWayThePageWritesIt() {
        // Recorded from JSON.stringify.
        assertEquals("""{"a":"x/y","b":[1,-2.5,true,null],"c":{}}""", Json.write(linkedMapOf("a" to "x/y", "b" to listOf(1, -2.5, true, null), "c" to emptyMap<String, Any?>())))
        assertEquals("\"\\u0001\\b\\t\\n\\f\\r\\\"\\\\ż🏠\u2028\\ud83c\"", Json.write("\u0001\b\t\n\u000c\r\"\\ż🏠\u2028\ud83c"))
        for ((n, s) in listOf(
            0.0 to "0", -0.0 to "0", 5.0 to "5", 44.98 to "44.98", 1e21 to "1e+21", 1e20 to "100000000000000000000",
            1.5e-7 to "1.5e-7", 0.000001 to "0.000001", -1.25e-9 to "-1.25e-9", 1.7976931348623157e308 to "1.7976931348623157e+308",
            Double.NaN to "null",
        )) assertEquals(s, Json.write(n))
        assertEquals("1788282601000", Json.write(1788282601000L))
    }

    @Test fun jsonReadsItsOwnWritingAndRefusesTheRest() {
        val v = linkedMapOf("ts" to 1788282601000L, "lat" to 44.98, "n" to "Dom \"/\" 🏠", "l" to listOf(1L, null, false))
        assertEquals(v, Json.read(Json.write(v) + "   "))
        assertEquals("ż", Json.read("\"\\u017c\""))
        for (bad in listOf("", "{", "[1,]", "{\"a\" 1}", "01", "1 2", "nul", "\"\n\"", "\"\\x\"", "\"\\u+123\"", "{a:1}", "+1", ".5", "[".repeat(100000))) {
            assertNull(bad.take(10), Json.readObject(bad))
        }
        assertEquals(5L, Json.safeInt(5.0))
        for (bad in listOf(5.5, 9007199254740992L, "5", null, Double.NaN)) assertNull(Json.safeInt(bad))
    }

    // ---------------------------------------------------------- ratchet

    @Test fun oldKeysAreDestroyedAndAHostileEpochMovesNothing() {
        val r = ratchet()
        assertNull(r.keyFor(epoch + 3, "m", at(epoch)))
        assertEquals("a refused epoch does not move the chain", epoch, r.head)
        assertNotNull(r.keyFor(epoch, "m", at(epoch)))
        r.syncToClock(at(epoch + 10))
        assertEquals((epoch + 5..epoch + 10).toList(), r.retainedEpochs())
        assertNull(r.keyFor(epoch, "m", at(epoch + 10)))
        assertNull(r.syncToClock(at(epoch + 10 + 4321)))
        assertTrue(r.destroyed)
        assertNull(r.snapshot())
        assertNull(r.currentEpoch(at(epoch + 11)))
    }

    @Test fun aPeerWithAFastClockDoesNotMoveOurSendingEpoch() {
        val r = ratchet()
        assertNotNull(r.keyFor(epoch + 2, "m", at(epoch)))
        assertEquals(epoch + 2, r.head)
        assertEquals(epoch, r.currentEpoch(at(epoch)))
        assertEquals(epoch + 1, r.currentEpoch(at(epoch + 1)))
        assertEquals("nor does our own clock going back", epoch + 1, r.currentEpoch(at(epoch)))
    }

    @Test fun aHeldTrimKeepsTheBacklogForFiveMinutesOnly() {
        val r = ratchet(1)
        val now = at(epoch + 4)
        r.holdForBacklog(now)
        r.advanceTo(epoch + 4, now)
        assertNotNull(r.keyFor(epoch, "m", now))
        assertEquals(epoch + 4, r.backlogFloor)
        r.holdTrim(now + 60_000)
        assertEquals("a hold is never renewed", now + Ratchet.TRIM_HOLD_MS, r.trimHeldUntil)
        r.syncToClock(now + Ratchet.TRIM_HOLD_MS)
        assertEquals(listOf(epoch + 4), r.retainedEpochs())
        assertFalse(r.trimHeld)
        assertNull(r.backlogFloor)
    }

    @Test fun aSnapshotReopensTheSameWindow() {
        val r = ratchet()
        val now = at(epoch + 9)
        r.syncToClock(now)
        val s = r.snapshot()!!
        val again = Ratchet(s.e0, s.ck0)
        assertEquals(epoch + 4, s.e0)
        assertEquals(Wire.hex(r.keyFor(epoch + 9, "m", now)!!), Wire.hex(again.keyFor(epoch + 9, "m", now)!!))
    }

    // --------------------------------------------------- re-key, members

    @Test fun aRekeyBuiltHereMovesEveryoneWhoStaysAndNobodyElse() {
        val (a, b, c) = listOf("A", "B", "C").map(Vectors::identity)
        fun live() = Rekey.open(ByteArray(32) { 9 }, 4, epoch)
        val now = at(epoch + 3)
        val built = Rekey.build(a, live(), listOf(PinnedKey(b.memberId, b.epk)), listOf(c.memberId), now)!!
        val msg = Json.readObject(Json.write(built.posts.single()))!!
        val got = Rekey.apply(b, live().also { it.ratchet.syncToClock(now) }, msg, built.epoch, a.memberId)!!
        assertEquals(Wire.hex(built.seed), Wire.hex(got.seed))
        assertEquals(listOf(c.memberId), got.removed)
        assertEquals(5L, got.g)
        assertTrue(Membership.rosterConverged(listOf(a.memberId, c.memberId) - c.memberId, b.memberId, a.memberId, got.rh))
        assertFalse(Membership.rosterConverged(listOf(a.memberId, c.memberId), b.memberId, a.memberId, got.rh))
        assertNull(Rekey.apply(c, live().also { it.ratchet.syncToClock(now) }, msg + ("to" to c.memberId), built.epoch, a.memberId))
    }

    @Test fun aRecordFromTheInviterOpensAndFromAnyoneElseDoesNot() {
        val a = Vectors.identity("A")
        val c = Vectors.identity("C")
        val from = Sender(a.memberId, Wire.b64u(a.pk), Wire.b64u(a.epk))
        val head = Membership.Head(2, epoch, 1, "")
        val w = Membership.Welcome(head, ByteArray(32), from)
        val ch = "ab".repeat(16)
        val eph = Crypto.ephemeral()
        val sealed = Crypto.sealTo(eph.privateKey, c.epk, ch, c.memberId, Wire.utf8("""{"m":"x"}"""), Membership.welcomeContext(a.memberId, 2, epoch))!!
        val msg: Obj = mapOf("t" to "member", "eph" to Wire.b64u(eph.pub), "w" to Wire.b64u(sealed))
        assertEquals(mapOf("m" to "x"), Membership.openRecord(c, ch, w, from, msg))
        assertNull(Membership.openRecord(c, ch, w, Sender("0".repeat(32), from.pk, from.epk), msg))
        assertNull(Membership.openRecord(c, ch, Membership.Welcome(Membership.Head(3, epoch, 1, ""), ByteArray(32), from), from, msg))
    }

    // ------------------------------------------------------------- keys

    @Test fun aP256SigningIdentityWorksToo() {
        repeat(20) {
            val kp = KeyPairGenerator.getInstance("EC").run {
                initialize(ECGenParameterSpec("secp256r1"))
                generateKeyPair()
            }
            val agree = Crypto.ephemeral()
            val id = Identity.p256(kp.private, Wire.ecRaw(kp.public as ECPublicKey), agree.pub, agree.privateKey)
            assertEquals("p256", id.alg)
            val sig = id.sign("x$it")
            assertEquals(64, sig.size)
            assertTrue(Wire.verify("p256", id.pk, sig, "x$it"))
            assertFalse(Wire.verify("p256", id.pk, sig, "y"))
            assertFalse("the key names the algorithm", Wire.verify("ed25519", id.pk, sig, "x$it"))
        }
    }

    @Test fun badPointsAndBadBytesAreRefusedAndNothingThrows() {
        val good = Vectors.identity("A").epk
        val off = good.copyOf().also { it[64] = (it[64] + 1).toByte() }
        for (bad in listOf(off, ByteArray(65), ByteArray(65) { if (it == 0) 4 else 0 }, good.copyOf(33), ByteArray(0))) {
            assertNull(Wire.ecPublic(bad))
            assertNull(Crypto.openSealed(Vectors.identity("A"), bad, "c", "m", ByteArray(60)))
        }
        assertFalse(Wire.verify("ed25519", ByteArray(32), ByteArray(64), "x"))
        assertFalse(Wire.verify("p256", off, ByteArray(64), "x"))
        for (bad in listOf("a+b", "a=", "a", null, 5)) assertNull(Wire.unb64u(bad))
        assertNull(Crypto.open(ByteArray(32), "c", "m", 1, 1, ByteArray(12), ByteArray(0)))
    }

    @Test fun aMessageThatDoesNotFitIsRefusedBeforeItIsSealed() {
        val fits = mapOf("x" to "ż".repeat(252))
        assertEquals(Wire.PAD_LEN, Wire.utf8(Json.write(fits)).size)
        assertEquals(Wire.PAD_LEN + 16, Crypto.seal(ByteArray(32), "c", "m", 1, 1, fits).c.size)
        val tooBig = runCatching { Crypto.seal(ByteArray(32), "c", "m", 1, 1, mapOf("x" to "ż".repeat(253))) }
        assertTrue(tooBig.exceptionOrNull() is IllegalArgumentException)
    }

    // ------------------------------------------------------------ links

    @Test fun invitationAndBeaconLinks() {
        val secret = ByteArray(32) { it.toByte() }
        val commit = ByteArray(16) { 3 }
        val relay = "https://relay.example:8443/blisko"
        assertEquals(relay, Crypto.parseInvite(Crypto.inviteFragment(secret, commit, relay))!!.relay)
        assertEquals("", Crypto.parseInvite(Crypto.inviteFragment(secret, commit))!!.relay)
        for (bad in listOf("http://relay.example", "https://u:p@relay.example", "https://relay.example/", "https://relay.example/?a=1", "https://Relay.example", "https://relay.example:443", "x")) {
            assertNull(bad, Crypto.parseInvite(Crypto.inviteFragment(secret, commit, bad)))
        }
        assertNull(Crypto.parseInvite("#j=${Wire.b64u(secret)}"))
        val owner = "ab".repeat(16)
        val b = Crypto.parseBeacon(Crypto.beaconFragment(secret, 1788282601000, owner))!!
        assertEquals(1788282601000, b.expiresAt)
        assertEquals(owner, b.owner)
        assertNull(Crypto.parseBeacon("#b=${Wire.b64u(secret)}.x.$owner"))
    }

    @Test fun namesAreCleanedTheSameWay() {
        assertEquals("Anna", Wire.cleanText("An\u0000n\u009fa", 24))
        assertEquals("ab", Wire.cleanText("ab🏠", 3))
        assertEquals("ab🏠", Wire.cleanText("ab🏠c", 4))
        assertEquals("a", Wire.cleanText("\ud83ca", 5))
        assertEquals("", Wire.cleanText(5, 5))
    }
}
