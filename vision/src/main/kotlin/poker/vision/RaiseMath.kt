package poker.vision

import kotlin.math.max
import kotlin.math.min

/** Pure helpers for raise sizing and the raise-slider geometry (unit-tested). */
object RaiseMath {

    /**
     * Total bet to raise to: call first, then add [fraction] of the pot as it stands after the call.
     * [pot] is the whole pot including bets in front of players; [highestBet] is the biggest bet this round.
     */
    fun raiseTo(pot: Long, highestBet: Long, toCall: Long, fraction: Double): Long =
        highestBet + (fraction * (pot + toCall)).toLong()

    /**
     * Screen y (reference pixels) for a slider value. The knob sits at [yMin] for [min] and at [yMax] for [max]
     * (yMax < yMin because the top of the slider is all-in); values are clamped to the slider range.
     */
    fun sliderY(value: Long, min: Long, max: Long, yMin: Double, yMax: Double): Double {
        if (max <= min) return yMin
        val t = (min(max(value, min), max) - min).toDouble() / (max - min).toDouble()
        return yMin + t * (yMax - yMin)
    }

    /** Close enough to the target to stop adjusting: within 3% of the target or 0.5% of the slider range. */
    fun closeEnough(value: Long, target: Long, min: Long, max: Long): Boolean {
        val tol = max(0.03 * target, 0.005 * (max - min))
        return kotlin.math.abs(value - target) <= tol
    }
}
