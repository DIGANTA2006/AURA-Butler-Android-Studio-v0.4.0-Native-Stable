package `in`.diganta.aurabutler.image

import org.junit.Assert.assertEquals
import org.junit.Test

class NvidiaImageDimensionTest {
    @Test
    fun snapsOldPresetsIntoSupportedDimensionsWithoutDestroyingAspectRatio() {
        assertEquals(768 to 768, NvidiaImageClient.nearestSupportedDimensions(512, 512))
        assertEquals(1152 to 768, NvidiaImageClient.nearestSupportedDimensions(768, 512))
        assertEquals(768 to 1152, NvidiaImageClient.nearestSupportedDimensions(512, 768))
        assertEquals(1024 to 1024, NvidiaImageClient.nearestSupportedDimensions(1024, 1024))
        assertEquals(768, NvidiaImageClient.nearestSupportedDimension(512))
        assertEquals(1344, NvidiaImageClient.nearestSupportedDimension(1600))
    }
}
