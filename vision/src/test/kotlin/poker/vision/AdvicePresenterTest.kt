package poker.vision

import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class AdvicePresenterTest {
    private val reader = TableReader()

    private fun read(name: String): TableState {
        val img = ImageIO.read(File("../docs/samples/$name"))
        val px = IntArray(img.width * img.height)
        img.getRGB(0, 0, img.width, img.height, px, 0, img.width)
        return reader.read(Frame(img.width, img.height, px))
    }

    @Test fun notYourTurnShowsPremoveOrWaits() {
        val m = assertNotNull(AdvicePresenter().present(read("s07_turn_not_my_turn.jpg")))
        val ok = m.tone == Tone.WAIT || m.headline.startsWith("TICK") || m.headline.startsWith("DON'T")
        assertEquals(true, ok, "got ${m.headline}")
    }

    @Test fun foldedHeroGetsNoPremove() {
        assertEquals("Folded", AdvicePresenter().present(read("s27_folded.jpg"))!!.headline)
    }

    @Test fun sliderOpenLeavesOverlayAlone() {
        assertNull(AdvicePresenter().present(read("s12_slider_174k.jpg")))
    }

    @Test fun preflopFacingBetGivesAdvice() {
        val m = assertNotNull(AdvicePresenter().present(read("s10_preflop_78s.jpg")))
        assertEquals(true, m.tone != Tone.ERROR && m.tone != Tone.WAIT, "got ${m.headline}")
    }

    @Test fun flopGivesAdviceAndIsCachedWhenUnchanged() {
        val p = AdvicePresenter()
        val s = read("s04_flop_check.jpg")
        val first = assertNotNull(p.present(s))
        assertEquals(true, first.tone != Tone.ERROR && first.tone != Tone.WAIT, "got ${first.headline}")
        assertSame(first, p.present(s))
    }

    /** Regression: every one of these showed "Can't read ..." on the phone before the glow / 6 / top-left fixes. */
    @Test fun phoneRegressionScreenshotsAllGetAdvice() {
        for (f in listOf("s18_pair44_preflop.jpg", "s19_trips44_flop.jpg", "s20_pair10_preflop.jpg", "s21_river_68.jpg",
            "s22_preflop_A9.jpg", "s23_flop_raise60k.jpg", "s24_turn_pot160k.jpg", "s25_named_players_90k.jpg", "s26_bet_56400.jpg")) {
            val m = assertNotNull(AdvicePresenter().present(read(f)), f)
            assertEquals(true, m.tone != Tone.ERROR && m.tone != Tone.WAIT, "$f gave ${m.headline}")
        }
    }
}
