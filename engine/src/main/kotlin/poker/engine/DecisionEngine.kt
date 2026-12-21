package poker.engine

import java.util.Locale
import kotlin.math.abs

enum class Action { FOLD, CALL, CHECK, RAISE }

data class GameState(
    val hero: IntArray,
    val board: IntArray,
    /** Opponents still in the hand (not folded). */
    val opponents: Int,
    /** Total chips in the middle, including bets already made this round. */
    val pot: Long,
    /** Extra chips you must put in to call. 0 means you can check. */
    val toCall: Long,
    /** How strong a bet implies the bettor is: 1 = no bet, 2 = normal bet, 3 = big bet. */
    val aggression: Int = 1
)

data class Advice(
    val action: Action,
    val equity: Double,
    val potOdds: Double,
    /** Suggested raise size as a fraction of the pot, only when action == RAISE. */
    val raisePotFraction: Double?,
    val handName: String,
    val reason: String,
    /** Standard error of [equity] (0 when [exact]). */
    val stdErr: Double = 0.0,
    val samples: Int = 0,
    /** True when equity was enumerated exactly (one opponent, flop/turn/river). */
    val exact: Boolean = false,
    /** Expected profit in chips of continuing now: equity * pot - (1 - equity) * toCall. */
    val ev: Long = 0,
    /** True when equity sits within about 1.5 standard errors of a decision line. */
    val close: Boolean = false
)

data class DecisionConfig(
    /** Raise when equity beats the fair share (1 / players) by this much. */
    val raiseMargin: Double = 0.15,
    /** Call only when equity exceeds pot odds by at least this much. */
    val callBuffer: Double = 0.02,
    /** Cap on simulated deals. */
    val iterations: Int = 30_000,
    val timeBudgetMs: Long = 800,
    /** Stop simulating once equity is this many standard errors away from every decision line. */
    val stopZ: Double = 3.0,
    val seed: Long? = null
)

/**
 * Statistical decision rule:
 *  - equity    = win chance vs random hands: exact for one opponent after the flop, otherwise Monte Carlo that stops
 *                as soon as the decision is clear at [DecisionConfig.stopZ] standard errors (fast when obvious,
 *                thorough when close)
 *  - potOdds   = toCall / (pot + toCall)  (break-even equity for a call)
 *  - RAISE if equity >= max(fairShare + raiseMargin, potOdds + 0.15)
 *  - else CHECK if free, CALL if equity >= potOdds + callBuffer, otherwise FOLD
 *  - EV        = equity * pot - (1 - equity) * toCall
 */
class DecisionEngine(private val config: DecisionConfig = DecisionConfig()) {

    fun advise(state: GameState): Advice {
        val potOdds = if (state.toCall <= 0) 0.0 else state.toCall.toDouble() / (state.pot + state.toCall)
        val fairShare = 1.0 / (state.opponents + 1)
        val raiseThreshold = maxOf(fairShare + config.raiseMargin, potOdds + 0.15)
        val callThreshold = potOdds + config.callBuffer
        val lines = if (state.toCall > 0) listOf(raiseThreshold, callThreshold) else listOf(raiseThreshold)

        val simulator = EquitySimulator(config.seed)
        val sim = if (state.opponents == 1 && state.board.size >= 4 && state.aggression == 1) {
            simulator.exactHeadsUp(state.hero, state.board)
        } else {
            simulator.run(
                state.hero, state.board, state.opponents, config.iterations, config.timeBudgetMs,
                { equity, se -> lines.all { abs(equity - it) > config.stopZ * se } }, state.aggression
            )
        }
        val equity = sim.equity

        val cards = state.hero + state.board
        val handName = if (cards.size >= 5) HandEvaluator.CATEGORY_NAMES[HandEvaluator.category(HandEvaluator.evaluate(cards))]
        else "Preflop"

        val ev = (equity * state.pot - (1.0 - equity) * state.toCall).toLong()
        val slack = if (sim.exact) 0.01 else 1.5 * sim.stdErr
        val close = lines.any { abs(equity - it) <= slack }

        val eqPct = pct(equity)
        fun make(action: Action, frac: Double?, why: String) =
            Advice(action, equity, potOdds, frac, handName, why, sim.stdErr, sim.iterations, sim.exact, ev, close)

        return when {
            equity >= raiseThreshold -> {
                val frac = when {
                    equity < 0.70 -> 0.5
                    equity < 0.85 -> 0.75
                    else -> 1.0
                }
                make(Action.RAISE, frac,
                    "Equity $eqPct is above the ${pct(raiseThreshold)} raise line. Raise about ${(frac * 100).toInt()}% of the pot.")
            }
            state.toCall <= 0 -> make(Action.CHECK, null,
                "Equity $eqPct is below the ${pct(raiseThreshold)} raise line and checking is free.")
            equity >= callThreshold -> make(Action.CALL, null,
                "Equity $eqPct beats pot odds ${pct(potOdds)}, so calling is profitable long-term.")
            else -> make(Action.FOLD, null,
                "Equity $eqPct is below the ${pct(potOdds)} needed to call.")
        }
    }

    private fun pct(x: Double) = String.format(Locale.US, "%.0f%%", x * 100)
}
