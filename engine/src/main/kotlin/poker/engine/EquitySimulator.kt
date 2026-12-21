package poker.engine

import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Your equity (chance to win, ties split) against N opponents holding uniformly random hands.
 *  - [run]: Monte Carlo with a standard error, an optional sequential stopping rule and a time budget.
 *  - [exactHeadsUp]: full enumeration against one opponent on the flop, turn or river (no sampling error).
 */
class EquitySimulator(private val seed: Long? = null) {

    data class Result(
        val equity: Double,
        val win: Double,
        val tie: Double,
        val iterations: Int,
        /** Standard error of [equity]; 0 when [exact]. */
        val stdErr: Double = 0.0,
        val exact: Boolean = false
    )

    companion object {
        /** Do not test the stopping rule before this many samples (the standard error is unreliable on tiny samples). */
        const val MIN_SAMPLES_BEFORE_STOP = 768
        private const val BATCH = 256
    }

    /**
     * @param stopWhen called every batch with (equity, stdErr); return true when the decision is already clear.
     */
    fun run(
        hero: IntArray,
        board: IntArray,
        opponents: Int,
        iterations: Int = 20_000,
        timeBudgetMs: Long = Long.MAX_VALUE,
        stopWhen: ((Double, Double) -> Boolean)? = null,
        /** The bettor holds the strongest of this many random hands (1 = any two cards). */
        tight: Int = 1
    ): Result {
        require(hero.size == 2) { "Hero needs exactly 2 cards" }
        require(board.size in 0..5 && board.size != 1 && board.size != 2) { "Board must have 0, 3, 4 or 5 cards" }
        require(opponents in 1..9) { "Opponents must be 1..9" }
        val known = hero + board
        require(known.toSet().size == known.size) { "Duplicate cards" }

        val deck = (0 until 52).filter { it !in known }.toIntArray()
        val boardNeeded = 5 - board.size
        val need = boardNeeded + 2 * opponents
        val draw = need + 2 * (tight - 1)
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
        var squareSum = 0.0
        var tieIters = 0
        var done = 0

        while (done < iterations) {
            if (done % BATCH == 0) {
                if (System.currentTimeMillis() > deadline) break
                if (stopWhen != null && done >= MIN_SAMPLES_BEFORE_STOP) {
                    val mean = equitySum / done
                    val variance = maxOf(0.0, squareSum / done - mean * mean)
                    if (stopWhen(mean, sqrt(variance / done))) break
                }
            }

            // partial Fisher-Yates: first `need` entries are a random draw
            for (k in 0 until draw) {
                val j = k + rnd.nextInt(deck.size - k)
                val tmp = deck[k]; deck[k] = deck[j]; deck[j] = tmp
            }
            // Move the strongest candidate (judged only on cards visible now) to the first opponent.
            for (c in 1 until tight) {
                val at = need + 2 * (c - 1)
                if (strength(deck[at], deck[at + 1], board) > strength(deck[boardNeeded], deck[boardNeeded + 1], board)) {
                    for (i in 0..1) {
                        val t = deck[at + i]; deck[at + i] = deck[boardNeeded + i]; deck[boardNeeded + i] = t
                    }
                }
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

            var x = 0.0
            when {
                heroScore > best -> { wins++; x = 1.0 }
                heroScore == best -> { tieIters++; x = 1.0 / (equalCount + 1) }
            }
            equitySum += x
            squareSum += x * x
            done++
        }

        if (done == 0) return Result(0.0, 0.0, 0.0, 0)
        val mean = equitySum / done
        val variance = maxOf(0.0, squareSum / done - mean * mean)
        return Result(mean, wins.toDouble() / done, tieIters.toDouble() / done, done, sqrt(variance / done))
    }

    private fun strength(a: Int, b: Int, board: IntArray): Int {
        if (board.isNotEmpty()) return HandEvaluator.evaluate(intArrayOf(a, b) + board)
        // Preflop: pairs first, then high cards, with a bonus for suited and connected cards.
        val hi = maxOf(a / 4, b / 4)
        val lo = minOf(a / 4, b / 4)
        if (hi == lo) return 30 + 3 * hi
        return 2 * hi + lo + (if (a % 4 == b % 4) 4 else 0) + (if (hi - lo <= 2) 2 else 0)
    }

    /** Exact equity against ONE random opponent hand, by enumerating every opponent hand and board completion. */
    fun exactHeadsUp(hero: IntArray, board: IntArray): Result {
        require(hero.size == 2) { "Hero needs exactly 2 cards" }
        require(board.size in 3..5) { "Exact mode needs a flop, turn or river" }
        val known = hero + board
        require(known.toSet().size == known.size) { "Duplicate cards" }

        val rem = (0 until 52).filter { it !in known }.toIntArray()
        val full = IntArray(7)
        full[0] = hero[0]
        full[1] = hero[1]
        for (i in board.indices) full[2 + i] = board[i]
        val opp = IntArray(7)
        val acc = LongArray(3) // wins, ties, total

        when (5 - board.size) {
            0 -> {
                System.arraycopy(full, 2, opp, 2, 5)
                tally(rem, -1, -1, HandEvaluator.evaluate(full), opp, acc)
            }
            1 -> for (r in rem) {
                full[6] = r
                System.arraycopy(full, 2, opp, 2, 5)
                tally(rem, r, -1, HandEvaluator.evaluate(full), opp, acc)
            }
            else -> for (i in rem.indices) for (j in i + 1 until rem.size) {
                full[5] = rem[i]
                full[6] = rem[j]
                System.arraycopy(full, 2, opp, 2, 5)
                tally(rem, rem[i], rem[j], HandEvaluator.evaluate(full), opp, acc)
            }
        }
        val total = acc[2].toDouble()
        return Result(
            equity = (acc[0] + 0.5 * acc[1]) / total,
            win = acc[0] / total,
            tie = acc[1] / total,
            iterations = minOf(acc[2], Int.MAX_VALUE.toLong()).toInt(),
            stdErr = 0.0,
            exact = true
        )
    }

    private fun tally(rem: IntArray, ex1: Int, ex2: Int, heroScore: Int, opp: IntArray, acc: LongArray) {
        for (i in rem.indices) {
            val a = rem[i]
            if (a == ex1 || a == ex2) continue
            opp[0] = a
            for (j in i + 1 until rem.size) {
                val b = rem[j]
                if (b == ex1 || b == ex2) continue
                opp[1] = b
                val s = HandEvaluator.evaluate(opp)
                acc[2]++
                if (heroScore > s) acc[0]++ else if (heroScore == s) acc[1]++
            }
        }
    }
}
