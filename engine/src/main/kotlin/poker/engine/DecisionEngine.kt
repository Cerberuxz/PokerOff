package poker.engine

import java.util.Locale

enum class Action { FOLD, CALL, CHECK, RAISE }

data class GameState(
    val hero: IntArray,
    val board: IntArray,
    /** Opponents still in the hand (not folded). */
    val opponents: Int,
    /** Total chips in the middle, including bets already made this round. */
    val pot: Long,
    /** Extra chips you must put in to call. 0 means you can check. */
    val toCall: Long
)

data class Advice(
    val action: Action,
    val equity: Double,
    val potOdds: Double,
    /** Suggested raise size as a fraction of the pot, only when action == RAISE. */
    val raisePotFraction: Double?,
    val handName: String,
    val reason: String
)

data class DecisionConfig(
    /** Raise when equity beats the fair share (1 / players) by this much. */
    val raiseMargin: Double = 0.15,
    /** Call only when equity exceeds pot odds by at least this much. */
    val callBuffer: Double = 0.02,
    val iterations: Int = 20_000,
    val timeBudgetMs: Long = 800,
    val seed: Long? = null
)

/**
 * Statistical decision rule:
 *  - equity    = simulated win chance vs random hands
 *  - potOdds   = toCall / (pot + toCall)  (break-even equity for a call)
 *  - RAISE if equity >= max(fairShare + raiseMargin, potOdds + 0.15)
 *  - else CHECK if free, CALL if equity >= potOdds + callBuffer, otherwise FOLD
 */
class DecisionEngine(private val config: DecisionConfig = DecisionConfig()) {

    fun advise(state: GameState): Advice {
        val sim = EquitySimulator(config.seed).run(
            state.hero, state.board, state.opponents, config.iterations, config.timeBudgetMs
        )
        val equity = sim.equity
        val potOdds = if (state.toCall <= 0) 0.0 else state.toCall.toDouble() / (state.pot + state.toCall)
        val fairShare = 1.0 / (state.opponents + 1)
        val raiseThreshold = maxOf(fairShare + config.raiseMargin, potOdds + 0.15)

        val cards = state.hero + state.board
        val handName = if (cards.size >= 5) HandEvaluator.CATEGORY_NAMES[HandEvaluator.category(HandEvaluator.evaluate(cards))]
        else "Preflop"

        val eqPct = pct(equity)
        return when {
            equity >= raiseThreshold -> {
                val frac = when {
                    equity < 0.70 -> 0.5
                    equity < 0.85 -> 0.75
                    else -> 1.0
                }
                Advice(Action.RAISE, equity, potOdds, frac, handName,
                    "Equity $eqPct is well above the ${pct(raiseThreshold)} raise line. Raise about ${(frac * 100).toInt()}% of the pot.")
            }
            state.toCall <= 0 -> Advice(Action.CHECK, equity, potOdds, null, handName,
                "Equity $eqPct is below the ${pct(raiseThreshold)} raise line and checking is free.")
            equity >= potOdds + config.callBuffer -> Advice(Action.CALL, equity, potOdds, null, handName,
                "Equity $eqPct beats pot odds ${pct(potOdds)}, so calling is profitable long-term.")
            else -> Advice(Action.FOLD, equity, potOdds, null, handName,
                "Equity $eqPct is below the ${pct(potOdds)} needed to call.")
        }
    }

    private fun pct(x: Double) = String.format(Locale.US, "%.0f%%", x * 100)
}
