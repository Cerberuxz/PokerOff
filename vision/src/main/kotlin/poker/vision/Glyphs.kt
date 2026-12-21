package poker.vision

import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** A captured screen frame (ARGB pixels). On Android fill it from Bitmap.getPixels. */
class Frame(val width: Int, val height: Int, val argb: IntArray) {
    init { require(argb.size == width * height) { "pixel array size mismatch" } }

    /** All geometry is defined at 2400 px wide; other widths are scaled uniformly. */
    val scale: Double get() = width / REF_WIDTH

    fun red(x: Int, y: Int): Int = (argb[y * width + x] shr 16) and 255
    fun green(x: Int, y: Int): Int = (argb[y * width + x] shr 8) and 255
    fun blue(x: Int, y: Int): Int = argb[y * width + x] and 255
    fun minChannel(x: Int, y: Int): Int = minOf(red(x, y), green(x, y), blue(x, y))

    companion object { const val REF_WIDTH = 2400.0 }
}

internal class Bits(val w: Int, val h: Int, val d: BooleanArray)

internal class Comp(val top: Int, val area: Int, val idx: IntArray)

/**
 * Glyph extraction. Mirrors tools/vis_ref.py exactly; change both together.
 * Card-local coordinates: u to the right, v downward, in board-card pixels.
 */
internal object Glyphs {
    const val GW = 16
    const val GH = 24
    const val INK_MAX = 150
    const val MIN_AREA = 20
    const val PIP_H = 34

    val RANK_BOX = intArrayOf(2, 56, 2, 40)   // u0, u1, v0, v1
    val PIP_BOX = intArrayOf(4, 44, 43, 80)

    fun extract(f: Frame, ox: Double, oy: Double, thetaDeg: Double, box: IntArray, k: Double): Bits {
        val u0 = box[0]; val u1 = box[1]; val v0 = box[2]; val v1 = box[3]
        val w = u1 - u0
        val h = v1 - v0
        val d = BooleanArray(w * h)
        val t = Math.toRadians(thetaDeg)
        val c = cos(t)
        val s = sin(t)
        val sc = f.scale
        for (v in v0 until v1) {
            for (u in u0 until u1) {
                val x = ((ox + k * (u * c - v * s)) * sc).roundToInt()
                val y = ((oy + k * (u * s + v * c)) * sc).roundToInt()
                // blue < INK_MAX keeps black and red ink but ignores the game's cyan glow around pairs
                if (x >= 0 && x < f.width && y >= 0 && y < f.height && f.minChannel(x, y) < INK_MAX && f.blue(x, y) < INK_MAX) {
                    d[(v - v0) * w + (u - u0)] = true
                }
            }
        }
        return Bits(w, h, d)
    }

    fun components(b: Bits): List<Comp> {
        val seen = BooleanArray(b.d.size)
        val stack = IntArray(b.d.size)
        val dx = intArrayOf(1, -1, 0, 0)
        val dy = intArrayOf(0, 0, 1, -1)
        val out = ArrayList<Comp>()
        for (start in b.d.indices) {
            if (!b.d[start] || seen[start]) continue
            var sp = 0
            stack[sp++] = start
            seen[start] = true
            val pts = ArrayList<Int>()
            var top = b.h
            while (sp > 0) {
                val p = stack[--sp]
                pts.add(p)
                val x = p % b.w
                val y = p / b.w
                if (y < top) top = y
                for (q in 0..3) {
                    val xx = x + dx[q]
                    val yy = y + dy[q]
                    if (xx < 0 || yy < 0 || xx >= b.w || yy >= b.h) continue
                    val np = yy * b.w + xx
                    if (b.d[np] && !seen[np]) {
                        seen[np] = true
                        stack[sp++] = np
                    }
                }
            }
            out.add(Comp(top, pts.size, pts.toIntArray()))
        }
        return out
    }

