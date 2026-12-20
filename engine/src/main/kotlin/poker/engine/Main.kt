package poker.engine

/**
 * Quick CLI to test the engine without Android.
 * Usage: --args="Jd 3d | 7d 5s 2s Jh | 3 | 80000 | 20000"
 *        hero | board (blank for preflop) | opponents | pot | toCall
 */
fun main(args: Array<String>) {
    val parts = args.joinToString(" ").split("|").map { it.trim() }
    if (parts.size != 5) {
        println("Usage: \"hero | board | opponents | pot | toCall\"  e.g. \"Jd 3d | 7d 5s 2s Jh | 3 | 80000 | 20000\"")
        return
    }
    val state = GameState(
        hero = Cards.parseAll(parts[0]),
        board = Cards.parseAll(parts[1]),
        opponents = parts[2].toInt(),
        pot = parts[3].toLong(),
        toCall = parts[4].toLong()
    )
    val a = DecisionEngine().advise(state)
    println("${a.action}  (${a.handName})")
    println(a.reason)
    a.raisePotFraction?.let { println("Suggested raise: ${(it * state.pot).toLong()}") }
}
