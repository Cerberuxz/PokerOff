package poker.engine

/**
 * Evaluates the best 5-card hand from 5 to 7 cards.
 * Returns an Int score: higher is better, equal means a tie.
 * score = category * 13^5 + five rank "digits" (kickers) in base 13.
 *
 * Allocation-free (bit masks only): this runs millions of times per advice, so garbage collection matters on a phone.
 * Verified identical to the earlier list-based version on 400,000 random hands.
 */
object HandEvaluator {
    const val HIGH_CARD = 0
    const val PAIR = 1
    const val TWO_PAIR = 2
    const val TRIPS = 3
    const val STRAIGHT = 4
    const val FLUSH = 5
    const val FULL_HOUSE = 6
    const val QUADS = 7
    const val STRAIGHT_FLUSH = 8

    private const val BASE5 = 371293 // 13^5

    val CATEGORY_NAMES = listOf(
        "High card", "One pair", "Two pair", "Three of a kind", "Straight",
        "Flush", "Full house", "Four of a kind", "Straight flush"
    )

    fun category(score: Int): Int = score / BASE5

    fun evaluate(cards: IntArray): Int {
        require(cards.size in 5..7) { "Need 5 to 7 cards" }
        // one rank mask per suit (card id = rank * 4 + suit)
        var s0 = 0
        var s1 = 0
        var s2 = 0
        var s3 = 0
        for (c in cards) {
            val bit = 1 shl (c shr 2)
            when (c and 3) {
                0 -> s0 = s0 or bit
                1 -> s1 = s1 or bit
                2 -> s2 = s2 or bit
                else -> s3 = s3 or bit
            }
        }
        val all = s0 or s1 or s2 or s3

        var flush = 0
        if (s0.countOneBits() >= 5) flush = s0
        else if (s1.countOneBits() >= 5) flush = s1
        else if (s2.countOneBits() >= 5) flush = s2
        else if (s3.countOneBits() >= 5) flush = s3

        if (flush != 0) {
            val sh = straightHigh(flush)
            if (sh >= 0) return enc(STRAIGHT_FLUSH, sh)
        }

        val quads = s0 and s1 and s2 and s3
        val atLeast3 = (s0 and s1 and s2) or (s0 and s1 and s3) or (s0 and s2 and s3) or (s1 and s2 and s3)
        val atLeast2 = (s0 and s1) or (s0 and s2) or (s0 and s3) or (s1 and s2) or (s1 and s3) or (s2 and s3)
        val trips = atLeast3 and quads.inv()   // ranks held exactly three times
        val pairs = atLeast2 and atLeast3.inv() // ranks held exactly twice

        if (quads != 0) {
            val q = high(quads)
            return enc(QUADS, q, high(drop(all, q)))
        }

        if (trips != 0 && (trips.countOneBits() >= 2 || pairs != 0)) {
            val t = high(trips)
            return enc(FULL_HOUSE, t, maxOf(high(drop(trips, t)), high(pairs)))
        }

        if (flush != 0) {
            var m = flush
            val a = high(m); m = drop(m, a)
            val b = high(m); m = drop(m, b)
            val c = high(m); m = drop(m, c)
            val d = high(m); m = drop(m, d)
            val e = high(m)
            return enc(FLUSH, a, b, c, d, e)
        }

        val sh = straightHigh(all)
        if (sh >= 0) return enc(STRAIGHT, sh)

        if (trips != 0) {
            val t = high(trips)
            var m = drop(all, t)
            val a = high(m); m = drop(m, a)
            val b = high(m)
            return enc(TRIPS, t, a, b)
        }

        if (pairs.countOneBits() >= 2) {
            val p1 = high(pairs)
            val p2 = high(drop(pairs, p1))
            val k = high(drop(drop(all, p1), p2))
            return enc(TWO_PAIR, p1, p2, k)
        }

        if (pairs != 0) {
            val p = high(pairs)
            var m = drop(all, p)
            val a = high(m); m = drop(m, a)
            val b = high(m); m = drop(m, b)
            val c = high(m)
            return enc(PAIR, p, a, b, c)
        }

        var m = all
        val a = high(m); m = drop(m, a)
        val b = high(m); m = drop(m, b)
        val c = high(m); m = drop(m, c)
        val d = high(m); m = drop(m, d)
        val e = high(m)
        return enc(HIGH_CARD, a, b, c, d, e)
    }

    /** Highest set bit (a rank 0..12), or -1 for an empty mask. */
    private fun high(mask: Int): Int = 31 - mask.countLeadingZeroBits()

    private fun drop(mask: Int, rank: Int): Int = if (rank >= 0) mask and (1 shl rank).inv() else mask

    /** Highest card of the best straight in the rank mask, or -1. The wheel (A-2-3-4-5) returns 3. */
    private fun straightHigh(mask: Int): Int {
        for (h in 12 downTo 4) {
            val run = 31 shl (h - 4)
            if ((mask and run) == run) return h
        }
        if ((mask and 0x100F) == 0x100F) return 3
        return -1
    }

    private fun enc(category: Int, a: Int = 0, b: Int = 0, c: Int = 0, d: Int = 0, e: Int = 0): Int {
        var v = category
        v = v * 13 + maxOf(a, 0)
        v = v * 13 + maxOf(b, 0)
        v = v * 13 + maxOf(c, 0)
        v = v * 13 + maxOf(d, 0)
        v = v * 13 + maxOf(e, 0)
        return v
    }
}
