package `in`.diganta.aurabutler.web

import `in`.diganta.aurabutler.data.DeepResearchProvider
import `in`.diganta.aurabutler.model.ButlerReply
import `in`.diganta.aurabutler.model.ConversationContext
import kotlinx.coroutines.CancellationException

/**
 * Deep think: a question is researched before it is answered.
 * 1. If private deep research is configured, the gateway searches and synthesises with sources.
 * 2. Otherwise keyless web sources are gathered and the normal chat path answers from them.
 * 3. If there is no usable source, the normal chat path answers as before.
 */
object DeepThink {
    suspend fun answer(
        message: String,
        context: ConversationContext,
        continueChat: suspend (ConversationContext) -> ButlerReply
    ): ButlerReply {
        val settings = context.settings
        if (DeepResearchProvider.isConfigured(settings)) {
            val research = try {
                DeepResearchProvider().research(message, settings, "deep")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (research != null && research.answer.isNotBlank()) {
                return ButlerReply(
                    assistantMessage = research.formatted(),
                    speechText = research.answer.take(600),
                    pendingActions = emptyList(),
                    memoryWrites = emptyList(),
                    provider = "deep-think-private",
                    intent = "deep_think"
                )
            }
        }

        val sources = WebSearch.search(message, deep = true)
        if (sources.isEmpty()) {
            return continueChat(context.copy(deepThink = false))
        }
        val reply = continueChat(
            context.copy(webEvidence = WebSearch.promptBlock(sources), deepThink = false)
        )
        return reply.copy(
            assistantMessage = reply.assistantMessage.trimEnd() + "\n\n" + WebSearch.sourcesBlock(sources),
            intent = "deep_think"
        )
    }
}