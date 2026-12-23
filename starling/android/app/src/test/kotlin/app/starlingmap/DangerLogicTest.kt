package app.starlingmap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DangerLogicTest {
    private val g = DangerLogic.G

    @Test
    fun crashNeedsSpeedImpactAndStop() {
        val d = DangerLogic(crash = true, fall = false)
        assertNull(d.speed(15.0, 0))
        assertTrue(d.wantsSensor(1000))
        assertNull(d.sample(5 * g, 2000))
        assertNull(d.speed(5.0, 5000))
        assertEquals(DangerLogic.Kind.CRASH, d.speed(0.5, 9000))
        // One alarm per impact.
        assertNull(d.speed(0.0, 10000))
    }

    @Test
    fun hardBrakeWithoutStopIsNoCrash() {
        val d = DangerLogic(crash = true, fall = false)
        d.speed(20.0, 0)
        d.sample(5 * g, 1000)
        assertNull(d.speed(15.0, 3000))
        assertNull(d.speed(0.0, 3000 + DangerLogic.CONFIRM_MS + 1))
    }

    @Test
    fun impactWhileWalkingIsNoCrash() {
        val d = DangerLogic(crash = true, fall = false)
        d.speed(1.2, 0)
        assertFalse(d.wantsSensor(100))
        d.sample(6 * g, 500)
        assertNull(d.speed(0.0, 2000))
    }

    @Test
    fun fallNeedsFreeFallImpactAndStillness() {
        val d = DangerLogic(crash = false, fall = true)
        var t = 0L
        repeat(20) { assertNull(d.sample(0.1 * g, t)); t += 20 }
        assertNull(d.sample(3 * g, t))
        t += 2000
        var hit: DangerLogic.Kind? = null
        while (t < 20_000 && hit == null) { hit = d.sample(1.0 * g, t); t += 100 }
        assertEquals(DangerLogic.Kind.FALL, hit)
    }

    @Test
    fun droppedPhonePickedUpIsNoFall() {
        val d = DangerLogic(crash = false, fall = true)
        var t = 0L
        repeat(20) { d.sample(0.1 * g, t); t += 20 }
        d.sample(3 * g, t)
        var hit: DangerLogic.Kind? = null
        // Picked up and carried: never ten seconds still.
        while (t < 25_000) { hit = hit ?: d.sample(if ((t / 1000) % 2 == 0L) 1.4 * g else 0.7 * g, t); t += 100 }
        assertNull(hit)
    }

    @Test
    fun shortDipIsNoFreeFall() {
        val d = DangerLogic(crash = false, fall = true)
        d.sample(0.1 * g, 0)
        d.sample(0.1 * g, 100)
        d.sample(3 * g, 120)
        var hit: DangerLogic.Kind? = null
        var t = 2000L
        while (t < 20_000) { hit = hit ?: d.sample(g, t); t += 100 }
        assertNull(hit)
    }
}
