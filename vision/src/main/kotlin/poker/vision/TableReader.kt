package poker.vision

import poker.engine.Cards

enum class ButtonLabel { CALL, CHECK }

enum class Seat { TL, TR, L, R, BL, HERO }

/**
 * What was read from one frame. A null card means "could not read it reliably";
 * the app should ask the user rather than guess.
 */
data class TableState(
    val hero: List<Int?>,
    val board: List<Int?>,
    /** True only when FOLD / CALL-or-CHECK / RAISE are all active (it is your turn). */
    val heroTurn: Boolean,
    val button: ButtonLabel?,
    /** Chips in the middle from earlier betting rounds (the label at the top of the table). Null = unreadable. */
    val pot: Long? = null,
    /** Bet in front of each seat this round: 0 = none, null = unreadable or hidden. */
    val bets: Map<Seat, Long?> = emptyMap(),
    /** Opponent seats that are still in the hand (stack label lit). Hero is never listed. */
    val activeSeats: Set<Seat> = emptySet(),
    /** True when the raise slider is open: it hides the right-hand seat, so that seat is unknown. */
    val sliderOpen: Boolean = false,
    val hiddenSeats: Set<Seat> = emptySet(),
    /** False once you have folded: your own stack label goes dim. */
    val heroIn: Boolean = true
)

class TableReader(private val templates: Templates = Templates.load()) {

    companion object {
        const val RANK_MIN_SIM = 0.85
        const val SUIT_MIN_SIM = 0.65
        const val MIN_BET_COMPS = 3

        /** Pixel positions (2400x1080 reference) of the FOLD, middle and RAISE button centres. */
        const val PROBE_Y = 1000
        val PROBE_X = intArrayOf(1260, 1610, 1960)

        /**
         * Cheap "is it my turn" check on three packed ARGB pixels, so the app can skip full frames while waiting.
         * Same colour rule as [heroTurn].
         */
        fun buttonsLit(fold: Int, mid: Int, raise: Int): Boolean {
            fun r(p: Int) = (p shr 16) and 255
            fun g(p: Int) = (p shr 8) and 255
            fun b(p: Int) = p and 255
            return r(fold) > 50 && g(fold) < 40 && b(fold) < 40 &&
                b(mid) > 50 && r(mid) < 40 && g(mid) < 40 &&
                g(raise) > 50 && r(raise) < 40 && b(raise) < 40
        }

        // text boxes in the 2400x1080 reference frame: x0, y0, x1, y1
        private val POT_BOX = intArrayOf(1138, 368, 1315, 406)
        private val BET_BOXES = linkedMapOf(
            Seat.TL to intArrayOf(645, 385, 780, 420),
            Seat.TR to intArrayOf(1660, 385, 1790, 420),
            Seat.L to intArrayOf(455, 508, 580, 545),
            Seat.R to intArrayOf(1858, 508, 1985, 545),
            Seat.BL to intArrayOf(575, 623, 705, 660),
            Seat.HERO to intArrayOf(1155, 597, 1285, 633)
        )
        // centre of each opponent's yellow stack label
        private val SEAT_LABELS = linkedMapOf(
            Seat.TL to intArrayOf(550, 343),
            Seat.TR to intArrayOf(1847, 343),
            Seat.L to intArrayOf(215, 646),
            Seat.R to intArrayOf(2160, 646),
            Seat.BL to intArrayOf(480, 916)
        )

        // big value shown at the top of the open raise slider ("30,000", "330.7K")
        private val SLIDER_VALUE_BOX = intArrayOf(1960, 112, 2135, 172)
        // your own yellow stack label ("$1M", "$990K")
        private val STACK_BOX = intArrayOf(1145, 921, 1285, 966)

        // origin x, y, tilt degrees, card scale (reference 2400x1080 frame)
        private val HERO_L = doubleArrayOf(1246.0, 800.0, -16.0, 1.5)
        private val HERO_R = doubleArrayOf(1368.0, 762.0, 14.0, 1.4)
    }

