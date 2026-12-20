package poker.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HandEvaluatorTest {
    private fun score(s: String) = HandEvaluator.evaluate(Cards.parseAll(s))

    @Test fun categoriesDetected() {
        assertEquals(HandEvaluator.STRAIGHT_FLUSH, HandEvaluator.category(score("As Ks Qs Js Ts 2d 3c")))
        assertEquals(HandEvaluator.QUADS, HandEvaluator.category(score("9c 9d 9h 9s Ad 2c 3d")))
        assertEquals(HandEvaluator.FULL_HOUSE, HandEvaluator.category(score("9c 9d 9h 4s 4d 2c 3d")))
        assertEquals(HandEvaluator.FLUSH, HandEvaluator.category(score("2h 7h 9h Jh Kh 3c 4d")))
        assertEquals(HandEvaluator.STRAIGHT, HandEvaluator.category(score("5c 6d 7h 8s 9d 2c Kd")))
        assertEquals(HandEvaluator.TRIPS, HandEvaluator.category(score("7c 7d 7h 2s 9d 4c Kd")))
        assertEquals(HandEvaluator.TWO_PAIR, HandEvaluator.category(score("7c 7d 2h 2s 9d 4c Kd")))
        assertEquals(HandEvaluator.PAIR, HandEvaluator.category(score("7c 7d 3h 2s 9d 4c Kd")))
        assertEquals(HandEvaluator.HIGH_CARD, HandEvaluator.category(score("7c Jd 3h 2s 9d 4c Kd")))
    }

    @Test fun categoryOrdering() {
        val ordered = listOf(
            "As Ks Qs Js Ts 2d 3c", "9c 9d 9h 9s Ad 2c 3d", "9c 9d 9h 4s 4d 2c 3d",
            "2h 7h 9h Jh Kh 3c 4d", "5c 6d 7h 8s 9d 2c Kd", "7c 7d 7h 2s 9d 4c Kd",
            "7c 7d 2h 2s 9d 4c Kd", "7c 7d 3h 2s 9d 4c Kd", "7c Jd 3h 2s 9d 4c Kd"
        ).map { score(it) }
        for (i in 0 until ordered.size - 1) assertTrue(ordered[i] > ordered[i + 1])
    }

    @Test fun wheelIsLowestStraight() {
        val wheel = score("Ac 2d 3h 4s 5d 9c Kd")
        val six = score("2c 3d 4h 5s 6d 9c Kd")
        assertEquals(HandEvaluator.STRAIGHT, HandEvaluator.category(wheel))
        assertTrue(six > wheel)
    }

    @Test fun kickersDecide() {
        assertTrue(score("Ac Ad Kh 5s 3d 2c 9d") > score("Ac Ad Qh 5s 3d 2c 9d"))
    }

    @Test fun boardPlaysIsTie() {
        val board = "As Ks Qs Js Ts"
        assertEquals(score("$board 2c 3d"), score("$board 4c 5d"))
    }

    @Test fun threePairsUsesBestTwoAndKicker() {
        val a = score("Ac Ad Kh Ks 3d 3c Qd")
        assertEquals(HandEvaluator.TWO_PAIR, HandEvaluator.category(a))
        assertTrue(a > score("Ac Ad Kh Ks 3d 2c Jd"))
    }

    @Test fun screenshotHandIsOnePair() {
        // Screenshot: hero Jd 3d, board 7d 5s 2s Jh
        assertEquals(HandEvaluator.PAIR, HandEvaluator.category(score("Jd 3d 7d 5s 2s Jh")))
    }

    @Test fun twoTripsMakeFullHouse() {
        assertEquals(HandEvaluator.FULL_HOUSE, HandEvaluator.category(score("9c 9d 9h 4s 4d 4c 3d")))
    }
}
