package poker.engine

/**
 * Evaluates the best 5-card hand from 5 to 7 cards.
 * Returns an Int score: higher is better, equal means a tie.
 * score = category * 13^5 + five rank "digits" (kickers) in base 13.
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
        val rankCount = IntArray(13)
        val suitCount = IntArray(4)
        val suitMask = IntArray(4)
        var all = 0
        for (c in cards) {
            val r = c / 4
            val s = c % 4
            rankCount[r]++
            suitCount[s]++
            suitMask[s] = suitMask[s] or (1 shl r)
            all = all or (1 shl r)
        }

        var flushSuit = -1
        for (s in 0..3) if (suitCount[s] >= 5) flushSuit = s

        if (flushSuit >= 0) {
            val sh = straightHigh(suitMask[flushSuit])
            if (sh >= 0) return enc(STRAIGHT_FLUSH, sh)
        }

        var quad = -1
        val trips = ArrayList<Int>(2)
        val pairs = ArrayList<Int>(3)
        for (r in 12 downTo 0) {
            when (rankCount[r]) {
                4 -> quad = r
                3 -> trips.add(r)
                2 -> pairs.add(r)
            }
        }

        if (quad >= 0) {
            val k = topRanks(all and bit(quad).inv(), 1)[0]
            return enc(QUADS, quad, k)
        }

        if (trips.isNotEmpty() && (trips.size >= 2 || pairs.isNotEmpty())) {
            val t = trips[0]
            val p = maxOf(trips.getOrElse(1) { -1 }, pairs.getOrElse(0) { -1 })
            return enc(FULL_HOUSE, t, p)
        }

        if (flushSuit >= 0) {
            val top = topRanks(suitMask[flushSuit], 5)
            return enc(FLUSH, top[0], top[1], top[2], top[3], top[4])
        }

        val sh = straightHigh(all)
        if (sh >= 0) return enc(STRAIGHT, sh)

        if (trips.isNotEmpty()) {
            val t = trips[0]
            val k = topRanks(all and bit(t).inv(), 2)
            return enc(TRIPS, t, k[0], k[1])
        }

        if (pairs.size >= 2) {
            val p1 = pairs[0]
            val p2 = pairs[1]
            val k = topRanks(all and bit(p1).inv() and bit(p2).inv(), 1)[0]
            return enc(TWO_PAIR, p1, p2, k)
        }

        if (pairs.size == 1) {
            val p = pairs[0]
            val k = topRanks(all and bit(p).inv(), 3)
            return enc(PAIR, p, k[0], k[1], k[2])
        }

        val top = topRanks(all, 5)
        return enc(HIGH_CARD, top[0], top[1], top[2], top[3], top[4])
    }

    private fun bit(rank: Int): Int = 1 shl rank

    /** Highest card of the best straight in the rank mask, or -1. The wheel (A-2-3-4-5) returns 3. */
    private fun straightHigh(mask: Int): Int {
        for (h in 12 downTo 4) {
            val run = 31 shl (h - 4)
            if ((mask and run) == run) return h
        }
        if ((mask and 0x100F) == 0x100F) return 3
        return -1
    }

    private fun topRanks(mask: Int, n: Int): IntArray {
        val out = IntArray(n)
        var i = 0
        var r = 12
        while (r >= 0 && i < n) {
            if ((mask and (1 shl r)) != 0) out[i++] = r
            r--
        }
        return out
    }

    private fun enc(category: Int, vararg ranks: Int): Int {
        var v = category
        for (i in 0 until 5) v = v * 13 + (if (i < ranks.size) ranks[i].coerceAtLeast(0) else 0)
        return v
    }
}
