package `in`.diganta.aurabutler.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandNormalizerTest {
    @Test
    fun repairsCommonDeviceCommandTypos() {
        val result = CommandNormalizer.normalize(
            "opep you tube and sumarize wataop group messege",
            enabled = true
        )
        assertTrue(result.changed)
        assertEquals(
            "open YouTube and summarize WhatsApp group message",
            result.corrected
        )
    }

    @Test
    fun repairsNewsAndWeatherTypos() {
        val news = CommandNormalizer.normalize(
            "befley tell me bews headine",
            enabled = true
        )
        assertEquals(
            "briefly tell me news headline",
            news.corrected
        )

        val weather = CommandNormalizer.normalize(
            "tell me ten days weathre forcast",
            enabled = true
        )
        assertEquals(
            "tell me ten days weather forecast",
            weather.corrected
        )
    }

    @Test
    fun repairsYourTubeCompoundCommand() {
        val result = CommandNormalizer.normalize(
            "open your tube and play patar basori",
            enabled = true
        )
        assertEquals(
            "open YouTube and play patar basori",
            result.corrected
        )
    }

    @Test
    fun preservesProgrammingAndAlgorithmRequestsVerbatim() {
        val raw = "Write a bubble sort code in C language"
        val result = CommandNormalizer.normalize(raw, enabled = true)
        assertFalse(result.changed)
        assertEquals(raw, result.corrected)
    }

    @Test
    fun marksProgrammingRequestsAsUnsafeForCommandRepair() {
        assertTrue(
            CommandNormalizer.isTechnicalOrCodeRequest(
                "Write a bubble sort code in C language"
            )
        )
        assertFalse(
            CommandNormalizer.isTechnicalOrCodeRequest(
                "open YouTube and play music"
            )
        )
    }

    @Test
    fun routesLongQuestionsToAiWithoutCommandNormalization() {
        val raw = """Please explain in detail how Android background services work, how they affect battery consumption, and how I should design a low-power assistant that can still respond to important notifications."""
        assertTrue(CommandNormalizer.isAiCompositionRequest(raw))
        assertFalse(CommandNormalizer.normalize(raw, enabled = true).changed)
        assertFalse(CommandNormalizer.isLikelyCommand(raw))
    }

    @Test
    fun routesCodeWritingRequestsToAiAndPreservesOriginalPrompt() {
        val raw = "Write a complete bubble sort program in C language with algorithm, comments, sample input and output."
        assertTrue(CommandNormalizer.isCodeWritingRequest(raw))
        assertTrue(CommandNormalizer.isAiCompositionRequest(raw))
        assertEquals(raw, CommandNormalizer.normalize(raw, enabled = true).corrected)
        assertFalse(CommandNormalizer.isLikelyCommand(raw))
    }

    @Test
    fun routesDifferentCodeArtifactRequestsToTheSelectedAi() {
        val prompts = listOf(
            "Write a function to reverse a linked list",
            "Explain this Kotlin code and identify the bug",
            "Create a REST API endpoint for user registration",
            "Write an SQL query to group sales by month",
            "Build a website with a login page and dashboard",
            "Create an Android application with a Room database"
        )
        prompts.forEach { prompt ->
            assertTrue("Expected AI code route for: $prompt", CommandNormalizer.isCodeWritingRequest(prompt))
            assertTrue("Expected AI composition route for: $prompt", CommandNormalizer.isAiCompositionRequest(prompt))
            assertEquals(prompt, CommandNormalizer.normalize(prompt, enabled = true).corrected)
        }
    }

    @Test
    fun preservesTechnicalQuestionsEvenWhenTheyMentionDeviceActions() {
        val raw = "Can you explain how to open the Android camera intent from Kotlin, compare the Activity Result API with the older API, and show a complete example?"
        assertTrue(CommandNormalizer.isAiCompositionRequest(raw))
        assertEquals(raw, CommandNormalizer.normalize(raw, enabled = true).corrected)
    }

    @Test
    fun keepsShortExplicitDeviceActionsOnTheDeterministicPath() {
        assertFalse(CommandNormalizer.isAiCompositionRequest("Open YouTube"))
        assertFalse(CommandNormalizer.isAiCompositionRequest("Can you turn on flashlight?"))
        assertFalse(CommandNormalizer.isAiCompositionRequest("Set volume to 50 percent"))
        assertFalse(CommandNormalizer.isAiCompositionRequest("What time is it?"))
    }

    @Test
    fun keepsLongExplicitMultiActionRequestsOnTheActionPlannerPath() {
        val command = "Open YouTube and then play music; set the volume to 40 percent and start a 30-minute timer for my study session"
        assertFalse(CommandNormalizer.isAiCompositionRequest(command))
    }

    @Test
    fun keepsMultilineCodePromptsVerbatim() {
        val raw = """Write a C program for bubble sort.
Include the algorithm, source code, and output.
Explain the time complexity."""
        assertTrue(CommandNormalizer.isAiCompositionRequest(raw))
        assertEquals(raw, CommandNormalizer.normalize(raw, enabled = true).corrected)
    }

    @Test
    fun leavesUrlsUntouched() {
        val raw = "open https://www.youtube.com/watch?v=abc123"
        val result = CommandNormalizer.normalize(raw, enabled = true)
        assertFalse(result.changed)
        assertEquals(raw, result.corrected)
    }

    @Test
    fun leavesLongGeneralTextUntouchedWhenDisabled() {
        val raw = "Please explain the relationship between operating systems and hardware."
        assertEquals(raw, CommandNormalizer.normalize(raw, false).corrected)
    }
}
