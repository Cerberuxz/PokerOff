package poker.vision

import java.io.File
import javax.imageio.ImageIO
import poker.engine.Cards
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NumbersTest {
    private val reader = TableReader()

    private fun read(name: String): TableState {
        val img = ImageIO.read(File("../docs/samples/$name"))
        val px = IntArray(img.width * img.height)
        img.getRGB(0, 0, img.width, img.height, px, 0, img.width)
        return reader.read(Frame(img.width, img.height, px))
    }

    private fun check(file: String, pot: Long, bets: Map<Seat, Long>, active: Set<Seat>, slider: Boolean = false) {
        val s = read(file)
        assertEquals(pot, s.pot, "$file pot")
        assertEquals(bets, s.bets.filterValues { it != null && it != 0L }, "$file bets")
        assertEquals(active, s.activeSeats, "$file active seats")
        assertEquals(slider, s.sliderOpen, "$file slider")
        if (slider) assertNull(s.bets[Seat.R], "$file hidden seat bet is unknown")
    }

    @Test fun s01() = check("s01_preflop_call.jpg", 0, mapOf(Seat.TR to 20000L, Seat.L to 10000L), setOf(Seat.BL, Seat.L, Seat.TR))
    @Test fun s02() = check("s02_preflop_waiting.jpg", 0, mapOf(Seat.BL to 20000L, Seat.HERO to 10000L), setOf(Seat.BL, Seat.R, Seat.TR))
    @Test fun s03() = check("s03_preflop_raise_faced.jpg", 0,
        mapOf(Seat.TR to 20000L, Seat.R to 20000L, Seat.BL to 20000L, Seat.HERO to 10000L), setOf(Seat.BL, Seat.R, Seat.TR))
    @Test fun s04() = check("s04_flop_check.jpg", 80000, emptyMap(), setOf(Seat.BL, Seat.R, Seat.TR))
    @Test fun s06() = check("s06_flop_open_ender.jpg", 70000, emptyMap(), setOf(Seat.L, Seat.R))
    @Test fun s09() = check("s09_showdown_kh6c.jpg", 72000, emptyMap(), setOf(Seat.L, Seat.R, Seat.TR))
    @Test fun s10() = check("s10_preflop_78s.jpg", 0,
        mapOf(Seat.TR to 20000L, Seat.L to 20000L, Seat.HERO to 10000L), setOf(Seat.L, Seat.TR))
    @Test fun s11() = check("s11_raise_slider_open.jpg", 0, mapOf(Seat.TR to 10000L), setOf(Seat.L, Seat.TL, Seat.TR), slider = true)
    @Test fun s16() = check("s16_slider_438k.jpg", 0, mapOf(Seat.TR to 10000L), setOf(Seat.L, Seat.TL, Seat.TR), slider = true)
    @Test fun s18() = check("s18_pair44_preflop.jpg", 0, mapOf(Seat.TL to 10000L, Seat.R to 20000L), setOf(Seat.BL, Seat.L, Seat.R, Seat.TL))
    @Test fun s19() = check("s19_trips44_flop.jpg", 60000, emptyMap(), setOf(Seat.R, Seat.TL))
    @Test fun s20() = check("s20_pair10_preflop.jpg", 0,
        mapOf(Seat.L to 20000L, Seat.R to 10000L, Seat.BL to 20000L, Seat.HERO to 20000L), setOf(Seat.BL, Seat.L))
    @Test fun s21() = check("s21_river_68.jpg", 80000, emptyMap(), setOf(Seat.BL, Seat.L, Seat.R))
    @Test fun s22() = check("s22_preflop_A9.jpg", 0, mapOf(Seat.TL to 10000L, Seat.R to 20000L), setOf(Seat.BL, Seat.L, Seat.R, Seat.TL))
    @Test fun s23() = check("s23_flop_raise60k.jpg", 40000, mapOf(Seat.R to 60000L, Seat.HERO to 20000L), setOf(Seat.R))
    @Test fun s24() = check("s24_turn_pot160k.jpg", 160000, emptyMap(), setOf(Seat.R))
    @Test fun s25() = check("s25_named_players_90k.jpg", 180000, mapOf(Seat.TR to 90000L), setOf(Seat.TL, Seat.TR, Seat.BL))
    @Test fun s26() = check("s26_bet_56400.jpg", 100000, mapOf(Seat.R to 56400L), setOf(Seat.TL, Seat.L, Seat.R, Seat.BL))
    @Test fun s12() = check("s12_slider_174k.jpg", 80000, emptyMap(), setOf(Seat.BL, Seat.TL, Seat.TR), slider = true)

    @Test fun sliderFrameIsNotUsedForAdvice() = assertNull(Advisor.toGameState(read("s12_slider_174k.jpg")))

    @Test fun adviceInputPreflopFacingBet() {
        // s10: hero 7d 8d, bets 20k/20k/10k(hero), two opponents still in, pot label 0
        val g = assertNotNull(Advisor.toGameState(read("s10_preflop_78s.jpg")))
        assertEquals(Cards.parseAll("7d 8d").toList(), g.hero.toList())
        assertEquals(2, g.opponents)
        assertEquals(50000L, g.pot)
        assertEquals(10000L, g.toCall)
    }

    @Test fun adviceInputFlopCheck() {
        val g = assertNotNull(Advisor.toGameState(read("s04_flop_check.jpg")))
        assertEquals(3, g.opponents)
        assertEquals(80000L, g.pot)
        assertEquals(0L, g.toCall)
        assertEquals(3, g.board.size)
    }

    @Test fun s28() = check("s28_small_font_158k.jpg", 100000, mapOf(Seat.TR to 158000L), setOf(Seat.L, Seat.BL, Seat.TR))

    @Test fun notYourTurnGivesNoAdvice() = assertNull(Advisor.toGameState(read("s07_turn_not_my_turn.jpg")))

    @Test fun digitTemplatesIncludeAllDigits() {
        val labels = Templates.load().digits.map { it.first }.toSet()
        assertTrue(labels.containsAll("0123456789K$".toList()))
    }
}
