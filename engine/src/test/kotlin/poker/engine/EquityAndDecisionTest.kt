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
}
