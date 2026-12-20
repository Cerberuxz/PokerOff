package poker.engine

/**
 * Cards are Ints 0..51: id = rank * 4 + suit.
 * rank 0..12 = 2..A, suit 0..3 = c, d, h, s.
 */
object Cards {
    const val RANKS = "23456789TJQKA"
    const val SUITS = "cdhs"

    fun parse(text: String): Int {
        val t = text.trim().replace("10", "T")
        require(t.length == 2) { "Bad card: '$text'" }
        val r = RANKS.indexOf(t[0].uppercaseChar())
        val s = SUITS.indexOf(t[1].lowercaseChar())
        require(r >= 0 && s >= 0) { "Bad card: '$text'" }
        return r * 4 + s
    }

    fun parseAll(text: String): IntArray =
        if (text.isBlank()) IntArray(0)
        else text.trim().split(Regex("\\s+")).map { parse(it) }.toIntArray()

    fun name(card: Int): String = "${RANKS[card / 4]}${SUITS[card % 4]}"
}
