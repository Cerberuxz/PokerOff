package poker.vision

/**
 * Reads amounts such as "$80,000", "20,000" or "174.9K" from white-on-dark text boxes.
 * Mirrors tools/vis_ref.py (text_comps / read_number); change both together.
 */
internal object NumberReader {
    const val MIN_MARGIN = 0.05

    class Comp(val x: Int, val y1: Int, val h: Int, val area: Int, val glyph: BooleanArray)
    class Parts(val digits: List<Comp>, val seps: List<Comp>)

    fun parts(f: Frame, box: IntArray): Parts {
        val sc = f.scale
        val x0 = (box[0] * sc).toInt().coerceIn(0, f.width)
        val y0 = (box[1] * sc).toInt().coerceIn(0, f.height)
        val x1 = (box[2] * sc).toInt().coerceIn(0, f.width)
        val y1 = (box[3] * sc).toInt().coerceIn(0, f.height)
        val w = x1 - x0
        val h = y1 - y0
        if (w <= 0 || h <= 0) return Parts(emptyList(), emptyList())

        var mx = 0
        for (y in y0 until y1) for (x in x0 until x1) {
            val m = f.minChannel(x, y)
            if (m > mx) mx = m
        }
        // adaptive threshold: text is dimmer under the raise slider's shadow
        val thr = maxOf(110, (0.8 * mx).toInt())
        val d = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) d[y * w + x] = f.minChannel(x0 + x, y0 + y) > thr

        val comps = ArrayList<Comp>()
        for (c in Glyphs.components(Bits(w, h, d))) {
            var minX = w; var maxX = -1; var minY = h; var maxY = -1
            for (p in c.idx) {
                val x = p % w
                val y = p / w
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
            val ch = maxY - minY + 1
            if (ch < 4 || c.area < 10) continue
            val bw = maxX - minX + 1
            val gb = BooleanArray(bw * ch)
            for (p in c.idx) gb[(p / w - minY) * bw + (p % w - minX)] = true
            comps.add(Comp(minX + x0, maxY + y0, ch, c.area, Glyphs.resize(Bits(bw, ch, gb))))
        }
        if (comps.isEmpty()) return Parts(emptyList(), emptyList())
        val maxH = comps.maxOf { it.h }
        val digits = comps.filter { it.h >= 0.6 * maxH && it.area >= 40 }.sortedBy { it.x }
        val seps = comps.filter { it.h < 0.6 * maxH }.sortedBy { it.x }
        return Parts(digits, seps)
    }

    /** Value, or null when there is no text or a glyph does not match any template. */
    fun read(f: Frame, box: IntArray, templates: List<Pair<Char, BooleanArray>>, minSim: Double = 0.72): Double? {
        val p = parts(f, box)
        if (p.digits.isEmpty()) return null
        val chars = StringBuilder()
        for (c in p.digits) {
            val per = HashMap<Char, Double>()
            for ((l, t) in templates) {
                val sim = Glyphs.similarity(c.glyph, t)
                if (sim > (per[l] ?: -1.0)) per[l] = sim
            }
            val ranked = per.entries.sortedByDescending { it.value }
            val best = ranked[0]
            val runnerUp = if (ranked.size > 1) ranked[1].value else 0.0
            // accept a clear winner even when the font size differs, but never a near-tie
            if (best.value < minSim || best.value - runnerUp < MIN_MARGIN) return null
            chars.append(best.key)
        }
        var txt = chars.toString().replace("$", "")
        var suffix = 1.0
        if (txt.isNotEmpty() && (txt.last() == 'K' || txt.last() == 'M')) {
            suffix = if (txt.last() == 'K') 1e3 else 1e6
            txt = txt.dropLast(1)
        }
        if (txt.isEmpty() || txt.any { it !in '0'..'9' }) return null

        val maxDh = p.digits.maxOf { it.h }
        val base = p.digits.filter { it.h >= 0.6 * maxDh }.maxOf { it.y1 }
        var pointAt = -1
        if (suffix != 1.0) {
            // a '.' sits on the baseline, a ',' hangs below it
            for (sp in p.seps) {
                if (sp.y1 <= base + 2) {
                    val before = p.digits.indices.count { i -> p.digits[i].x < sp.x && chars[i] != '$' }
                    // a real point sits between digits; a chip icon's edge left of the first digit is not one
                    if (before in 1 until txt.length) pointAt = before
                }
            }
        }
        if (pointAt >= 0) txt = txt.substring(0, pointAt) + "." + txt.substring(pointAt)
        return txt.toDouble() * suffix
    }

    fun digitCount(f: Frame, box: IntArray): Int = parts(f, box).digits.size
}