    fun read(f: Frame): TableState {
        val hero = listOf(readCard(f, HERO_L[0], HERO_L[1], HERO_L[2], HERO_L[3]),
            readCard(f, HERO_R[0], HERO_R[1], HERO_R[2], HERO_R[3]))
        val n = boardCount(f)
        val board = (0 until n).map { i ->
            val ox = 1200.0 + 111.0 * (i - (n - 1) / 2.0) - 49.0
            readCard(f, ox, 440.0, 0.0, 1.0)
        }
        val turn = heroTurn(f)
        val slider = turn && sliderOpen(f)
        val hidden = if (slider) setOf(Seat.R) else emptySet()
        val bets = LinkedHashMap<Seat, Long?>()
        for ((seat, box) in BET_BOXES) {
            bets[seat] = if (seat in hidden) null else readBet(f, box)
        }
        val active = SEAT_LABELS.filter { (seat, _) -> seat !in hidden }
            .filter { (_, c) -> seatActive(f, c[0], c[1]) }.keys
        return TableState(
            hero, board, turn, if (turn) buttonLabel(f) else null,
            pot = NumberReader.read(f, POT_BOX, templates.digits)?.toLong(),
            bets = bets, activeSeats = active.toSet(), sliderOpen = slider, hiddenSeats = hidden,
            heroIn = seatActive(f, 1200, 943)
        )
    }

    /** Value of the open raise slider (the number at its top), or null when unreadable / slider closed. */
    fun sliderValue(f: Frame): Long? = NumberReader.read(f, SLIDER_VALUE_BOX, templates.digits)?.toLong()

