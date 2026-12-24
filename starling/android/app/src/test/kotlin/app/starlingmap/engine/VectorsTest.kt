package app.starlingmap.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// The Kotlin engine against the recorded answers of the protocol, the same ones
// the page is held to. Ed25519 and AES-GCM with a fixed nonce are deterministic,
// so sealing is compared byte for byte and not only opened.
class VectorsTest {
    private val session = Vectors.load("session")
    private val steps = session.list("steps")
    private val invite = session.obj("invite")

    private fun gen(g: Long) = session.list("generations").first { it["g"] == g }

    private fun open(g: Long, history: Int = 144) = gen(g).let { Rekey.open(Vectors.bytes(it["seed"]), g, it.long("e0"), history) }

    @Test fun everyInfoStringDerivesItsRecordedOutput() {
        val cases = Vectors.load("hkdf").list("cases")
        assertTrue(cases.size >= 11)
        for (c in cases) assertEquals(c.str("info"), c["okm"], Wire.hex(Crypto.hkdf(Vectors.bytes(c["ikm"]), c.str("info"), c.long("len").toInt())))
        fun okm(label: String) = cases.first { it["info"] == "${Wire.PROTO}/$label" }
        assertEquals(okm("invite-channel")["okm"], Crypto.inviteChannel(Vectors.bytes(okm("invite-channel")["ikm"])))
        assertEquals(okm("invite-enc")["okm"], Wire.hex(Crypto.inviteKey(Vectors.bytes(okm("invite-enc")["ikm"]))))
        assertEquals(okm("help-channel-id")["okm"], Crypto.helpChannel(Vectors.bytes(okm("help-channel-id")["ikm"])))
        assertEquals(okm("help-enc")["okm"], Wire.hex(Crypto.helpKey(Vectors.bytes(okm("help-enc")["ikm"]))))
    }

    @Test fun theChainReachesItsRecordedKeys() {
        val v = Vectors.load("chain")
        val seed = Vectors.bytes(v["seed"])
        val anchor = Ratchet.anchor(seed)
        assertEquals(v["anchor"], Wire.hex(anchor))
        assertEquals(v["channel"], Ratchet.channel(anchor))
        assertEquals(v["epochMs"], Wire.EPOCH_MS)
        val want = (v.list("steps") + v.obj("jump")).associate { it.long("i") to it["ck"] }
        var ck = Ratchet.chainInit(seed)
        var met = 0
        for (i in 0..v.obj("jump").long("i")) {
            if (i > 0) ck = Ratchet.chainStep(ck)
            want[i]?.let {
                assertEquals("CK_$i", it, Wire.hex(ck))
                met++
            }
        }
        assertEquals(want.size, met)
    }

    @Test fun messageKeysAndTheRecordedSeal() {
        val v = Vectors.load("keys")
        val r = Ratchet(v.long("e0"), Ratchet.chainInit(Vectors.bytes(v["seed"])), 144)
        for (e in v.list("entries")) {
            assertEquals(e["key"], Wire.hex(r.keyFor(e.long("e"), e.str("member"), e.long("e") * Wire.EPOCH_MS)!!))
        }
        val s = v.obj("seal")
        val nonce = Vectors.bytes(s["nonce"])
        val sealed = Crypto.seal(Vectors.bytes(s["key"]), s.str("channel"), s.str("member"), s.long("e"), s.long("ts"), s.obj("plaintext"), nonce)
        assertEquals("the same bytes the page writes", s["ciphertext"], Wire.b64u(sealed.c))

        fun reopen(ch: String = s.str("channel"), m: String = s.str("member"), e: Long = s.long("e"), ts: Long = s.long("ts")) =
            Crypto.open(Vectors.bytes(s["key"]), ch, m, e, ts, nonce, sealed.c)
        assertEquals(s["plaintext"], reopen())
        assertNull(reopen(ch = "f".repeat(32)))
        assertNull(reopen(m = "0".repeat(32)))
        assertNull(reopen(e = s.long("e") + 1))
        assertNull(reopen(ts = s.long("ts") + 1))

        val n = v.obj("nonce")
        val made = Wire.hex(Crypto.nonceFor(n.long("ts")))
        assertEquals(n.str("nonce").substring(8), made.substring(8))
        assertEquals(24, made.length)
    }

