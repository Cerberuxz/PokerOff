package poker.engine

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EquityAndDecisionTest {
    private fun eq(hero: String, board: String, opp: Int, n: Int = 40_000) =
        EquitySimulator(seed = 42).run(Cards.parseAll(hero), Cards.parseAll(board), opp, n).equity

    private fun near(expected: Double, actual: Double, tol: Double = 0.04) =
        assertTrue(abs(expected - actual) <= tol, "expected ~$expected but was $actual")

    @Test fun pocketAcesHeadsUp() = near(0.85, eq("Ah Ad", "", 1))
    @Test fun sevenDeuceOffsuitHeadsUp() = near(0.35, eq("7h 2c", "", 1))
    @Test fun madeNutFlushIsLocked() = near(1.0, eq("Ah Kh", "Qh 9h 2h 3c 4d", 2), 0.03)
    @Test fun moreOpponentsLowerEquity() = assertTrue(eq("Ah Ad", "", 1) > eq("Ah Ad", "", 5))
    @Test fun sameSeedIsDeterministic() = assertEquals(eq("Jd 3d", "7d 5s 2s", 3, 5_000), eq("Jd 3d", "7d 5s 2s", 3, 5_000))

    private fun advise(hero: String, board: String, opp: Int, pot: Long, toCall: Long) =
        DecisionEngine(DecisionConfig(seed = 1, iterations = 20_000)).advise(
            GameState(Cards.parseAll(hero), Cards.parseAll(board), opp, pot, toCall)
        )

    @Test fun aces_raise() = assertEquals(Action.RAISE, advise("Ah Ad", "", 3, 30_000, 0).action)
    @Test fun trash_checks_when_free() = assertEquals(Action.CHECK, advise("7h 2c", "", 1, 30_000, 0).action)
    @Test fun trash_folds_to_big_bet() = assertEquals(Action.FOLD, advise("7h 2c", "", 3, 20_000, 100_000).action)
    @Test fun decent_hand_calls_cheap_bet() = assertEquals(Action.CALL, advise("Tc 9c", "", 1, 100, 50).action)

    // ---- speed / accuracy additions -------------------------------------------------------------

    @Test fun exactRiverNutsIsCertain() {
        val r = EquitySimulator().exactHeadsUp(Cards.parseAll("Ah Kh"), Cards.parseAll("Qh 9h 2h 3c 4d"))
        assertEquals(1.0, r.equity, 1e-9)
        assertTrue(r.exact)
    }

    @Test fun exactMatchesMonteCarloOnTurn() {
        val hero = Cards.parseAll("Ad Kd")
        val board = Cards.parseAll("Qd 7c 2d 9h")
        val exact = EquitySimulator().exactHeadsUp(hero, board).equity
        val mc = EquitySimulator(seed = 3).run(hero, board, 1, 80_000).equity
        assertTrue(abs(exact - mc) < 0.01, "exact $exact vs monte carlo $mc")
    }

    @Test fun riverHeadsUpAdviceIsExact() {
        val a = DecisionEngine(DecisionConfig(seed = 1)).advise(
            GameState(Cards.parseAll("6d 8h"), Cards.parseAll("4h 2d Qd 4c Tc"), 1, 80_000, 0)
        )
        assertTrue(a.exact)
        assertTrue(abs(a.equity - 0.1076) < 0.002, "equity ${a.equity}")
    }

    @Test fun clearSpotsStopEarly() {
        val a = DecisionEngine(DecisionConfig(seed = 1)).advise(
            GameState(Cards.parseAll("Ah Ad"), IntArray(0), 3, 30_000, 0)
        )
        assertEquals(Action.RAISE, a.action)
        assertTrue(a.samples < 5_000, "used ${a.samples} samples")
    }

    @Test fun evIsPositiveForAStrongHandAndNegativeForTrashFacingABet() {
        val strong = DecisionEngine(DecisionConfig(seed = 1)).advise(GameState(Cards.parseAll("Ah Ad"), IntArray(0), 2, 30_000, 10_000))
        val trash = DecisionEngine(DecisionConfig(seed = 1)).advise(GameState(Cards.parseAll("7h 2c"), IntArray(0), 3, 20_000, 100_000))
        assertTrue(strong.ev > 0, "strong ev ${strong.ev}")
        assertTrue(trash.ev < 0, "trash ev ${trash.ev}")
    }
}