    /** Drops tiny specks (e.g. the tip of a neighbouring suit symbol). */
    fun clean(b: Bits, minArea: Int = MIN_AREA): Bits {
        val d = BooleanArray(b.d.size)
        for (c in components(b)) if (c.area >= minArea) for (p in c.idx) d[p] = true
        return Bits(b.w, b.h, d)
    }

    fun tight(b: Bits): Bits? {
        var minX = b.w; var maxX = -1; var minY = b.h; var maxY = -1
        for (y in 0 until b.h) for (x in 0 until b.w) {
            if (b.d[y * b.w + x]) {
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        if (maxX < 0) return null
        val w = maxX - minX + 1
        val h = maxY - minY + 1
        val d = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) d[y * w + x] = b.d[(minY + y) * b.w + (minX + x)]
        return Bits(w, h, d)
    }

    fun resize(b: Bits): BooleanArray {
        val out = BooleanArray(GW * GH)
        for (j in 0 until GH) {
            val y0 = j * b.h / GH
            val y1 = maxOf(y0 + 1, (j + 1) * b.h / GH)
            for (i in 0 until GW) {
                val x0 = i * b.w / GW
                val x1 = maxOf(x0 + 1, (i + 1) * b.w / GW)
                var sum = 0
                var size = 0
                for (y in y0 until y1) for (x in x0 until x1) {
                    size++
                    if (b.d[y * b.w + x]) sum++
                }
                out[j * GW + i] = sum * 2 >= size
            }
        }
        return out
    }

    fun rankGlyph(f: Frame, ox: Double, oy: Double, th: Double, k: Double): BooleanArray? {
        val t = tight(clean(extract(f, ox, oy, th, RANK_BOX, k))) ?: return null
        return resize(t)
    }

    class Pip(val glyph: BooleanArray, val red: Boolean)

    fun pipGlyph(f: Frame, ox: Double, oy: Double, th: Double, k: Double): Pip? {
        val bm = extract(f, ox, oy, th, PIP_BOX, k)
        val comps = components(bm).sortedBy { it.top }
        val big = comps.filter { it.area >= 60 }
        if (big.isEmpty()) return null
        val ftop = big[0].top
        var fx0 = Int.MAX_VALUE
        var fx1 = -1
        for (p in big[0].idx) {
            val x = p % bm.w
            if (x < fx0) fx0 = x
            if (x > fx1) fx1 = x
        }
        val m = BooleanArray(bm.d.size)
        for (c in comps) {
            if (c.area < 20 || c.top >= ftop + PIP_H) continue
            var cx0 = Int.MAX_VALUE
            var cx1 = -1
            for (p in c.idx) {
                val x = p % bm.w
                if (x < cx0) cx0 = x
                if (x > cx1) cx1 = x
            }
            // must overlap the pip's own columns (ignores a face card's portrait edge)
            if (cx1 >= fx0 && cx0 <= fx1) for (p in c.idx) m[p] = true
        }
        for (y in (ftop + PIP_H) until bm.h) for (x in 0 until bm.w) m[y * bm.w + x] = false

        val t = Math.toRadians(th)
        val cs = cos(t)
        val sn = sin(t)
        var redSum = 0L
        var n = 0
        for (y in 0 until bm.h) for (x in 0 until bm.w) {
            if (!m[y * bm.w + x]) continue
            val u = x + PIP_BOX[0]
            val v = y + PIP_BOX[2]
            val px = ((ox + k * (u * cs - v * sn)) * f.scale).roundToInt()
            val py = ((oy + k * (u * sn + v * cs)) * f.scale).roundToInt()
            if (px >= 0 && px < f.width && py >= 0 && py < f.height) {
                redSum += f.red(px, py) - f.green(px, py)
                n++
            }
        }
        val isRed = n > 0 && redSum.toDouble() / n > 40
        val tg = tight(Bits(bm.w, bm.h, m)) ?: return null
        return Pip(resize(tg), isRed)
    }

    fun similarity(a: BooleanArray, b: BooleanArray): Double {
        var same = 0
        for (i in a.indices) if (a[i] == b[i]) same++
        return same.toDouble() / a.size
    }
}
