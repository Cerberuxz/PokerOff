package poker.vision

import java.util.Locale
import poker.engine.Action
import poker.engine.DecisionConfig
import poker.engine.DecisionEngine

enum class Tone { WAIT, FOLD, CHECK_CALL, RAISE, ERROR }

/** What the overlay should show. */
data class OverlayModel(val headline: String, val detail: String, val tone: Tone)

/**
 * Pure logic between the table reader and the overlay (no Android code, unit-tested on the JVM).
 * Re-runs the simulation only when the situation changes.
 */
class AdvicePresenter(
    private val engine: DecisionEngine = DecisionEngine(DecisionConfig(timeBudgetMs = 600))
) {
    private var lastKey: String? = null
    private var lastModel: OverlayModel? = null

    /** Returns null to mean "leave the overlay as it is" (the raise slider is open). */
    fun present(s: TableState): OverlayModel? {
        if (!s.heroTurn) {
            lastKey = null
            return OverlayModel("Waiting for your turn", "", Tone.WAIT)
        }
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

        val key = listOf(gs.hero.toList(), gs.board.toList(), gs.opponents, gs.pot, gs.toCall).joinToString("|")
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
        val need = if (gs.toCall > 0) " · need " + pct(a.potOdds) else ""
        val model = OverlayModel(head, "${a.handName} · equity ${pct(a.equity)}$need · ${gs.opponents} opp", tone)
        lastKey = key
        lastModel = model
        return model
    }

    private fun pct(x: Double) = String.format(Locale.US, "%.0f%%", x * 100)
    private fun money(v: Long) = String.format(Locale.US, "%,d", v)
}
