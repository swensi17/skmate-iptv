package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameFactsTest {
    private fun of(vararg keys: Pair<String, Int>) = FrameFacts.ofDecoder(mapOf(*keys)::get)

    @Test
    fun paddedBufferIsNamedWithItsCrop() = assertEquals(
        "buffer 1920x1088, rows 1088, crop 0,0,1919,1079",
        of("width" to 1920, "height" to 1088, "slice-height" to 1088, "crop-left" to 0, "crop-top" to 0, "crop-right" to 1919, "crop-bottom" to 1079),
    )

    @Test
    fun aDecoderThatSaysNoCrop() = assertEquals("buffer 960x576, rows ?, crop none", of("width" to 960, "height" to 576, "crop-top" to 0))
}
