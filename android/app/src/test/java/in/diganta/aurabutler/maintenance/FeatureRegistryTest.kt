package `in`.diganta.aurabutler.maintenance

import `in`.diganta.aurabutler.maintenance.FeatureRegistry.Feature
import org.junit.Test
import org.junit.Assert.*

/** Unit tests for FeatureRegistry — feature specs and health check logic. */
class FeatureRegistryTest {

    @Test
    fun `registry contains NVIDIA chat feature`() {
        val nvidiaChat = FeatureRegistry.all.find { it.feature == Feature.NVIDIA_CHAT }
        assertNotNull("NVIDIA_CHAT feature spec should exist", nvidiaChat)
        assertEquals("Nemotron 3 Ultra Chat", nvidiaChat!!.displayName)
        assertEquals(FeatureCategory.AI_CHAT, nvidiaChat.category)
    }

    @Test
    fun `registry contains image generation feature`() {
        val imageGen = FeatureRegistry.all.find { it.feature == Feature.NVIDIA_IMAGE_GEN }
        assertNotNull("NVIDIA_IMAGE_GEN feature spec should exist", imageGen)
        assertEquals("FLUX.2 Klein 4B (Image Generation)", imageGen!!.displayName)
        assertEquals(FeatureCategory.CREATIVE, imageGen.category)
    }

    @Test
    fun `registry contains translation feature`() {
        val translation = FeatureRegistry.all.find { it.feature == Feature.NVIDIA_TRANSLATION }
        assertNotNull("NVIDIA_TRANSLATION feature spec should exist", translation)
        assertEquals("Riva Translate 4B", translation!!.displayName)
    }

    @Test
    fun `registry contains video reasoning feature`() {
        val videoReasoning = FeatureRegistry.all.find { it.feature == Feature.NVIDIA_VIDEO_REASONING }
        assertNotNull("NVIDIA_VIDEO_REASONING feature spec should exist", videoReasoning)
        assertEquals("Cosmos 3 Nano Reasoner (Video/Image)", videoReasoning!!.displayName)
        assertEquals(FeatureCategory.VISION, videoReasoning.category)
    }

    @Test
    fun `registry contains doc layout feature`() {
        val docLayout = FeatureRegistry.all.find { it.feature == Feature.NVIDIA_DOC_LAYOUT }
        assertNotNull("NVIDIA_DOC_LAYOUT feature spec should exist", docLayout)
        assertEquals("Nemotron Page Elements v3 (Tables/Charts)", docLayout!!.displayName)
    }

    @Test
    fun `registry contains weather feature`() {
        val weather = FeatureRegistry.all.find { it.feature == Feature.NVIDIA_WEATHER }
        assertNotNull("NVIDIA_WEATHER feature spec should exist", weather)
        assertEquals("FourCastNet (Weather)", weather!!.displayName)
    }

    @Test
    fun `registry contains photo edit feature`() {
        val photoEdit = FeatureRegistry.all.find { it.feature == Feature.NVIDIA_PHOTO_EDIT }
        assertNotNull("NVIDIA_PHOTO_EDIT feature spec should exist", photoEdit)
        assertEquals("Qwen Image Edit (Photo Editing)", photoEdit!!.displayName)
    }

    @Test
    fun `byCategory groups features correctly`() {
        val byCat = FeatureRegistry.byCategory()
        assertTrue("AI_CHAT category should have features", byCat[FeatureCategory.AI_CHAT]!!.isNotEmpty())
        assertTrue("CREATIVE category should have features", byCat[FeatureCategory.CREATIVE]!!.isNotEmpty())
        assertTrue("VISION category should have features", byCat[FeatureCategory.VISION]!!.isNotEmpty())
    }

    @Test
    fun `statusCounts returns empty map for empty results`() {
        val counts = FeatureRegistry.statusCounts(emptyMap())
        assertTrue("empty results should produce empty counts", counts.isEmpty())
    }

    @Test
    fun `wake word feature requires microphone permission`() {
        val wakeWord = FeatureRegistry.all.find { it.feature == Feature.WAKE_WORD }
        assertNotNull("WAKE_WORD feature spec should exist", wakeWord)
        assertTrue("wake word should require RECORD_AUDIO permission",
            wakeWord!!.requiredPermissions.contains(android.Manifest.permission.RECORD_AUDIO))
    }

    @Test
    fun `notification analysis requires notification listener permission`() {
        val notifAnalysis = FeatureRegistry.all.find { it.feature == Feature.NOTIFICATION_ANALYSIS }
        assertNotNull("NOTIFICATION_ANALYSIS feature spec should exist", notifAnalysis)
        assertTrue("notification analysis should require BIND_NOTIFICATION_LISTENER_SERVICE",
            notifAnalysis!!.requiredPermissions.contains("android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"))
    }
}
