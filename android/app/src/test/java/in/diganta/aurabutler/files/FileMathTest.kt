package `in`.diganta.aurabutler.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileMathTest {
    @Test
    fun parsesKilobytesAndMegabytes() {
        assertEquals(204_800L, FileMath.parseTargetBytes("200", false))
        assertEquals(2_097_152L, FileMath.parseTargetBytes("2", true))
        assertEquals(1_572_864L, FileMath.parseTargetBytes("1,5", true))
    }

    @Test
    fun rejectsNonPositiveAndNonNumeric() {
        assertNull(FileMath.parseTargetBytes("abc", false))
        assertNull(FileMath.parseTargetBytes("0", false))
        assertNull(FileMath.parseTargetBytes("-5", true))
    }

    @Test
    fun targetRangeIsTenKilobytesToFiftyMegabytes() {
        assertFalse(FileMath.isValidTarget(5L * FileMath.KB))
        assertTrue(FileMath.isValidTarget(10L * FileMath.KB))
        assertTrue(FileMath.isValidTarget(50L * FileMath.MB))
        assertFalse(FileMath.isValidTarget(51L * FileMath.MB))
    }

    @Test
    fun percentIsTenToHundred() {
        assertEquals(50, FileMath.parsePercent("50"))
        assertNull(FileMath.parsePercent("5"))
        assertNull(FileMath.parsePercent("150"))
    }

    @Test
    fun labelsAreReadable() {
        assertEquals("200KB", FileMath.fileSuffix(204_800L))
        assertEquals("2MB", FileMath.fileSuffix(2_097_152L))
        assertEquals("1.50 MB", FileMath.sizeLabel(1_572_864L))
    }
}