package poker.vision

import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SliderReadTest {
    private val reader = TableReader()

    private fun frame(name: String): Frame {
        val img = ImageIO.read(File("../docs/samples/$name"))
        val px = IntArray(img.width * img.height)
        img.getRGB(0, 0, img.width, img.height, px, 0, img.width)
        return Frame(img.width, img.height, px)
    }

    @Test fun readsSliderValueFromTheHeader() {
        assertEquals(29_400L, reader.sliderValue(frame("s13_slider_29400.jpg")))
        assertEquals(58_500L, reader.sliderValue(frame("s14_slider_58500.jpg")))
        assertEquals(97_300L, reader.sliderValue(frame("s15_slider_97300.jpg")))
        assertEquals(174_900L, reader.sliderValue(frame("s12_slider_174k.jpg")))
        assertEquals(1_400_000L, reader.sliderValue(frame("s17_slider_1p4m.jpg")))
        assertEquals(30_000L, reader.sliderValue(frame("s11_raise_slider_open.jpg")))
    }

    @Test fun knobMovesUpWithTheValue() {
        val low = assertNotNull(reader.sliderKnobY(frame("s13_slider_29400.jpg")))
        val mid = assertNotNull(reader.sliderKnobY(frame("s15_slider_97300.jpg")))
        val high = assertNotNull(reader.sliderKnobY(frame("s17_slider_1p4m.jpg")))
        assertEquals(823.5, low, 4.0)
        assertTrue(mid < low && high < mid)
    }

    @Test fun noKnobWhenSliderClosed() {
        assertNull(reader.sliderKnobY(frame("s01_preflop_call.jpg")))
    }

    @Test fun readsHeroStack() {
        val v = assertNotNull(reader.heroStack(frame("s01_preflop_call.jpg")))
        assertTrue(v in 500_000..5_000_000, "got $v")
    }
}
