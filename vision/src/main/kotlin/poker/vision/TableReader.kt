package poker.vision

import poker.engine.Cards

enum class ButtonLabel { CALL, CHECK }

/**
 * What was read from one frame. A null card means "could not read it reliably";
 * the app should ask the user rather than guess.
 */
data class TableState(
    val hero: List<Int?>,
    val board: List<Int?>,
    /** True only when FOLD / CALL-or-CHECK / RAISE are all active (it is your turn). */
    val heroTurn: Boolean,
    val button: ButtonLabel?
)

class TableReader(private val templates: Templates = Templates.load()) {

    companion object {
        const val RANK_MIN_SIM = 0.85
        const val SUIT_MIN_SIM = 0.65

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
        return TableState(hero, board, turn, if (turn) buttonLabel(f) else null)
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
