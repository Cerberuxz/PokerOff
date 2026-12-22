package poker.vision

import poker.engine.Action

/**
 * Running record of an auto-play (or advice-only) session, to judge whether the strategy makes chips against the bots.
 * Pure Kotlin so it is unit-tested; the app only feeds it readings.
 */
class SessionStats {
    var hands = 0; private set
    var folds = 0; private set
    var calls = 0; private set
    var checks = 0; private set
    var raises = 0; private set
    var startStack: Long? = null; private set
    var lastStack: Long? = null; private set
    private var handKey: String? = null
    private var peak: Long = 0
    var worstDrawdown: Long = 0; private set

    /**
     * Call on every frame where it is your turn. Returns true when this is the first turn of a new hand
     * (new hole cards), which is when [stack] should be a fresh reading.
     */
    fun onTurn(hero: List<Int?>, stack: Long?): Boolean {
        if (hero.any { it == null }) return false
        val key = hero.joinToString(",")
        if (key == handKey) return false
        handKey = key
        hands++
        if (stack != null) {
            if (startStack == null) { startStack = stack; peak = stack }
            lastStack = stack
            if (stack > peak) peak = stack
            worstDrawdown = maxOf(worstDrawdown, peak - stack)
        }
        return true
    }

    fun record(action: Action) {
        when (action) {
            Action.FOLD -> folds++
            Action.CALL -> calls++
            Action.CHECK -> checks++
            Action.RAISE -> raises++
        }
    }

    /** Chips won (+) or lost (-) since the first reading, or null while no stack has been read. */
    val profit: Long? get() {
        val s = startStack ?: return null
        val l = lastStack ?: return null
        return l - s
    }

    /** Share of hands where you put chips in voluntarily (call or raise) — a quick tightness check. */
    val vpip: Double get() = if (hands == 0) 0.0 else (calls + raises).toDouble() / hands

    fun summary(): String {
        val p = profit
        val money = if (p == null) "n/a" else (if (p >= 0) "+" else "") + format(p)
        return "$hands hands · $money · VPIP ${(vpip * 100).toInt()}%"
    }

    private fun format(v: Long): String {
        val a = kotlin.math.abs(v)
        val sign = if (v < 0) "-" else ""
        return when {
            a >= 1_000_000 -> sign + String.format(java.util.Locale.US, "%.2fM", a / 1e6)
            a >= 1_000 -> sign + String.format(java.util.Locale.US, "%.1fK", a / 1e3)
            else -> v.toString()
        }
    }
}
