package `in`.diganta.aurabutler.image

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Mp4ContainerValidatorTest {
    @Test
    fun acceptsAValidFtypBoxWithCompatibleBrands() {
        val bytes = byteArrayOf(
            0, 0, 0, 24, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
            'i'.code.toByte(), 's'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
            0, 0, 2, 0,
            'i'.code.toByte(), 's'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
            'm'.code.toByte(), 'p'.code.toByte(), '4'.code.toByte(), '2'.code.toByte()
        )
        assertTrue(Mp4ContainerValidator.isValidMp4(bytes))
    }

    @Test
    fun acceptsAValidLeadingFreeBoxBeforeFtyp() {
        val bytes = byteArrayOf(
            0, 0, 0, 8, 'f'.code.toByte(), 'r'.code.toByte(), 'e'.code.toByte(), 'e'.code.toByte(),
            0, 0, 0, 16, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
            'i'.code.toByte(), 's'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0, 0, 0, 0
        )
        assertTrue(Mp4ContainerValidator.isValidMp4(bytes))
    }

    @Test
    fun rejectsNonMp4AndMalformedBoxLengths() {
        assertFalse(Mp4ContainerValidator.isValidMp4("not an mp4 container".toByteArray()))
        assertFalse(Mp4ContainerValidator.isValidMp4(byteArrayOf(0, 0, 0, 4, 102, 116, 121, 112)))
        assertFalse(Mp4ContainerValidator.isValidMp4(byteArrayOf(0, 0, 1, 0, 102, 116, 121, 112, 105, 115, 111, 109, 0, 0, 0, 0)))
        assertFalse(Mp4ContainerValidator.isValidMp4(ByteArray(8)))
    }
}
