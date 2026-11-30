package `in`.diganta.aurabutler.web

import `in`.diganta.aurabutler.domain.CommandNormalizer
import java.net.URI

/** Pure ranking, de-duplication and question rules for web search. No Android or network code, so tests can run on the JVM. */
object WebRanking {
    private val stopWords = setOf(
        "the", "a", "an", "of", "in", "on", "and", "or", "to", "is", "are", "was", "were",
        "what", "who", "whom", "when", "where", "why", "how", "which", "tell", "me", "about",
        "for", "with", "this", "that", "it", "be", "do", "does", "did", "please", "give"
    )
    private val newsWords = setOf("news", "latest", "today", "headline", "headlines", "breaking", "update", "updates")
    private val wordPattern = Regex("[A-Za-z0-9]+")

    fun tokens(text: String): Set<String> = wordPattern.findAll(text.lowercase())
        .map { it.value }
        .filter { it.length > 1 && it !in stopWords }
        .toSet()

    fun looksLikeNews(query: String): Boolean = tokens(query).any { it in newsWords }

    /** Keeps the first source for each host and path, ignoring "www." and a trailing slash. */
    fun dedupe(sources: List<WebSource>): List<WebSource> {
        val seen = mutableSetOf<String>()
        return sources.filter { source -> seen.add(canonicalKey(source.url)) }
    }

    /** Best matches first. Matching query words in the title and snippet count most. */
    fun rank(sources: List<WebSource>, query: String, limit: Int): List<WebSource> {
        val queryTokens = tokens(query)
        return dedupe(sources)
            .map { source -> source to score(source, queryTokens) }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    private fun score(source: WebSource, queryTokens: Set<String>): Int {
        val haystack = tokens("${source.title} ${source.snippet}")
        val matches = queryTokens.count { it in haystack }
        val substanceBonus = if (source.snippet.length > 60) 2 else 0
        return matches * 10 + substanceBonus
    }

    internal fun canonicalKey(url: String): String = runCatching {
        val uri = URI(url.trim())
        val host = uri.host.orEmpty().lowercase().removePrefix("www.")
        "$host${uri.path.orEmpty().trimEnd('/')}"
    }.getOrDefault(url.trim().lowercase())
}

/** Decides when a message is a research question, so Deep think can take over from the command router. */
object DeepThinkRules {
    private val actionStart = Regex(
        "^(open|call|dial|play|set|remind|reminder|send|message|text|whatsapp|navigate|route|book|order|buy|" +
            "create|add|delete|remove|turn|schedule|draft|save|write|share|launch|start|stop|cancel|pay|" +
            "transfer|install|download|record|take|click|tap|switch|enable|disable|lock|unlock)\\b"
    )
    private val questionStart = Regex(
        "^(what|who|whom|whose|when|where|why|how|which|explain|define|tell me|summari[sz]e|compare|" +
            "research|is|are|was|were|do|does|did|can|could|should|will|would|latest|news|current)\\b"
    )
    /** Things that belong to the phone or the owner, or that the local engine answers offline. */
    private val deviceOrPersonal = Regex(
        "\\b(my|mine|me|phone|battery|storage|wifi|bluetooth|alarm|timer|volume|brightness|calendar|" +
            "reminder|contact|contacts|whatsapp|gmail|mail|time|date|weather|temperature|forecast)\\b"
    )

    fun isQuestion(message: String): Boolean {
        val text = message.trim().lowercase()
        if (text.length < 4) return false
        // Deep web research is only for actual natural-language prompts. A
        // polite question-form device command or code-generation request must
        // stay with AURA's deterministic action or selected code model path.
        if (!CommandNormalizer.isAiCompositionRequest(text)) return false
        if (CommandNormalizer.isCodeWritingRequest(text)) return false
        if (actionStart.containsMatchIn(text)) return false
        if (deviceOrPersonal.containsMatchIn(text)) return false
        return text.endsWith("?") || questionStart.containsMatchIn(text)
    }
}