    @Test fun associatedDataAndTheSignedString() {
        val v = Vectors.load("strings")
        val m = v.obj("message")
        assertEquals(v.obj("aad")["hex"], Wire.hex(Wire.aad(m.str("channel"), m.str("member"), m.long("e"), m.long("ts"))))
        val base = Wire.sigBase(m.str("channel"), m.str("member"), m.long("e"), m.long("ts"), m.str("n"), m.str("c"))
        assertEquals(v.obj("sigBase")["string"], base)
    }

    @Test fun idsAndSafetyNumbers() {
        for (c in Vectors.load("identity").list("cases")) {
            val pk = Vectors.b64(c["pk"])
            val epk = Vectors.b64(c["epk"])
            assertEquals(c["memberId"], Wire.memberId(pk, epk))
            assertEquals(c["safetyNumber"], Wire.safetyNumber(pk, epk))
            assertEquals(c["alg"], Wire.algOf(pk))
            // The filler cases are bytes, not keys.
            if (c.str("label") in "ABC") assertNotNull(Wire.ecPublic(epk))
        }
        for (l in listOf("A", "B", "C")) assertEquals(Vectors.member(l)["memberId"], Vectors.identity(l).memberId)
    }

    @Test fun generationsLandOnTheirChannels() {
        for (rec in session.list("generations")) {
            assertEquals(rec["channel"], open(rec.long("g")).channel)
            assertEquals(rec["ck0"], Wire.hex(Ratchet.chainInit(Vectors.bytes(rec["seed"]))))
            @Suppress("UNCHECKED_CAST")
            assertEquals(rec["rosterHash"], Wire.rosterHash(rec["roster"] as List<String>))
        }
    }

    @Test fun everyRecordedPostIsVerifiedOpenedAndRebuiltToTheByte() {
        val gens = (0L..1L).associateWith { open(it) }
        var seen = 0
        for (s in steps.filter { (it["kind"] == "post" || it["kind"] == "join-request") && it["expect"] == "accept" }) {
            val post = s.obj("post")
            val ch = s.str("channel")
            val e = post.long("e")
            val ts = post.long("ts")
            val key = if (s["kind"] == "post") {
                gens.getValue(s.long("g")).ratchet.keyFor(e, post.str("m"), e * Wire.EPOCH_MS)!!
            } else {
                Crypto.inviteKey(Vectors.bytes(invite["secret"]))
            }
            val base = Wire.sigBase(ch, post.str("m"), e, ts, post.str("n"), post.str("c"))
            assertTrue(Wire.verify(post.str("alg"), Vectors.b64(post["pk"]), Vectors.b64(post["sig"]), base))
            assertFalse(Wire.verify(post.str("alg"), Vectors.b64(post["pk"]), Vectors.b64(post["sig"]), "$base "))
            val got = Crypto.open(key, ch, post.str("m"), e, ts, Vectors.b64(post["n"]), Vectors.b64(post["c"]))
            assertEquals(s["plaintext"], got)

            val id = Vectors.identity(s.str("by"))
            val again = Crypto.seal(key, ch, id.memberId, e, ts, got!!, Vectors.b64(post["n"]))
            assertEquals("a Kotlin phone writes what a page phone wrote", post, Crypto.post(id, ch, e, again, ts))
            seen++
        }
        assertEquals(5, seen)
    }

    @Test fun aPointOutsideTheWindowHasNoKey() {
        for (s in steps.filter { it["deliveredAtEpoch"] != null }) {
            val at = s.long("deliveredAtEpoch") * Wire.EPOCH_MS
            val r = open(s.long("g"), s.long("historyEpochs").toInt()).ratchet
            r.syncToClock(at)
            assertEquals(s.str("note"), s["expect"] == "accept", r.keyFor(s.long("e"), s.obj("post").str("m"), at) != null)
        }
    }

