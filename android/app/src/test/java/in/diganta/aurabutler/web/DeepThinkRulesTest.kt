package `in`.diganta.aurabutler.web

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepThinkRulesTest {
    @Test
    fun researchQuestionsAreDeepThinkCandidates() {
        assertTrue(DeepThinkRules.isQuestion("What is quantum entanglement?"))
        assertTrue(DeepThinkRules.isQuestion("explain how vaccines train the immune system"))
        assertTrue(DeepThinkRules.isQuestion("who won the last football world cup"))
    }

    @Test
    fun commandsAreNotDeepThinkCandidates() {
        assertFalse(DeepThinkRules.isQuestion("open youtube"))
        assertFalse(DeepThinkRules.isQuestion("call Ravi now"))
        assertFalse(DeepThinkRules.isQuestion("remind me to take medicine at 8"))
    }

    @Test
    fun deviceAndPersonalQuestionsStayWithTheLocalEngine() {
        assertFalse(DeepThinkRules.isQuestion("what is my battery level?"))
        assertFalse(DeepThinkRules.isQuestion("what time is it?"))
        assertFalse(DeepThinkRules.isQuestion("what is the weather today?"))
    }

    @Test
    fun shortTextIsIgnored() {
        assertFalse(DeepThinkRules.isQuestion("hi?"))
    }
}