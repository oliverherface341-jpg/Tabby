package com.example.engine

import com.example.data.db.ChatMessageEntity
import com.example.data.db.KnowledgeTripleEntity
import com.example.data.db.TabulaDao
import kotlinx.coroutines.flow.first
import java.util.Locale

data class ReasoningReply(
    val answerText: String,
    val reasoningTrace: String,
    val supportingTripleIds: List<Long>,
    val sourceUrls: List<String>,
    val confidence: Float
)

class SymbolicReasoningEngine(
    private val dao: TabulaDao,
    private val graphEngine: KnowledgeGraphEngine,
    private val webLearner: AutonomousWebLearner
) {
    suspend fun processUserMessage(
        rawInput: String,
        autoWebLearnOnUnknown: Boolean = true,
        inferenceHops: Int = 2
    ): ReasoningReply {
        val input = rawInput.trim()
        if (input.isEmpty()) {
            return ReasoningReply(
                answerText = "Enter a question, a fact to teach (e.g., \"Teach: Rust is a systems programming language\"), or a topic to study from the web.",
                reasoningTrace = "Intent: EMPTY_INPUT",
                supportingTripleIds = emptyList(),
                sourceUrls = emptyList(),
                confidence = 1f
            )
        }

        // 1. Deterministic symbolic math evaluation
        val mathResult = TextParser.tryEvaluateArithmetic(input)
        if (mathResult != null) {
            val formatted = if (mathResult % 1.0 == 0.0) {
                mathResult.toLong().toString()
            } else {
                String.format(Locale.US, "%.4f", mathResult).trimEnd('0').trimEnd('.')
            }
            return ReasoningReply(
                answerText = "Computed symbolically: $formatted",
                reasoningTrace = "Intent: SYMBOLIC_ARITHMETIC\nEvaluator: Recursive-descent parser (no LLM)",
                supportingTripleIds = emptyList(),
                sourceUrls = emptyList(),
                confidence = 0.99f
            )
        }

        // 2. Direct Teaching Command ("Teach: ...", "Remember that ...", "Learn: ...")
        if (TEACH_PREFIX.containsMatchIn(input)) {
            val payload = input.replaceFirst(TEACH_PREFIX, "").trim()
            val parsed = TextParser.extractTriples(payload, maxTriples = 10)
            if (parsed.isNotEmpty()) {
                val savedIds = mutableListOf<Long>()
                val traceLines = mutableListOf("Intent: DIRECT_TEACHING", "Extracted symbolic triples:")
                for (p in parsed) {
                    val saved = graphEngine.upsertTriple(
                        subject = p.subject,
                        predicate = p.predicate,
                        obj = p.obj,
                        confidence = 0.92f,
                        sourceType = KnowledgeTripleEntity.SOURCE_USER_TAUGHT,
                        sourceUrl = "local://user_teaching",
                        sourceTitle = "Direct User Training",
                        evidenceSentence = p.evidenceSentence
                    )
                    if (saved != null) {
                        savedIds += saved.id
                        traceLines += "  + (${saved.subjectDisplay}) --[${saved.predicate}]--> (${saved.objectDisplay}) [${(saved.confidence * 100).toInt()}%]"
                    }
                }
                val summary = parsed.joinToString("\n") {
                    "• ${it.subject} → ${it.predicate.replace('_', ' ')} → ${it.obj}"
                }
                return ReasoningReply(
                    answerText = "Learned ${savedIds.size} new symbolic fact(s) directly into my Knowledge Graph:\n$summary",
                    reasoningTrace = traceLines.joinToString("\n"),
                    supportingTripleIds = savedIds,
                    sourceUrls = emptyList(),
                    confidence = 0.92f
                )
            } else {
                return ReasoningReply(
                    answerText = "I couldn't parse a Subject–Predicate–Object relation from \"$payload\". Try phrasing it like: \"Teach: Photosynthesis is a process used by plants\" or use the Train tab.",
                    reasoningTrace = "Intent: DIRECT_TEACHING\nParse: 0 triples matched syntactic templates",
                    supportingTripleIds = emptyList(),
                    sourceUrls = emptyList(),
                    confidence = 0.35f
                )
            }
        }

        // 2b. Logic Rule Teaching Command ("Rule: if X part_of Y and Y located_in Z then X located_in Z" or "Rule: part_of + located_in -> located_in")
        if (RULE_PREFIX.containsMatchIn(input)) {
            val payload = input.replaceFirst(RULE_PREFIX, "").trim()
            val parsedRule = parseRuleSyntax(payload)
            if (parsedRule != null) {
                val (p1, p2, conc) = parsedRule
                val ruleName = "${p1.replace('_', ' ')} + ${p2.replace('_', ' ')} -> ${conc.replace('_', ' ')}"
                graphEngine.addLogicRule(
                    ruleName = ruleName,
                    premise1Predicate = p1,
                    premise2Predicate = p2,
                    conclusionPredicate = conc
                )
                return ReasoningReply(
                    answerText = "Added custom symbolic rule:\nIF (?X) --[$p1]--> (?Y) AND (?Y) --[$p2]--> (?Z)\nTHEN (?X) --[$conc]--> (?Z)",
                    reasoningTrace = "Intent: LOGIC_RULE_CREATE\nRule: $ruleName\nStatus: Enabled for multi-hop inference",
                    supportingTripleIds = emptyList(),
                    sourceUrls = emptyList(),
                    confidence = 0.96f
                )
            } else {
                return ReasoningReply(
                    answerText = "Couldn't parse that logic rule. Try: \"Rule: part_of + located_in -> located_in\" or open Train → Logic Rules.",
                    reasoningTrace = "Intent: LOGIC_RULE_CREATE\nParse: Invalid rule syntax",
                    supportingTripleIds = emptyList(),
                    sourceUrls = emptyList(),
                    confidence = 0.35f
                )
            }
        }

        // 3. Explicit Web Study Command ("Study ...", "Research ...", "Crawl https://...")
        if (STUDY_PREFIX.containsMatchIn(input) || input.startsWith("https://", ignoreCase = true)) {
            val target = input.replaceFirst(STUDY_PREFIX, "").trim()
            val outcome = webLearner.learnAboutQuery(target)
            if (outcome.learnedTriples > 0) {
                val queryResult = graphEngine.queryGraph(target)
                return synthesizeKnowledgeAnswer(
                    query = target,
                    graphResult = queryResult,
                    webOutcome = outcome,
                    wasAutoLearned = true
                )
            } else {
                return ReasoningReply(
                    answerText = outcome.errorMessage
                        ?: "I crawled the web for \"$target\" but couldn't extract structured facts. Try another topic or paste an article in the Train tab.",
                    reasoningTrace = "Intent: WEB_STUDY\nTarget: $target\nPages crawled: ${outcome.crawledPages}, Facts learned: 0",
                    supportingTripleIds = emptyList(),
                    sourceUrls = outcome.sourceUrls,
                    confidence = 0.25f
                )
            }
        }

        // 4. Greetings & Meta / Self-Inspection
        val lower = input.lowercase(Locale.US).trimEnd('?', '!', '.')
        if (lower in GREETINGS) {
            val metrics = graphEngine.metricsFlow.first()
            val greetingText = if (metrics.tripleCount == 0) {
                "Hello! I am Tabula — a non-LLM symbolic AI currently at Tabula Rasa (0 facts). Ask me about any topic to watch me crawl the web and learn it from scratch, or teach me directly with \"Teach: X is Y\"."
            } else {
                "Hello! I am currently at the ${metrics.stage.label} stage with ${metrics.nodeCount} concept nodes and ${metrics.tripleCount} symbolic facts across ${metrics.documentCount} crawled sources. What should we explore or reason about?"
            }
            return ReasoningReply(
                answerText = greetingText,
                reasoningTrace = "Intent: GREETING_SELF_STATE\nStage: ${metrics.stage.label}\nNodes: ${metrics.nodeCount}, Triples: ${metrics.tripleCount}",
                supportingTripleIds = emptyList(),
                sourceUrls = emptyList(),
                confidence = 0.98f
            )
        }

        if (lower.contains("who are you") || lower.contains("what do you know") || lower == "status" || lower == "brain status") {
            val metrics = graphEngine.metricsFlow.first()
            val topNodes = dao.getAllNodesSnapshot().take(6).joinToString(", ") { it.displayName }
            val body = buildString {
                append("I am a non-LLM symbolic AI assistant powered by a local Knowledge Graph and autonomous web scraper.\n\n")
                append("• Stage: ${metrics.stage.label} (${metrics.stage.description})\n")
                append("• Memory: ${metrics.nodeCount} concepts, ${metrics.tripleCount} symbolic triples, ${metrics.documentCount} web documents\n")
                if (topNodes.isNotBlank()) {
                    append("• Strongest concepts: $topNodes")
                } else {
                    append("• Strongest concepts: None yet — my graph is a blank slate.")
                }
            }
            return ReasoningReply(
                answerText = body,
                reasoningTrace = "Intent: SELF_INSPECTION\nStage: ${metrics.stage.label}\nAvg Confidence: ${(metrics.avgConfidence * 100).toInt()}%",
                supportingTripleIds = emptyList(),
                sourceUrls = emptyList(),
                confidence = 0.98f
            )
        }

        // 5. Symbolic Graph Query + BM25 Evidence Retrieval
        var graphResult = graphEngine.queryGraph(input, maxHops = inferenceHops)
        var webOutcome: WebLearnOutcome? = null
        var autoLearned = false

        // 6. Curiosity-Driven Autonomous Self-Teaching when graph lacks facts
        if (graphResult.directTriples.isEmpty() && autoWebLearnOnUnknown) {
            webOutcome = webLearner.learnAboutQuery(input)
            if (webOutcome.learnedTriples > 0) {
                autoLearned = true
                graphResult = graphEngine.queryGraph(input, maxHops = inferenceHops)
            }
        }

        return synthesizeKnowledgeAnswer(
            query = input,
            graphResult = graphResult,
            webOutcome = webOutcome,
            wasAutoLearned = autoLearned
        )
    }

    private suspend fun synthesizeKnowledgeAnswer(
        query: String,
        graphResult: GraphQueryResult,
        webOutcome: WebLearnOutcome?,
        wasAutoLearned: Boolean
    ): ReasoningReply {
        val keywords = TextParser.tokenizeKeywords(query)
        val docs = dao.getAllDocumentsSnapshot()

        // BM25 ranking over crawled sentence evidence
        val topSentences = docs
            .flatMap { doc ->
                TextParser.splitSentences(doc.cleanText).map { sentence ->
                    Triple(sentence, TextParser.bm25Score(keywords, sentence), doc.url)
                }
            }
            .filter { it.second > 0.35 }
            .sortedByDescending { it.second }
            .take(2)

        // Recall matching entries from persistent memory_bank
        val memories = dao.getMemoryBankSnapshot()
        val matchedMemories = memories
            .map { entry ->
                val score = TextParser.bm25Score(keywords, "${entry.title} ${entry.tags} ${entry.content}")
                entry to score
            }
            .filter { it.second > 0.30 }
            .sortedByDescending { it.second + it.first.importanceScore }
            .take(2)

        if (graphResult.directTriples.isEmpty() &&
            graphResult.inferredFacts.isEmpty() &&
            topSentences.isEmpty() &&
            matchedMemories.isEmpty()
        ) {
            val failDetail = webOutcome?.errorMessage?.let { " ($it)" } ?: ""
            return ReasoningReply(
                answerText = "I don't have learned facts for \"$query\" yet$failDetail. Teach me directly (\"Teach: ...\") or run Web Study on a related topic so I can grow my graph.",
                reasoningTrace = "Intent: KNOWLEDGE_QUERY\nGraph hits: 0 triples, Memory Bank hits: 0, BM25 hits: 0\nAuto-web study attempted: $wasAutoLearned",
                supportingTripleIds = emptyList(),
                sourceUrls = webOutcome?.sourceUrls.orEmpty(),
                confidence = 0.15f
            )
        }

        val trace = mutableListOf<String>()
        if (wasAutoLearned && webOutcome != null) {
            trace += "[Curiosity Web Crawl] Learned ${webOutcome.learnedTriples} facts from ${webOutcome.crawledPages} page(s) (${webOutcome.primaryTitle ?: "Web"})"
        }

        val sb = StringBuilder()
        if (wasAutoLearned) {
            sb.append("I didn't know this yet, so I autonomously searched the web and learned ${webOutcome?.learnedTriples ?: 0} new facts:\n\n")
        }

        // Primary definitions & direct facts
        val primaryTopic = graphResult.matchedConcepts.firstOrNull()?.displayName
        val definitions = graphResult.directTriples.filter {
            it.predicate in listOf("is_a", "defined_as", "part_of")
        }.take(3)
        val otherDirect = graphResult.directTriples.filter { it !in definitions }.take(5)

        if (definitions.isNotEmpty()) {
            for (d in definitions) {
                sb.append("${d.subjectDisplay} ${formatPredicate(d.predicate)} ${d.objectDisplay}. ")
                trace += "[Direct Fact] (${d.subjectDisplay}) --[${d.predicate}]--> (${d.objectDisplay}) [${(d.confidence * 100).toInt()}%]"
            }
            sb.append("\n\n")
        } else if (primaryTopic != null && otherDirect.isNotEmpty()) {
            sb.append("From my symbolic memory on $primaryTopic:\n")
        }

        if (otherDirect.isNotEmpty()) {
            for (t in otherDirect) {
                sb.append("• ${t.subjectDisplay} ${formatPredicate(t.predicate)} ${t.objectDisplay}\n")
                trace += "[Direct Fact] (${t.subjectDisplay}) --[${t.predicate}]--> (${t.objectDisplay}) [${(t.confidence * 100).toInt()}%]"
            }
        }

        // Multi-hop symbolic inferences
        if (graphResult.inferredFacts.isNotEmpty()) {
            sb.append("\nInferred Connections (Logic Rules):\n")
            for (inf in graphResult.inferredFacts.take(3)) {
                sb.append("• ${inf.subject} ${formatPredicate(inf.predicate)} ${inf.obj} (via ${inf.viaConcept} • ${inf.ruleName})\n")
                trace += "[Rule: ${inf.ruleName}] ${inf.subject} -> ${inf.viaConcept} --[${inf.predicate}]--> ${inf.obj} [${(inf.confidence * 100).toInt()}%]"
            }
        }

        // Shortest path between two queried concepts
        if (graphResult.shortestPaths.isNotEmpty()) {
            val path = graphResult.shortestPaths.first()
            val chain = path.joinToString(" → ") {
                "(${it.subjectDisplay} ${formatPredicate(it.predicate)} ${it.objectDisplay})"
            }
            sb.append("\nGraph Path Found: $chain\n")
            trace += "[Shortest Path] $chain"
        }

        // Memory Bank Recall (retained across device/Drive)
        if (matchedMemories.isNotEmpty()) {
            val now = System.currentTimeMillis()
            sb.append("\nMemory Bank Recall:\n")
            for ((mem, score) in matchedMemories) {
                dao.recordMemoryRecall(mem.id, now)
                sb.append("• [${mem.title}] ${mem.content}\n")
                trace += "[Memory Bank] '${mem.title}' (${mem.category}, score=${String.format(Locale.US, "%.2f", score)})"
            }
        }

        // BM25 Grounding Excerpt if triples are sparse
        if (graphResult.directTriples.size < 2 && topSentences.isNotEmpty()) {
            sb.append("\nWeb Evidence:\n\"${topSentences.first().first}\"")
            trace += "[BM25 Passage Match] score=${String.format(Locale.US, "%.2f", topSentences.first().second)}"
        }

        val usedTripleIds = (definitions + otherDirect).map { it.id }.distinct() +
            graphResult.inferredFacts.flatMap { it.supportingTripleIds }.distinct()
        val urls = (graphResult.directTriples.mapNotNull { it.sourceUrl.takeIf { u -> u.startsWith("http") } } +
            topSentences.map { it.third }.filter { it.startsWith("http") } +
            webOutcome?.sourceUrls.orEmpty()).distinct().take(3)

        val avgConf = if (graphResult.directTriples.isNotEmpty()) {
            graphResult.directTriples.take(5).map { it.confidence }.average().toFloat()
        } else {
            0.55f
        }

        return ReasoningReply(
            answerText = sb.toString().trim(),
            reasoningTrace = trace.joinToString("\n"),
            supportingTripleIds = usedTripleIds.distinct(),
            sourceUrls = urls,
            confidence = avgConf.coerceIn(0.2f, 0.99f)
        )
    }

    private fun formatPredicate(predicate: String): String = when (predicate) {
        "is_a" -> "is a"
        "defined_as" -> "is defined as"
        "created_by" -> "was created by"
        "located_in" -> "is located in"
        "has_capital" -> "has capital"
        "part_of" -> "is part of"
        "used_for" -> "is used for"
        "consists_of" -> "consists of"
        "occurred_in" -> "occurred in"
        "has_property" -> "has"
        else -> predicate.replace('_', ' ')
    }

    private fun parseRuleSyntax(raw: String): Triple<String, String, String>? {
        val compactMatch = Regex("^([a-zA-Z_ ]+?)\\s*[+&]\\s*([a-zA-Z_ ]+?)\\s*(?:->|=>|then)\\s*([a-zA-Z_ ]+)$", RegexOption.IGNORE_CASE)
            .find(raw.trim())
        if (compactMatch != null) {
            return Triple(
                compactMatch.groupValues[1].trim().lowercase().replace(Regex("\\s+"), "_"),
                compactMatch.groupValues[2].trim().lowercase().replace(Regex("\\s+"), "_"),
                compactMatch.groupValues[3].trim().lowercase().replace(Regex("\\s+"), "_")
            )
        }
        val ifThenMatch = Regex(
            "if\\s+\\S+\\s+([a-zA-Z_]+)\\s+\\S+\\s+and\\s+\\S+\\s+([a-zA-Z_]+)\\s+\\S+\\s+then\\s+\\S+\\s+([a-zA-Z_]+)\\s+\\S+",
            RegexOption.IGNORE_CASE
        ).find(raw.trim())
        if (ifThenMatch != null) {
            return Triple(
                ifThenMatch.groupValues[1].lowercase(),
                ifThenMatch.groupValues[2].lowercase(),
                ifThenMatch.groupValues[3].lowercase()
            )
        }
        return null
    }

    companion object {
        private val TEACH_PREFIX = Regex("^(?:teach|learn|remember that|remember|fact)\\s*[:\\-]\\s*", RegexOption.IGNORE_CASE)
        private val RULE_PREFIX = Regex("^(?:rule|logic rule|deduce)\\s*[:\\-]\\s*", RegexOption.IGNORE_CASE)
        private val STUDY_PREFIX = Regex("^(?:study|research|crawl|learn about|search web for)\\s+", RegexOption.IGNORE_CASE)
        private val GREETINGS = setOf("hi", "hello", "hey", "greetings", "yo", "good morning", "good evening")
    }
}