    /**
     * Vertical centre (2400x1080 reference pixels) of the orange raise-slider knob, or null when it is not visible.
     * The knob moves linearly with the amount: bottom = minimum raise, top = all in.
     */
    fun sliderKnobY(f: Frame): Double? {
        val sc = f.scale
        val x0 = (2010 * sc).toInt().coerceAtLeast(0)
        val x1 = (2095 * sc).toInt().coerceAtMost(f.width)
        val y0 = (100 * sc).toInt().coerceAtLeast(0)
        val y1 = (1000 * sc).toInt().coerceAtMost(f.height)
        var minY = Int.MAX_VALUE
        var maxY = -1
        var n = 0
        for (y in y0 until y1) for (x in x0 until x1) {
            val r = f.red(x, y)
            val g = f.green(x, y)
            val b = f.blue(x, y)
            if (r > 200 && g in 110..200 && b < 80) {
                n++
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        if (n < 2000 * sc * sc) return null
        return (minY + maxY) / 2.0 / sc
    }

    /**
     * Your own stack (rounded the way the game shows it, e.g. "$990K"), or null when unreadable.
     * The label is yellow, so it is first turned into white-on-black for [NumberReader].
     */
    fun heroStack(f: Frame): Long? {
        val sc = f.scale
        val x0 = (STACK_BOX[0] * sc).toInt().coerceIn(0, f.width)
        val x1 = (STACK_BOX[2] * sc).toInt().coerceIn(0, f.width)
        val y0 = (STACK_BOX[1] * sc).toInt().coerceIn(0, f.height)
        val y1 = (STACK_BOX[3] * sc).toInt().coerceIn(0, f.height)
        if (x1 <= x0 || y1 <= y0) return null
        val out = IntArray(f.width * f.height)
        for (y in y0 until y1) for (x in x0 until x1) {
            val r = f.red(x, y)
            val g = f.green(x, y)
            val b = f.blue(x, y)
            val yellow = r > 130 && g > 130 && b < 0.45 * r && kotlin.math.abs(r - g) < 45
            out[y * f.width + x] = if (yellow) -1 else (0xFF shl 24)
        }
        return NumberReader.read(Frame(f.width, f.height, out), STACK_BOX, templates.digits)?.toLong()
    }

    /** 0 = no pill in the box, null = pill present but unreadable. */
    private fun readBet(f: Frame, box: IntArray): Long? {
        if (NumberReader.digitCount(f, box) < MIN_BET_COMPS) return 0L
        return NumberReader.read(f, box, templates.digits)?.toLong()
    }

    /** An opponent's yellow stack label is lit while they are in the hand (dim or absent after folding). */
    private fun seatActive(f: Frame, cx: Int, cy: Int): Boolean {
        val sc = f.scale
        val x0 = ((cx - 70) * sc).toInt().coerceAtLeast(0)
        val x1 = ((cx + 70) * sc).toInt().coerceAtMost(f.width)
        val y0 = ((cy - 16) * sc).toInt().coerceAtLeast(0)
        val y1 = ((cy + 16) * sc).toInt().coerceAtMost(f.height)
        var n = 0
        for (y in y0 until y1) for (x in x0 until x1) {
            val r = f.red(x, y)
            val g = f.green(x, y)
            val b = f.blue(x, y)
            if (r > 130 && g > 130 && b < 0.45 * r && kotlin.math.abs(r - g) < 45) n++
        }
        return n >= 60
    }

    /** The green button reads CONFIRM (wide) instead of RAISE while the raise slider is open. */
    fun sliderOpen(f: Frame): Boolean {
        val sc = f.scale
        val y0 = (1000 * sc).toInt()
        val y1 = (1050 * sc).toInt().coerceAtMost(f.height)
        val x0 = (1930 * sc).toInt()
        val x1 = (2250 * sc).toInt().coerceAtMost(f.width)
        var minX = Int.MAX_VALUE
        var maxX = -1
        for (y in y0 until y1) for (x in x0 until x1) {
            if (f.minChannel(x, y) > 200) {
                if (x < minX) minX = x
                if (x > maxX) maxX = x
            }
        }
        return maxX >= 0 && (maxX - minX) / sc > 135.0
    }

    fun readCard(f: Frame, ox: Double, oy: Double, th: Double, k: Double): Int? {
        val rank = readRank(f, ox, oy, th, k) ?: return null
        val suit = readSuit(f, ox, oy, th, k) ?: return null
        return Cards.RANKS.indexOf(rank) * 4 + Cards.SUITS.indexOf(suit)
    }

    private fun readRank(f: Frame, ox: Double, oy: Double, th: Double, k: Double): Char? {
        val g = Glyphs.rankGlyph(f, ox, oy, th, k) ?: return null
        var best = -1.0
        var label = '?'
        for ((l, t) in templates.ranks) {
            val s = Glyphs.similarity(g, t)
            if (s > best) { best = s; label = l }
        }
        return if (best >= RANK_MIN_SIM) label else null
    }

    private fun readSuit(f: Frame, ox: Double, oy: Double, th: Double, k: Double): Char? {
        val pip = Glyphs.pipGlyph(f, ox, oy, th, k) ?: return null
        val allowed = if (pip.red) "hd" else "cs"
        var best = -1.0
        var label = '?'
        for ((l, t) in templates.suits) {
            if (l !in allowed) continue
            val s = Glyphs.similarity(pip.glyph, t)
            if (s > best) { best = s; label = l }
        }
        return if (best >= SUIT_MIN_SIM) label else null
    }

    /** 0, 3, 4 or 5 community cards, by checking which card slots are white at the bottom edge. */
    fun boardCount(f: Frame): Int {
        val sc = f.scale
        val y = (573 * sc).toInt()
        if (y >= f.height) return 0
        for (n in 5 downTo 3) {
            var all = true
            for (i in 0 until n) {
                val cx = (1200.0 + 111.0 * (i - (n - 1) / 2.0)).toInt()
                val x0 = ((cx - 30) * sc).toInt().coerceAtLeast(0)
                val x1 = ((cx + 30) * sc).toInt().coerceAtMost(f.width)
                var white = 0
                for (x in x0 until x1) if (f.minChannel(x, y) > 215) white++
                if (x1 <= x0 || white.toDouble() / (x1 - x0) <= 0.9) { all = false; break }
            }
            if (all) return n
        }
        return 0
    }

    fun heroTurn(f: Frame): Boolean {
        val sc = f.scale
        val y = (1000 * sc).toInt()
        if (y >= f.height) return false
        val fx = (1260 * sc).toInt()
        val mx = (1610 * sc).toInt()
        val rx = (1960 * sc).toInt()
        val fold = f.red(fx, y) > 50 && f.green(fx, y) < 40 && f.blue(fx, y) < 40
        val mid = f.blue(mx, y) > 50 && f.red(mx, y) < 40 && f.green(mx, y) < 40
        val raise = f.green(rx, y) > 50 && f.red(rx, y) < 40 && f.blue(rx, y) < 40
        return fold && mid && raise
    }

    /** CHECK's label is wider than CALL's (about 120 px vs 89 px at 2400 wide). */
    fun buttonLabel(f: Frame): ButtonLabel? {
        val sc = f.scale
        val y0 = (1000 * sc).toInt()
        val y1 = (1050 * sc).toInt().coerceAtMost(f.height)
        val x0 = (1580 * sc).toInt()
        val x1 = (1900 * sc).toInt().coerceAtMost(f.width)
        var minX = Int.MAX_VALUE
        var maxX = -1
        for (y in y0 until y1) for (x in x0 until x1) {
            if (f.minChannel(x, y) > 200) {
                if (x < minX) minX = x
                if (x > maxX) maxX = x
            }
        }
        if (maxX < 0) return null
        val width = (maxX - minX) / sc
        return if (width > 105.0) ButtonLabel.CHECK else ButtonLabel.CALL
    }
}
