package poker.vision

import java.io.File
import javax.imageio.ImageIO
import poker.engine.Cards
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TableReaderTest {
    private val reader = TableReader()

    private fun load(name: String): Frame {
        val img = ImageIO.read(File("../docs/samples/$name"))
        val px = IntArray(img.width * img.height)
        img.getRGB(0, 0, img.width, img.height, px, 0, img.width)
        return Frame(img.width, img.height, px)
    }

    private fun check(file: String, hero: String, board: String, turn: Boolean, button: ButtonLabel?) {
        val s = reader.read(load(file))
        assertEquals(Cards.parseAll(hero).toList(), s.hero, "$file hero")
        assertEquals(Cards.parseAll(board).toList(), s.board, "$file board")
        assertEquals(turn, s.heroTurn, "$file heroTurn")
        assertEquals(button, s.button, "$file button")
    }

    @Test fun s01() = check("s01_preflop_call.jpg", "Th Jc", "", true, ButtonLabel.CALL)
    @Test fun s02() = check("s02_preflop_waiting.jpg", "Js 3h", "", false, null)
    @Test fun s03() = check("s03_preflop_raise_faced.jpg", "Js 3h", "", true, ButtonLabel.CALL)
    @Test fun s04() = check("s04_flop_check.jpg", "Jd 3d", "7d 5s 2s", true, ButtonLabel.CHECK)
    @Test fun s05() = check("s05_turn_pair.jpg", "Jd 3d", "7d 5s 2s Jh", true, ButtonLabel.CHECK)
    @Test fun s06() = check("s06_flop_open_ender.jpg", "Qc 4h", "Tc Ah Jc", true, ButtonLabel.CHECK)
    @Test fun s07() = check("s07_turn_not_my_turn.jpg", "Qc 4h", "Tc Ah Jc 9d", false, null)
    @Test fun s08() = check("s08_river_check.jpg", "Qc 4h", "Tc Ah Jc 9d 3s", true, ButtonLabel.CHECK)

    @Test fun s09() = check("s09_showdown_kh6c.jpg", "Kh 6c", "4s 7d 6d 2d Js", false, null)
    @Test fun s10() = check("s10_preflop_78s.jpg", "7d 8d", "", true, ButtonLabel.CALL)
    @Test fun s12() = check("s12_slider_174k.jpg", "9c 7d", "Ks 2c 3h", true, ButtonLabel.CHECK)
    @Test fun s16() = check("s16_slider_438k.jpg", "2d 7c", "", true, ButtonLabel.CALL)
    @Test fun s17() = check("s17_slider_1p4m.jpg", "2d 7c", "", true, ButtonLabel.CALL)
    @Test fun s11() = check("s11_raise_slider_open.jpg", "Kh 6c", "", true, ButtonLabel.CALL)

    @Test fun templatesCoverAllRanks() {
        val known = Templates.load().knownRanks()
        assertTrue(known.containsAll(Cards.RANKS.toList()))
    }
}
