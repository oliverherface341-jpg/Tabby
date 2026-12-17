package com.example.engine

import com.example.data.db.CrawlFrontierEntity
import com.example.data.db.KnowledgeTripleEntity
import com.example.data.db.MemoryBankEntryEntity
import com.example.data.db.SourceDocumentEntity
import com.example.data.db.TabulaDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class CrawlLogEntry(
    val id: Long = System.nanoTime(),
    val stage: String,
    val message: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class CrawlerUiState(
    val isAutoStudying: Boolean = false,
    val activeTopic: String = "",
    val activeUrl: String = "",
    val pagesCrawledSession: Int = 0,
    val factsLearnedSession: Int = 0,
    val lastError: String? = null,
    val logs: List<CrawlLogEntry> = emptyList()
)

data class WebLearnOutcome(
    val crawledPages: Int,
    val learnedTriples: Int,
    val discoveredLinks: Int,
    val primaryTitle: String?,
    val sourceUrls: List<String>,
    val errorMessage: String? = null
)

class AutonomousWebLearner(
    private val dao: TabulaDao,
    private val graphEngine: KnowledgeGraphEngine
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _state = MutableStateFlow(CrawlerUiState())
    val state: StateFlow<CrawlerUiState> = _state.asStateFlow()

    @Volatile
    var maxCrawlDepth: Int = 2

    @Volatile
    var maxDocumentsCapacity: Int = 120

    @Volatile
    var maxTriplesCapacity: Int = 1000

    @Volatile
    var memoryBankLimit: Int = 300

    @Volatile
    var memoryTarget: String = MemoryBankEntryEntity.TARGET_DEVICE

    private var autoLoopJob: Job? = null

    private fun appendLog(stage: String, message: String) {
        _state.update { current ->
            val updated = (listOf(CrawlLogEntry(stage = stage, message = message)) + current.logs).take(60)
            current.copy(logs = updated)
        }
    }

    fun startAutoStudy(scope: CoroutineScope, initialTopics: List<String> = emptyList()) {
        if (autoLoopJob?.isActive == true) return
        _state.update { it.copy(isAutoStudying = true, lastError = null) }
        appendLog("PIPELINE", "Autonomous web self-study activated")

        autoLoopJob = scope.launch(Dispatchers.IO) {
            try {
                for (topic in initialTopics) {
                    if (!isActive) break
                    enqueueTopicDiscovery(topic, depth = 0, discoveredFrom = "user_seed")
                }

                var idleCycles = 0
                while (isActive) {
                    var next = dao.popNextPendingFrontier()
                    if (next == null) {
                        val fallbackTopic = DEFAULT_CURIOSITY_SEEDS[idleCycles % DEFAULT_CURIOSITY_SEEDS.size]
                        idleCycles++
                        appendLog("DISCOVER", "Frontier empty — querying web for '$fallbackTopic'")
                        val discovered = enqueueTopicDiscovery(fallbackTopic, depth = 0, discoveredFrom = "curiosity_loop")
                        if (discovered == 0) {
                            _state.update {
                                it.copy(
                                    lastError = "Unable to reach web sources. Check internet connectivity.",
                                    isAutoStudying = false
                                )
                            }
                            break
                        }
                        next = dao.popNextPendingFrontier()
                    }

                    if (next != null) {
                        crawlFrontierItem(next)
                    }
                    delay(1600L)
                }
            } finally {
                _state.update { it.copy(isAutoStudying = false, activeTopic = "", activeUrl = "") }
            }
        }
    }

    fun stopAutoStudy() {
        autoLoopJob?.cancel()
        autoLoopJob = null
        _state.update { it.copy(isAutoStudying = false, activeTopic = "", activeUrl = "") }
        appendLog("PIPELINE", "Autonomous web study paused")
    }

    suspend fun learnAboutQuery(rawInput: String): WebLearnOutcome = withContext(Dispatchers.IO) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return@withContext WebLearnOutcome(0, 0, 0, null, emptyList(), "Empty query")
        }

        // Direct HTTPS URL crawl
        if (trimmed.startsWith("https://", ignoreCase = true) || trimmed.startsWith("http://", ignoreCase = true)) {
            val safeUrl = if (trimmed.startsWith("http://", ignoreCase = true)) {
                "https://" + trimmed.removePrefix("http://")
            } else {
                trimmed
            }
            val item = CrawlFrontierEntity(
                url = safeUrl,
                topicLabel = extractDomain(safeUrl),
                priority = 1.0f,
                depth = 0,
                discoveredFrom = "direct_url"
            )
            dao.upsertFrontier(item)
            return@withContext crawlFrontierItem(item)
        }

        // Clean search phrase from question words
        val searchTopic = cleanQueryForSearch(trimmed)
        appendLog("DISCOVER", "Searching web sources for '$searchTopic'")
        val discoveredCount = enqueueTopicDiscovery(searchTopic, depth = 0, discoveredFrom = "query:$searchTopic")

        var totalPages = 0
        var totalTriples = 0
        var totalLinks = 0
        var firstTitle: String? = null
        val urls = mutableListOf<String>()
        var errorMsg: String? = null

        // Crawl top 2 discovered pages immediately for responsive self-teaching
        repeat(2) {
            val next = dao.popNextPendingFrontier() ?: return@repeat
            val outcome = crawlFrontierItem(next)
            totalPages += outcome.crawledPages
            totalTriples += outcome.learnedTriples
            totalLinks += outcome.discoveredLinks
            if (firstTitle == null) firstTitle = outcome.primaryTitle
            urls += outcome.sourceUrls
            if (outcome.errorMessage != null) errorMsg = outcome.errorMessage
        }

        // Fallback to DuckDuckGo Instant Answer JSON if Wikipedia yielded 0 facts
        if (totalTriples == 0) {
            val ddgOutcome = fetchDuckDuckGoInstantAnswer(searchTopic)
            totalPages += ddgOutcome.crawledPages
            totalTriples += ddgOutcome.learnedTriples
            if (firstTitle == null) firstTitle = ddgOutcome.primaryTitle
            urls += ddgOutcome.sourceUrls
            if (totalTriples == 0 && errorMsg == null && discoveredCount == 0) {
                errorMsg = ddgOutcome.errorMessage ?: "No extractable facts found on the web for '$searchTopic'."
            }
        }

        WebLearnOutcome(
            crawledPages = totalPages,
            learnedTriples = totalTriples,
            discoveredLinks = totalLinks,
            primaryTitle = firstTitle,
            sourceUrls = urls.distinct(),
            errorMessage = errorMsg
        )
    }

    suspend fun ingestRawText(title: String, rawText: String, sourceLabel: String = "manual_text"): Int =
        withContext(Dispatchers.IO) {
            val cleanTitle = title.trim().ifBlank { "User Document" }
            val triples = TextParser.extractTriples(
                text = rawText,
                defaultTopicSubject = cleanTitle,
                maxTriples = 60
            )
            var saved = 0
            for (t in triples) {
                val inserted = graphEngine.upsertTriple(
                    subject = t.subject,
                    predicate = t.predicate,
                    obj = t.obj,
                    confidence = (t.confidence + 0.05f).coerceAtMost(0.95f),
                    sourceType = KnowledgeTripleEntity.SOURCE_USER_TAUGHT,
                    sourceUrl = "local://$sourceLabel",
                    sourceTitle = cleanTitle,
                    evidenceSentence = t.evidenceSentence
                )
                if (inserted != null) saved++
            }
            dao.upsertDocument(
                SourceDocumentEntity(
                    url = "local://${cleanTitle.lowercase().replace(Regex("[^a-z0-9]+"), "-")}-${System.currentTimeMillis()}",
                    title = cleanTitle,
                    domain = "local-training",
                    cleanText = rawText.take(8000),
                    extractedTriplesCount = saved,
                    outboundLinksCount = 0
                )
            )
            appendLog("TRAINED", "Parsed $saved symbolic facts from '$cleanTitle'")
            saved
        }

    private suspend fun enqueueTopicDiscovery(topic: String, depth: Int, discoveredFrom: String): Int {
        val encoded = URLEncoder.encode(topic, "UTF-8")
        val apiUrl = "https://en.wikipedia.org/w/api.php?action=opensearch&search=$encoded&limit=4&namespace=0&format=json"
        return try {
            val body = executeGet(apiUrl) ?: return 0
            val jsonArray = JSONArray(body)
            val titles = jsonArray.optJSONArray(1) ?: return 0
            val urls = jsonArray.optJSONArray(3) ?: return 0
            var added = 0
            for (i in 0 until minOf(titles.length(), urls.length())) {
                val title = titles.optString(i).trim()
                val url = urls.optString(i).trim()
                if (title.isNotEmpty() && url.startsWith("https://")) {
                    val existing = dao.getFrontierItem(url)
                    if (existing == null) {
                        dao.insertFrontierIfAbsent(
                            CrawlFrontierEntity(
                                url = url,
                                topicLabel = title,
                                priority = (1.0f - i * 0.15f - depth * 0.2f).coerceIn(0.1f, 1.0f),
                                depth = depth,
                                discoveredFrom = discoveredFrom
                            )
                        )
                        added++
                    }
                }
            }
            if (added > 0) {
                appendLog("DISCOVER", "Queued $added web sources for '$topic'")
            }
            added
        } catch (e: Exception) {
            appendLog("ERROR", "Discovery failed for '$topic': ${e.message ?: "network error"}")
            0
        }
    }

    private suspend fun crawlFrontierItem(item: CrawlFrontierEntity): WebLearnOutcome {
        _state.update {
            it.copy(
                activeTopic = item.topicLabel,
                activeUrl = item.url,
                lastError = null
            )
        }
        appendLog("SCRAPE", "Fetching ${item.topicLabel} (${extractDomain(item.url)})")

        return try {
            val html = executeGet(item.url)
            if (html.isNullOrBlank()) {
                dao.updateFrontierStatus(item.url, CrawlFrontierEntity.STATUS_FAILED)
                appendLog("ERROR", "Empty response from ${item.url}")
                return WebLearnOutcome(0, 0, 0, null, emptyList(), "Empty HTTP response")
            }

            val doc = Jsoup.parse(html, item.url)
            // Remove boilerplate before text extraction
            doc.select("script, style, nav, footer, header, aside, sup.reference, .mw-editsection, .navbox, .infobox, table").remove()

            val rawTitle = doc.selectFirst("h1")?.text()?.trim()
                ?.ifBlank { doc.title().substringBefore(" - Wikipedia").trim() }
                ?: item.topicLabel

            val paragraphs = doc.select("p")
                .map { it.text().trim() }
                .filter { it.length >= 45 && !it.startsWith("Coordinates:") }
                .take(28)

            val cleanText = paragraphs.joinToString(" ")
            val extracted = TextParser.extractTriples(
                text = cleanText,
                defaultTopicSubject = rawTitle,
                maxTriples = 35
            )

            var savedCount = 0
            for (t in extracted) {
                val saved = graphEngine.upsertTriple(
                    subject = t.subject,
                    predicate = t.predicate,
                    obj = t.obj,
                    confidence = t.confidence,
                    sourceType = KnowledgeTripleEntity.SOURCE_WEB_SCRAPE,
                    sourceUrl = item.url,
                    sourceTitle = rawTitle,
                    evidenceSentence = t.evidenceSentence
                )
                if (saved != null) savedCount++
            }

            // Discover new outbound links for autonomous exploration (bounded by Settings crawlDepth)
            var linksQueued = 0
            if (item.depth < maxCrawlDepth.coerceIn(1, 3)) {
                val candidateLinks = doc.select("p a[href]")
                    .mapNotNull { el ->
                        val absUrl = el.absUrl("href").substringBefore("#")
                        val label = el.text().trim()
                        if (isAllowedOutboundUrl(absUrl) && label.length in 3..45) {
                            absUrl to label
                        } else null
                    }
                    .distinctBy { it.first }
                    .take(5)

                for ((linkUrl, linkLabel) in candidateLinks) {
                    if (dao.getFrontierItem(linkUrl) == null) {
                        dao.insertFrontierIfAbsent(
                            CrawlFrontierEntity(
                                url = linkUrl,
                                topicLabel = linkLabel,
                                priority = (0.75f - (item.depth + 1) * 0.2f).coerceAtLeast(0.15f),
                                depth = item.depth + 1,
                                discoveredFrom = rawTitle
                            )
                        )
                        linksQueued++
                    }
                }
            }

            dao.upsertDocument(
                SourceDocumentEntity(
                    url = item.url,
                    title = rawTitle,
                    domain = extractDomain(item.url),
                    cleanText = cleanText.take(8000),
                    extractedTriplesCount = savedCount,
                    outboundLinksCount = linksQueued
                )
            )

            // Distill key learned facts into memory_bank for durable recall
            if (savedCount >= 2) {
                val snippet = extracted.take(4).joinToString("; ") {
                    "${it.subject} ${it.predicate.replace('_', ' ')} ${it.obj}"
                }
                graphEngine.retainInMemoryBank(
                    title = rawTitle,
                    content = snippet,
                    tags = extracted.take(3).joinToString(", ") { it.obj },
                    category = MemoryBankEntryEntity.CATEGORY_WEB_DISTILLATE,
                    importance = 0.78f,
                    pinned = false,
                    sourceUrl = item.url,
                    retainedTarget = memoryTarget,
                    memoryBankLimit = memoryBankLimit
                )
            }

            graphEngine.enforceCapacityLimits(
                maxTriplesCapacity = maxTriplesCapacity,
                maxDocumentsCapacity = maxDocumentsCapacity,
                memoryBankLimit = memoryBankLimit
            )

            dao.updateFrontierStatus(item.url, CrawlFrontierEntity.STATUS_CRAWLED)

            _state.update {
                it.copy(
                    pagesCrawledSession = it.pagesCrawledSession + 1,
                    factsLearnedSession = it.factsLearnedSession + savedCount
                )
            }
            appendLog(
                "LEARNED",
                "$rawTitle: +$savedCount symbolic facts, +$linksQueued new links discovered"
            )

            WebLearnOutcome(
                crawledPages = 1,
                learnedTriples = savedCount,
                discoveredLinks = linksQueued,
                primaryTitle = rawTitle,
                sourceUrls = listOf(item.url)
            )
        } catch (e: Exception) {
            dao.updateFrontierStatus(item.url, CrawlFrontierEntity.STATUS_FAILED)
            val msg = e.message ?: "Network error"
            _state.update { it.copy(lastError = msg) }
            appendLog("ERROR", "Failed ${item.topicLabel}: $msg")
            WebLearnOutcome(0, 0, 0, null, emptyList(), msg)
        }
    }

    private suspend fun fetchDuckDuckGoInstantAnswer(query: String): WebLearnOutcome {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
        return try {
            val raw = executeGet(url) ?: return WebLearnOutcome(0, 0, 0, null, emptyList())
            val json = JSONObject(raw)
            val heading = json.optString("Heading").ifBlank { query }
            val abstractText = json.optString("AbstractText").trim()
            val abstractUrl = json.optString("AbstractURL").trim()
            if (abstractText.isBlank()) {
                return WebLearnOutcome(0, 0, 0, null, emptyList(), "No instant answer found")
            }

            val extracted = TextParser.extractTriples(
                text = abstractText,
                defaultTopicSubject = heading,
                maxTriples = 15
            )
            var saved = 0
            for (t in extracted) {
                if (graphEngine.upsertTriple(
                        subject = t.subject,
                        predicate = t.predicate,
                        obj = t.obj,
                        confidence = t.confidence,
                        sourceType = KnowledgeTripleEntity.SOURCE_WEB_SCRAPE,
                        sourceUrl = abstractUrl.ifBlank { url },
                        sourceTitle = heading,
                        evidenceSentence = t.evidenceSentence
                    ) != null
                ) {
                    saved++
                }
            }
            if (abstractUrl.isNotBlank()) {
                dao.upsertDocument(
                    SourceDocumentEntity(
                        url = abstractUrl,
                        title = heading,
                        domain = extractDomain(abstractUrl),
                        cleanText = abstractText,
                        extractedTriplesCount = saved,
                        outboundLinksCount = 0
                    )
                )
            }
            appendLog("LEARNED", "$heading (DuckDuckGo): +$saved facts")
            WebLearnOutcome(1, saved, 0, heading, listOfNotNull(abstractUrl.ifBlank { null }))
        } catch (e: Exception) {
            WebLearnOutcome(0, 0, 0, null, emptyList(), e.message)
        }
    }

    private fun executeGet(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "TabulaSymbolicAI/1.0 (Educational Non-LLM Knowledge Graph)")
            .header("Accept", "text/html,application/json;q=0.9,*/*;q=0.8")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            return response.body?.string()
        }
    }

    private fun isAllowedOutboundUrl(url: String): Boolean {
        if (!url.startsWith("https://")) return false
        if (url.contains("en.wikipedia.org/wiki/")) {
            val slug = url.substringAfter("/wiki/")
            if (slug.contains(":")) return false // Skip File:, Special:, Category:, Help:
            return slug.length in 2..65
        }
        return false
    }

    private fun extractDomain(url: String): String {
        return try {
            URI(url).host?.removePrefix("www.") ?: "web"
        } catch (_: Exception) {
            "web"
        }
    }

    private fun cleanQueryForSearch(query: String): String {
        return query
            .replace(
                Regex(
                    "^(?:what is|what are|who is|who was|who invented|who created|where is|define|explain|tell me about|study|learn about|research|search for)\\s+",
                    RegexOption.IGNORE_CASE
                ),
                ""
            )
            .trimEnd('?', '.', '!')
            .trim()
            .ifBlank { query }
    }

    companion object {
        private val DEFAULT_CURIOSITY_SEEDS = listOf(
            "Artificial intelligence",
            "Knowledge graph",
            "Photosynthesis",
            "Solar System",
            "Alan Turing",
            "Quantum computing",
            "Symbolic artificial intelligence",
            "DNA"
        )
    }
}
