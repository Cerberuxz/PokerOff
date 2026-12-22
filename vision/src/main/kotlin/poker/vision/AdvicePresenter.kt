package poker.vision

import java.util.Locale
import poker.engine.Action
import poker.engine.DecisionConfig
import poker.engine.DecisionEngine

enum class Tone { WAIT, FOLD, CHECK_CALL, RAISE, ERROR }

/** What to actually do on your turn (used by auto-play). [raiseTo] is the total bet to raise to. */
data class Play(val action: Action, val raiseTo: Long? = null)

/** What the overlay should show. */
data class OverlayModel(
    val headline: String,
    val detail: String,
    val tone: Tone,
    /** Win chance 0..1 for the bar; null hides it. */
    val equity: Double? = null,
    /** The concrete move for your turn; null for waiting / error / premove models. */
    val play: Play? = null
)

/**
 * Pure logic between the table reader and the overlay (no Android code, unit-tested on the JVM).
 * Re-runs the simulation only when the situation changes.
 */
class AdvicePresenter(
    private val engine: DecisionEngine = DecisionEngine(DecisionConfig(timeBudgetMs = 600))
) {
    private var lastKey: String? = null
    private var lastModel: OverlayModel? = null

    /** Overlay text for "it is not your turn" (used when the cheap turn probe says the buttons are not lit). */
    fun waiting(): OverlayModel {
        lastKey = null
        return OverlayModel("Waiting for your turn", "", Tone.WAIT)
    }

    /** Returns null to mean "leave the overlay as it is" (the raise slider is open). */
    fun present(s: TableState): OverlayModel? {
        if (!s.heroTurn && !s.heroIn) {
            lastKey = null
            return OverlayModel("Folded", "Waiting for the next hand", Tone.WAIT)
        }
        if (!s.heroTurn) return premove(s)
        if (s.sliderOpen) return null

        val missing = ArrayList<String>()
        if (s.hero.any { it == null }) missing.add("your cards")
        if (s.board.any { it == null }) missing.add("the board")
        if (s.pot == null) missing.add("the pot")
        if (s.bets.values.any { it == null }) missing.add("a bet")
        if (missing.isNotEmpty()) {
            return OverlayModel("Can't read " + missing.joinToString(", "), "Check the screen yourself", Tone.ERROR)
        }
        val gs = Advisor.toGameState(s)
            ?: return OverlayModel("Can't find opponents", "Check the screen yourself", Tone.ERROR)

        val key = listOf(gs.hero.toList(), gs.board.toList(), gs.opponents, gs.pot, gs.toCall, gs.aggression).joinToString("|")
        if (key == lastKey) lastModel?.let { return it }

        val a = engine.advise(gs)
        val head = when (a.action) {
            Action.RAISE -> "RAISE ~" + money((((a.raisePotFraction ?: 0.5) * gs.pot) / 100).toLong() * 100)
            Action.CALL -> "CALL " + money(gs.toCall)
            Action.CHECK -> "CHECK"
            Action.FOLD -> "FOLD"
        }
        val tone = when (a.action) {
            Action.RAISE -> Tone.RAISE
            Action.FOLD -> Tone.FOLD
            else -> Tone.CHECK_CALL
        }
        val eq = if (a.exact) pct(a.equity) + " exact" else String.format(Locale.US, "%.0f%% ±%.1f", a.equity * 100, a.stdErr * 100)
        val need = if (gs.toCall > 0) " · need " + pct(a.potOdds) else ""
        val ev = (if (a.ev >= 0) "+" else "") + money(a.ev)
        val close = if (a.close) " · close call" else ""
        val heroBet = s.bets[Seat.HERO] ?: 0L
        val raiseTo = if (a.action == Action.RAISE)
            RaiseMath.raiseTo(gs.pot, heroBet + gs.toCall, gs.toCall, a.raisePotFraction ?: 0.5) else null
        val model = OverlayModel(head, "${a.handName} · win $eq$need · EV $ev · ${gs.opponents} opp$close", tone, a.equity,
            Play(a.action, raiseTo))
        lastKey = key
        lastModel = model
        return model
    }

    /** Which pre-select box to tick while other players act. Never suggests CALL ANY. */
    private fun premove(s: TableState): OverlayModel {
        val gs = Advisor.toGameState(s, premove = true) ?: return waiting()
        val key = "pre|" + listOf(gs.hero.toList(), gs.board.toList(), gs.opponents, gs.pot, gs.toCall, gs.aggression).joinToString("|")
        if (key == lastKey) lastModel?.let { return it }

        val a = engine.advise(gs)
        val head = when (a.action) {
            Action.FOLD -> "TICK FOLD"
            Action.CALL -> "TICK CALL " + money(gs.toCall)
            Action.CHECK -> "TICK CHECK"
            Action.RAISE -> "DON'T TICK · RAISE on your turn"
        }
        val tone = when (a.action) {
            Action.RAISE -> Tone.RAISE
            Action.FOLD -> Tone.FOLD
            else -> Tone.CHECK_CALL
        }
        val model = OverlayModel(head, "${a.handName} · win " + pct(a.equity) + " · if nobody raises", tone, a.equity)
        lastKey = key
        lastModel = model
        return model
    }

    private fun pct(x: Double) = String.format(Locale.US, "%.0f%%", x * 100)
    private fun money(v: Long) = String.format(Locale.US, "%,d", v)
}
