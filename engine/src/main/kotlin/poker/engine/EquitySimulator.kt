package poker.engine

import kotlin.random.Random

/**
 * Monte Carlo equity: your chance of winning (ties split) against N opponents
 * holding uniformly random hands, with the unknown board cards dealt randomly.
 * Cancellable via a time budget.
 */
class EquitySimulator(private val seed: Long? = null) {

    data class Result(
        val equity: Double,
        val win: Double,
        val tie: Double,
        val iterations: Int
    )

    fun run(
        hero: IntArray,
        board: IntArray,
        opponents: Int,
        iterations: Int = 20_000,
        timeBudgetMs: Long = Long.MAX_VALUE
    ): Result {
        require(hero.size == 2) { "Hero needs exactly 2 cards" }
        require(board.size in 0..5 && board.size != 1 && board.size != 2) { "Board must have 0, 3, 4 or 5 cards" }
        require(opponents in 1..9) { "Opponents must be 1..9" }
        val known = hero + board
        require(known.toSet().size == known.size) { "Duplicate cards" }

        val deck = (0 until 52).filter { it !in known }.toIntArray()
        val boardNeeded = 5 - board.size
        val need = boardNeeded + 2 * opponents
        val rnd = if (seed != null) Random(seed) else Random.Default

        val heroSeven = IntArray(7)
        heroSeven[0] = hero[0]
        heroSeven[1] = hero[1]
        for (i in board.indices) heroSeven[2 + i] = board[i]
        val oppSeven = IntArray(7)

        val deadline = if (timeBudgetMs == Long.MAX_VALUE) Long.MAX_VALUE
        else System.currentTimeMillis() + timeBudgetMs

        var wins = 0
        var equitySum = 0.0
        var tieIters = 0
        var done = 0

        while (done < iterations) {
            if (done % 256 == 0 && System.currentTimeMillis() > deadline) break

            // partial Fisher-Yates: first `need` entries are a random draw
            for (k in 0 until need) {
                val j = k + rnd.nextInt(deck.size - k)
                val tmp = deck[k]; deck[k] = deck[j]; deck[j] = tmp
            }
            for (k in 0 until boardNeeded) heroSeven[2 + board.size + k] = deck[k]
            val heroScore = HandEvaluator.evaluate(heroSeven)

            System.arraycopy(heroSeven, 2, oppSeven, 2, 5)
            var best = -1
            var equalCount = 0
            for (o in 0 until opponents) {
                oppSeven[0] = deck[boardNeeded + 2 * o]
                oppSeven[1] = deck[boardNeeded + 2 * o + 1]
                val s = HandEvaluator.evaluate(oppSeven)
                if (s > best) { best = s; equalCount = 1 } else if (s == best) equalCount++
            }

            when {
                heroScore > best -> { wins++; equitySum += 1.0 }
                heroScore == best -> { tieIters++; equitySum += 1.0 / (equalCount + 1) }
            }
            done++
        }

        if (done == 0) return Result(0.0, 0.0, 0.0, 0)
        return Result(equitySum / done, wins.toDouble() / done, tieIters.toDouble() / done, done)
    }
}
