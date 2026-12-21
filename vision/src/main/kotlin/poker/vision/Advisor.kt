package poker.vision

import poker.engine.GameState
import kotlin.math.max

/**
 * Turns a read table into the engine's input. Returns null whenever something needed is unknown
 * (unreadable card, pot or bet, not your turn); the overlay should then say so instead of guessing.
 * Advise from the frame where your buttons first appear: opening the raise slider hides one seat.
 */
object Advisor {
    fun toGameState(s: TableState, premove: Boolean = false): GameState? {
        if (!s.heroTurn && !premove) return null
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

        // Preflop the blinds are not a raise: require 3x the smallest bet. After the flop, compare with the pot.
        val total = pot + bets.values.sum()
        val smallest = bets.values.filter { it > 0 }.minOrNull() ?: 0L
        val ratio = if (toCall > 0 && total > toCall) toCall.toDouble() / (total - toCall) else 0.0
        val aggression = when {
            toCall == 0L -> 1
            s.board.isEmpty() -> if (highest < 3 * smallest) 1 else if (highest < 10 * smallest) 2 else 3
            ratio >= 0.75 -> 3
            ratio >= 0.33 -> 2
            else -> 1
        }

        return GameState(
            hero = s.hero.map { it!! }.toIntArray(),
            board = s.board.map { it!! }.toIntArray(),
            opponents = opponents,
            pot = total,
            toCall = toCall,
            aggression = aggression
        )
    }
}
