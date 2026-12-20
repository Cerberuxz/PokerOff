package poker.vision

import poker.engine.GameState
import kotlin.math.max

/**
 * Turns a read table into the engine's input. Returns null whenever something needed is unknown
 * (unreadable card, pot or bet, not your turn); the overlay should then say so instead of guessing.
 * Advise from the frame where your buttons first appear: opening the raise slider hides one seat.
 */
object Advisor {
    fun toGameState(s: TableState): GameState? {
        if (!s.heroTurn) return null
        if (s.hero.any { it == null } || s.board.any { it == null }) return null
        val pot = s.pot ?: return null
        if (s.bets.values.any { it == null } || s.hiddenSeats.isNotEmpty()) return null

        val bets = s.bets.mapValues { it.value ?: 0L }
        val heroBet = bets[Seat.HERO] ?: 0L
        val highest = bets.values.fold(0L) { acc, v -> max(acc, v) }
        var toCall = max(0L, highest - heroBet)
        if (s.button == ButtonLabel.CHECK) toCall = 0L
        val opponents = s.activeSeats.count { it != Seat.HERO }
        if (opponents < 1) return null

        return GameState(
            hero = s.hero.map { it!! }.toIntArray(),
            board = s.board.map { it!! }.toIntArray(),
            opponents = opponents,
            pot = pot + bets.values.sum(),
            toCall = toCall
        )
    }
}