    @Test fun aRekeyReachesExactlyItsRecipients() {
        for (s in steps.filter { it["kind"] == "rekey" || it["kind"] == "removal" }) {
            val by = Vectors.member(s.str("by")).str("memberId")
            val me = s.long("mixEpoch")
            for (p in s.list("posts")) {
                val post = p.obj("post")
                val body = p.obj("plaintext")
                @Suppress("UNCHECKED_CAST")
                assertEquals(s["context"], Rekey.context(by, body.long("g"), body.long("e0"), me, body.str("rh"), body["rm"] as List<String>))

                fun live() = open(s.long("fromG")).also { it.ratchet.advanceTo(me, me * Wire.EPOCH_MS) }
                val got = Rekey.apply(Vectors.identity(p.str("to")), live(), body, post.long("e"), by)!!
                assertEquals(s["seed"], Wire.hex(got.seed))
                assertEquals(s["removed"], got.removed)
                assertEquals(gen(s.long("toG"))["channel"], Rekey.open(got.seed, got.g, got.e0).channel)

                for (other in listOf("A", "B", "C") - p.str("to")) {
                    val o = Vectors.identity(other)
                    assertNull(Rekey.apply(o, live(), body, post.long("e"), by))
                    assertNull("the wrap itself is dead to $other", Rekey.apply(o, live(), body + ("to" to o.memberId), post.long("e"), by))
                }
                // Someone else's name on it, or one more removal, and it does not open.
                val me2 = Vectors.identity(p.str("to"))
                assertNull(Rekey.apply(me2, live(), body, post.long("e"), me2.memberId))
                assertNull(Rekey.apply(me2, live(), body + ("rm" to listOf(me2.memberId)), post.long("e"), by))
                assertNull(Rekey.apply(me2, live(), body + ("g" to body.long("g") + 1), post.long("e"), by))
                assertNull(Rekey.apply(me2, live(), body + ("e0" to body.long("e0") + 3), post.long("e"), by))
            }
        }
    }

    @Test fun theWelcomeOpensOnlyForTheInviterInTheLink() {
        val s = steps.first { it["kind"] == "welcome" }
        val c = Vectors.identity("C")
        val a = Vectors.member("A").let { Sender(it.str("memberId"), it.str("pk"), it.str("epk")) }
        val b = Vectors.member("B").let { Sender(it.str("memberId"), it.str("pk"), it.str("epk")) }
        val link = Crypto.parseInvite(invite.str("fragment"))!!
        assertEquals(invite["secret"], Wire.hex(link.secret))
        assertEquals(invite["commitment"], Wire.b64u(link.commit))
        assertEquals(invite["channel"], Crypto.inviteChannel(link.secret))
        assertEquals(invite["fragment"], Crypto.inviteFragment(link.secret, link.commit, link.relay))
        assertArrayEquals(link.commit, Crypto.inviterCommitment(Vectors.b64(a.pk), Vectors.b64(a.epk)))

        val e0 = s.long("e0")
        assertEquals(s["context"], Membership.welcomeContext(a.memberId, s.long("g"), e0))
        val obj: Obj = mapOf("t" to "welcome", "g" to s["g"], "e0" to e0, "n" to s["n"], "eph" to s["eph"], "w" to s["w"])
        val got = Membership.openWelcome(c, s.str("channel"), link.commit, a, obj, e0)!!
        assertEquals(s["seed"], Wire.hex(got.seed))
        assertNull(Membership.openWelcome(c, s.str("channel"), link.commit, b, obj, e0))
        assertNull(Membership.openWelcome(c, s.str("channel"), link.commit, a, obj - "n", e0))
        assertNull(Membership.openWelcome(c, s.str("channel"), link.commit, a, obj, e0 + 3))
        assertNull(Membership.openWelcome(Vectors.identity("B"), s.str("channel"), link.commit, a, obj, e0))
    }

    @Test fun aRemovedMemberCannotFollow() {
        val s = steps.first { it["kind"] == "removal" }
        val b = Vectors.member("B").str("memberId")
        assertTrue(s.list("posts").none { it.obj("plaintext")["to"] == b })
        val me = s.long("mixEpoch")
        val r = open(1).ratchet
        r.advanceTo(me, me * Wire.EPOCH_MS)
        assertEquals("with the fresh bytes the seed is reachable", s["seed"], Wire.hex(r.nextSeed(Vectors.bytes(s["ns"]), me)!!))
        assertFalse(s["seed"] == Wire.hex(r.nextSeed(ByteArray(32), me)!!))
    }
}
