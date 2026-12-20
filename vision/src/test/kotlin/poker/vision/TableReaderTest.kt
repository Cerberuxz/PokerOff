package poker.vision

import java.io.File
import javax.imageio.ImageIO
import poker.engine.Cards
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

    @Test fun templatesCoverSampleRanks() {
        val known = Templates.load().knownRanks()
        assertTrue(known.containsAll("23457 9TJQA".replace(" ", "").toList()))
        assertFalse('6' in known) // not seen yet: unknown ranks return null instead of a guess
    }
}
