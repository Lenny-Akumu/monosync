package ua.monosync.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class SloshTest {
    private fun settle(s: Slosh) { repeat(600) { s.step(1 / 60f) } }

    @Test fun flowsToTheLowerSideAndCalms() {
        val s = Slosh()
        s.pull(-5f, 8f)
        var most = 0f
        repeat(60) { s.step(1 / 60f); most = minOf(most, s.angle) }
        settle(s)
        assertEquals(-0.5586f, s.angle, 0.01f)
        assertTrue("overshoots", most < s.angle - 0.05f)
        assertTrue(s.calm)
    }

    @Test fun lyingFlatIsLevelAndTurningOverIsShort() {
        val s = Slosh()
        s.pull(0.3f, -0.2f); settle(s)
        assertEquals(0f, s.angle, 0.2f)
        s.pull(1f, -9f); settle(s)
        s.pull(-1f, -9f); settle(s)
        assertEquals(PI.toFloat(), s.angle, 0.2f)
    }

    @Test fun amountStaysTheSame() {
        val p = Pool(floatArrayOf(10f, 0f, 90f, 0f, 100f, 30f, 100f, 120f, 0f, 120f, 0f, 30f))
        for (top in listOf(118f, 90f, 40f)) for (a in listOf(-2.8f, -1.5f, -0.4f, 0.4f, 1f, 3.1f))
            assertEquals(p.under(top, 0f, 1f), p.under(p.depth(top, a), -sin(a), cos(a)), 6f)
    }
}
