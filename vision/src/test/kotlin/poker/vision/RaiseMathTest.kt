package poker.vision

import poker.engine.Action
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RaiseMathTest {
    @Test fun potSizedRaiseCallsThenBetsPot() {
        // pot 30,000 incl. blinds, facing 20,000: call -> pot 50,000, half pot = 25,000 on top of the 20,000 bet
        assertEquals(45_000L, RaiseMath.raiseTo(30_000, 20_000, 20_000, 0.5))
        // nothing to call (flop, pot 80,000): bet 75% of the pot
        assertEquals(60_000L, RaiseMath.raiseTo(80_000, 0, 0, 0.75))
    }

    @Test fun sliderYIsLinearAndClamped() {
        // knob at y=835 for the minimum 30,000 and y=290 for all-in 1,000,000 (measured on the real screen)
        assertEquals(835.0, RaiseMath.sliderY(30_000, 30_000, 1_000_000, 835.0, 290.0), 1e-9)
        assertEquals(290.0, RaiseMath.sliderY(1_000_000, 30_000, 1_000_000, 835.0, 290.0), 1e-9)
        assertEquals(668.0, RaiseMath.sliderY(330_700, 30_000, 1_000_000, 835.0, 290.0), 3.0)
        assertEquals(835.0, RaiseMath.sliderY(1, 30_000, 1_000_000, 835.0, 290.0), 1e-9)
        assertEquals(290.0, RaiseMath.sliderY(9_000_000, 30_000, 1_000_000, 835.0, 290.0), 1e-9)
    }

    @Test fun closeEnoughUsesPercentOfTarget() {
        assertTrue(RaiseMath.closeEnough(100_000, 102_000, 30_000, 1_000_000))
        assertFalse(RaiseMath.closeEnough(100_000, 140_000, 30_000, 1_000_000))
    }
}

class SessionStatsTest {
    private val a = listOf<Int?>(1, 2)
    private val b = listOf<Int?>(3, 4)

    @Test fun countsHandsOncePerHoleCards() {
        val s = SessionStats()
        assertTrue(s.onTurn(a, 1_000_000))
        assertFalse(s.onTurn(a, 990_000))
        assertTrue(s.onTurn(b, 1_200_000))
        assertEquals(2, s.hands)
        assertEquals(200_000L, s.profit)
    }

    @Test fun unreadableCardsAreIgnored() {
        val s = SessionStats()
        assertFalse(s.onTurn(listOf(1, null), 5))
        assertEquals(0, s.hands)
        assertNull(s.profit)
    }

    @Test fun vpipAndDrawdown() {
        val s = SessionStats()
        s.onTurn(a, 1_000_000); s.record(Action.RAISE)
        s.onTurn(b, 700_000); s.record(Action.FOLD)
        assertEquals(0.5, s.vpip, 1e-9)
        assertEquals(300_000L, s.worstDrawdown)
        assertEquals("2 hands · -300.0K · VPIP 50%", s.summary())
    }
}
