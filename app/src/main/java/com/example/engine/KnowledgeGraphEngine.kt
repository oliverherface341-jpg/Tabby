package com.example.engine

import com.example.data.db.ChatMessageEntity
import com.example.data.db.ConceptNodeEntity
import com.example.data.db.CrawlFrontierEntity
import com.example.data.db.DismissedConflictEntity
import com.example.data.db.KnowledgeTripleEntity
import com.example.data.db.LogicRuleEntity
import com.example.data.db.MemoryBankEntryEntity
import com.example.data.db.SourceDocumentEntity
import com.example.data.db.TabulaDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlin.math.min

enum class BrainStage(
    val label: String,
    val minTriples: Int,
    val nextThreshold: Int,
    val description: String
) {
    TABULA_RASA("Tabula Rasa", 0, 1, "Blank symbolic slate — teach a fact or crawl the web to awaken."),
    SEEDLING("Seedling", 1, 25, "Forming initial concept nodes and basic symbolic links."),
    APPRENTICE("Apprentice", 25, 100, "Connecting multi-hop relationships across topics."),
    SCHOLAR("Scholar", 100, 300, "Capable of transitive inference and cross-domain retrieval."),
    FUNCTIONAL_AI("Functional AI", 300, 300, "Rich symbolic memory with active autonomous reasoning.");

    companion object {
        fun fromTripleCount(count: Int): BrainStage = when {
            count <= 0 -> TABULA_RASA
            count < 25 -> SEEDLING
            count < 100 -> APPRENTICE
            count < 300 -> SCHOLAR
            else -> FUNCTIONAL_AI
        }
    }
}

data class BrainMetrics(
    val nodeCount: Int = 0,
    val tripleCount: Int = 0,
    val documentCount: Int = 0,
    val pendingFrontierCount: Int = 0,
    val avgConfidence: Float = 0f,
    val stage: BrainStage = BrainStage.TABULA_RASA,
    val progressToNextStage: Float = 0f
)

data class InferredFact(
    val subject: String,
    val predicate: String,
    val obj: String,
    val viaConcept: String,
    val confidence: Float,
    val supportingTripleIds: List<Long>,
    val ruleName: String = "Transitive Rule"
)

data class GraphQueryResult(
    val matchedConcepts: List<ConceptNodeEntity>,
    val directTriples: List<KnowledgeTripleEntity>,
    val inferredFacts: List<InferredFact>,
    val shortestPaths: List<List<KnowledgeTripleEntity>>
)

data class KnowledgeConflict(
    val conflictKey: String,
    val subjectDisplay: String,
    val predicate: String,
    val reason: String,
    val candidates: List<KnowledgeTripleEntity>,
    val isSingleFlagged: Boolean = false
)

data class RuleMaterializationOutcome(
    val firedRuleCount: Int,
    val newFactsCreated: Int
)

class KnowledgeGraphEngine(private val dao: TabulaDao) {

    val allNodesFlow: Flow<List<ConceptNodeEntity>> = dao.observeAllNodes()
    val allTriplesFlow: Flow<List<KnowledgeTripleEntity>> = dao.observeAllTriples()
    val allDocumentsFlow: Flow<List<SourceDocumentEntity>> = dao.observeAllDocuments()
    val frontierFlow: Flow<List<CrawlFrontierEntity>> = dao.observeFrontier()
    val chatMessagesFlow: Flow<List<ChatMessageEntity>> = dao.observeChatMessages()
    val memoryBankFlow: Flow<List<MemoryBankEntryEntity>> = dao.observeMemoryBank()
    val logicRulesFlow: Flow<List<LogicRuleEntity>> = dao.observeLogicRules()
    val dismissedConflictsFlow: Flow<List<DismissedConflictEntity>> = dao.observeDismissedConflicts()

    val metricsFlow: Flow<BrainMetrics> = combine(
        allNodesFlow,
        allTriplesFlow,
        allDocumentsFlow,
        frontierFlow
    ) { nodes, triples, docs, frontier ->
        val count = triples.size
        val stage = BrainStage.fromTripleCount(count)
        val progress = if (stage == BrainStage.FUNCTIONAL_AI) {
            1f
        } else {
            val span = (stage.nextThreshold - stage.minTriples).coerceAtLeast(1)
            ((count - stage.minTriples).toFloat() / span.toFloat()).coerceIn(0f, 1f)
        }
        val avgConf = if (triples.isEmpty()) 0f else triples.map { it.confidence }.average().toFloat()
        BrainMetrics(
            nodeCount = nodes.size,
            tripleCount = count,
            documentCount = docs.size,
            pendingFrontierCount = frontier.count { it.status == CrawlFrontierEntity.STATUS_PENDING },
            avgConfidence = avgConf,
            stage = stage,
            progressToNextStage = progress
        )
    }

    suspend fun ensureDefaultLogicRules() {
        if (dao.getLogicRuleCount() > 0) return
        val now = System.currentTimeMillis()
        val starters = listOf(
            LogicRuleEntity(
                ruleName = "Taxonomy Inheritance",
                premise1Predicate = "is_a",
                premise2Predicate = "is_a",
                conclusionPredicate = "is_a",
                confidenceFactor = 0.90f,
                enabled = true,
                builtin = true,
                createdAt = now
            ),
            LogicRuleEntity(
                ruleName = "Part Containment Location",
                premise1Predicate = "part_of",
                premise2Predicate = "located_in",
                conclusionPredicate = "located_in",
                confidenceFactor = 0.88f,
                enabled = true,
                builtin = true,
                createdAt = now + 1
            ),
            LogicRuleEntity(
                ruleName = "Nested Geography",
                premise1Predicate = "located_in",
                premise2Predicate = "located_in",
                conclusionPredicate = "located_in",
                confidenceFactor = 0.92f,
                enabled = true,
                builtin = true,
                createdAt = now + 2
            ),
            LogicRuleEntity(
                ruleName = "Inherited Purpose",
                premise1Predicate = "is_a",
                premise2Predicate = "used_for",
                conclusionPredicate = "used_for",
                confidenceFactor = 0.84f,
                enabled = true,
                builtin = true,
                createdAt = now + 3
            )
        )
        for (rule in starters) {
            dao.upsertLogicRule(rule)
        }
    }

    suspend fun addLogicRule(
        ruleName: String,
        premise1Predicate: String,
        premise2Predicate: String,
        conclusionPredicate: String,
        confidenceFactor: Float = 0.88f
    ): Long {
        val p1 = normalizePredicate(premise1Predicate)
        val p2 = normalizePredicate(premise2Predicate)
        val conc = normalizePredicate(conclusionPredicate)
        val cleanName = ruleName.trim().ifBlank {
            "${p1.replace('_', ' ')} + ${p2.replace('_', ' ')} -> ${conc.replace('_', ' ')}"
        }.take(64)
        return dao.upsertLogicRule(
            LogicRuleEntity(
                ruleName = cleanName,
                premise1Predicate = p1,
                premise2Predicate = p2,
                conclusionPredicate = conc,
                confidenceFactor = confidenceFactor.coerceIn(0.4f, 0.99f),
                enabled = true,
                builtin = false,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun toggleLogicRule(id: Long, enabled: Boolean) {
        dao.setLogicRuleEnabled(id, enabled)
    }

    suspend fun deleteLogicRule(id: Long) {
        dao.deleteLogicRuleById(id)
    }

    private fun normalizePredicate(raw: String): String =
        raw.lowercase().trim().replace(Regex("\\s+"), "_").ifBlank { "is_a" }

    suspend fun upsertTriple(
        subject: String,
        predicate: String,
        obj: String,
        confidence: Float,
        sourceType: String,
        sourceUrl: String = "",
        sourceTitle: String = "",
        evidenceSentence: String = ""
    ): KnowledgeTripleEntity? {
        val subjDisplay = TextParser.cleanDisplayPhrase(subject)
        val objDisplay = TextParser.cleanDisplayPhrase(obj)
        val subjKey = TextParser.canonicalize(subjDisplay)
        val objKey = TextParser.canonicalize(objDisplay)
        val predKey = predicate.lowercase().trim().replace(Regex("\\s+"), "_")

        if (subjKey.length < 2 || objKey.length < 2 || predKey.isEmpty() || subjKey == objKey) {
            return null
        }

        val now = System.currentTimeMillis()
        val existing = dao.findExactTriple(subjKey, predKey, objKey)
        val savedTriple = if (existing != null) {
            // Hebbian / Bayesian confidence reinforcement
            val boosted = (1f - (1f - existing.confidence) * 0.72f).coerceIn(0.1f, 0.99f)
            val updated = existing.copy(
                confidence = maxOf(boosted, confidence),
                reinforcementCount = existing.reinforcementCount + 1,
                evidenceSentence = existing.evidenceSentence.ifBlank { evidenceSentence },
                sourceUrl = existing.sourceUrl.ifBlank { sourceUrl },
                sourceTitle = existing.sourceTitle.ifBlank { sourceTitle },
                updatedAt = now
            )
            dao.updateTriple(updated)
            updated
        } else {
            // Check functional predicate contradictions (e.g., has_capital, created_by)
            if (predKey in FUNCTIONAL_PREDICATES) {
                val conflicting = dao.findBySubjectAndPredicate(subjKey, predKey)
                for (other in conflicting) {
                    if (other.objectKey != objKey) {
                        val penalized = (other.confidence - 0.14f).coerceAtLeast(0.15f)
                        dao.updateTriple(
                            other.copy(
                                confidence = penalized,
                                contradictionCount = other.contradictionCount + 1,
                                updatedAt = now
                            )
                        )
                    }
                }
            }
            val newEntity = KnowledgeTripleEntity(
                subjectKey = subjKey,
                subjectDisplay = subjDisplay,
                predicate = predKey,
                objectKey = objKey,
                objectDisplay = objDisplay,
                confidence = confidence.coerceIn(0.1f, 0.99f),
                sourceType = sourceType,
                sourceUrl = sourceUrl,
                sourceTitle = sourceTitle,
                evidenceSentence = evidenceSentence,
                createdAt = now,
                updatedAt = now
            )
            val newId = dao.upsertTriple(newEntity)
            newEntity.copy(id = newId)
        }

        // Update both concept nodes
        touchConceptNode(
            canonicalKey = subjKey,
            displayName = subjDisplay,
            predicate = predKey,
            relatedObject = objDisplay,
            snippet = if (predKey in listOf("is_a", "defined_as")) evidenceSentence else "",
            now = now
        )
        touchConceptNode(
            canonicalKey = objKey,
            displayName = objDisplay,
            predicate = predKey,
            relatedObject = subjDisplay,
            snippet = "",
            now = now
        )

        return savedTriple
    }

    private suspend fun touchConceptNode(
        canonicalKey: String,
        displayName: String,
        predicate: String,
        relatedObject: String,
        snippet: String,
        now: Long
    ) {
        val existing = dao.getNodeByKey(canonicalKey)
        if (existing != null) {
            val newMentions = existing.mentionCount + 1
            val newActivation = min(1f, existing.activationScore + 0.08f)
            val updatedCategory = if (existing.category == "concept") {
                TextParser.inferCategory(displayName, listOf(predicate), listOf(relatedObject))
            } else {
                existing.category
            }
            dao.upsertNode(
                existing.copy(
                    mentionCount = newMentions,
                    activationScore = newActivation,
                    category = updatedCategory,
                    summarySnippet = existing.summarySnippet.ifBlank { snippet },
                    updatedAt = now
                )
            )
        } else {
            val category = TextParser.inferCategory(displayName, listOf(predicate), listOf(relatedObject))
            dao.upsertNode(
                ConceptNodeEntity(
                    canonicalName = canonicalKey,
                    displayName = displayName,
                    category = category,
                    activationScore = 0.55f,
                    mentionCount = 1,
                    summarySnippet = snippet,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }
    }

    suspend fun queryGraph(query: String, maxHops: Int = 2): GraphQueryResult {
        val clampedHops = maxHops.coerceIn(1, 3)
        val allNodes = dao.getAllNodesSnapshot()
        val allTriples = dao.getAllTriplesSnapshot()
        if (allNodes.isEmpty() || allTriples.isEmpty()) {
            return GraphQueryResult(emptyList(), emptyList(), emptyList(), emptyList())
        }

        val normalizedQuery = TextParser.canonicalize(query)
        val keywords = TextParser.tokenizeKeywords(query)
        val stemmedKeywords = keywords.map { TextParser.stemToken(it) }.toSet()

        // Rank matching concepts
        val scoredNodes = allNodes.mapNotNull { node ->
            val key = node.canonicalName
            val score = when {
                normalizedQuery == key -> 100.0
                normalizedQuery.contains(key) && key.length >= 3 -> 45.0 + key.length
                key.contains(normalizedQuery) && normalizedQuery.length >= 3 -> 35.0
                else -> {
                    val nodeTokens = key.split(" ").map { TextParser.stemToken(it) }
                    val overlap = nodeTokens.count { it in stemmedKeywords }
                    if (overlap > 0) overlap * 18.0 + node.activationScore * 5.0 else 0.0
                }
            }
            if (score > 0.0) node to score else null
        }.sortedByDescending { it.second }
            .take(5)
            .map { it.first }

        val seedKeys = scoredNodes.map { it.canonicalName }.toSet()

        // 1-hop direct triples
        val directTriples = allTriples
            .filter { it.subjectKey in seedKeys || it.objectKey in seedKeys }
            .sortedByDescending { triple ->
                val subjectBoost = if (triple.subjectKey in seedKeys) 0.25f else 0f
                val predicateBoost = if (triple.predicate in listOf("is_a", "defined_as", "created_by", "located_in")) 0.1f else 0f
                triple.confidence + subjectBoost + predicateBoost
            }
            .take(18)

        // 2-hop rule-driven symbolic inference (enabled when maxHops >= 2)
        val inferred = mutableListOf<InferredFact>()
        if (clampedHops >= 2) {
            val enabledRules = dao.getEnabledLogicRulesSnapshot()
            val outgoingIndex = allTriples.groupBy { it.subjectKey }
            for (node in scoredNodes.take(3)) {
                val firstHops = outgoingIndex[node.canonicalName].orEmpty()
                for (hop1 in firstHops) {
                    val secondHops = outgoingIndex[hop1.objectKey].orEmpty()
                    for (hop2 in secondHops) {
                        if (hop2.objectKey == node.canonicalName) continue

                        // Match custom/built-in If-Then rules first
                        val matchedRules = enabledRules.filter {
                            it.premise1Predicate == hop1.predicate && it.premise2Predicate == hop2.predicate
                        }
                        if (matchedRules.isNotEmpty()) {
                            for (rule in matchedRules) {
                                val alreadyDirect = directTriples.any {
                                    it.subjectKey == node.canonicalName &&
                                        it.predicate == rule.conclusionPredicate &&
                                        it.objectKey == hop2.objectKey
                                }
                                if (!alreadyDirect) {
                                    inferred += InferredFact(
                                        subject = node.displayName,
                                        predicate = rule.conclusionPredicate,
                                        obj = hop2.objectDisplay,
                                        viaConcept = hop1.objectDisplay,
                                        confidence = (hop1.confidence * hop2.confidence * rule.confidenceFactor).coerceIn(0.1f, 0.96f),
                                        supportingTripleIds = listOf(hop1.id, hop2.id),
                                        ruleName = rule.ruleName
                                    )
                                }
                            }
                        } else if (hop1.predicate in listOf("is_a", "part_of", "defined_as", "located_in")) {
                            // General transitive inheritance fallback
                            val alreadyDirect = directTriples.any {
                                it.subjectKey == node.canonicalName &&
                                    it.predicate == hop2.predicate &&
                                    it.objectKey == hop2.objectKey
                            }
                            if (!alreadyDirect) {
                                inferred += InferredFact(
                                    subject = node.displayName,
                                    predicate = hop2.predicate,
                                    obj = hop2.objectDisplay,
                                    viaConcept = hop1.objectDisplay,
                                    confidence = (hop1.confidence * hop2.confidence * 0.88f).coerceIn(0.1f, 0.95f),
                                    supportingTripleIds = listOf(hop1.id, hop2.id),
                                    ruleName = "Transitive ${hop1.predicate.replace('_', ' ')}"
                                )
                            }
                        }
                    }
                }
            }
        }

        // Shortest path discovery if query mentions 2+ concepts
        val shortestPaths = mutableListOf<List<KnowledgeTripleEntity>>()
        if (scoredNodes.size >= 2 && clampedHops >= 2) {
            val path = findShortestPath(
                startKey = scoredNodes[0].canonicalName,
                endKey = scoredNodes[1].canonicalName,
                allTriples = allTriples,
                maxDepth = clampedHops
            )
            if (path.isNotEmpty()) shortestPaths += path
        }

        return GraphQueryResult(
            matchedConcepts = scoredNodes,
            directTriples = directTriples,
            inferredFacts = inferred.distinctBy { "${it.subject}|${it.predicate}|${it.obj}" }.take(6),
            shortestPaths = shortestPaths
        )
    }

    private fun findShortestPath(
        startKey: String,
        endKey: String,
        allTriples: List<KnowledgeTripleEntity>,
        maxDepth: Int = 3
    ): List<KnowledgeTripleEntity> {
        if (startKey == endKey) return emptyList()
        val adjacency = HashMap<String, MutableList<Pair<String, KnowledgeTripleEntity>>>()
        for (t in allTriples) {
            adjacency.getOrPut(t.subjectKey) { mutableListOf() }.add(t.objectKey to t)
            adjacency.getOrPut(t.objectKey) { mutableListOf() }.add(t.subjectKey to t)
        }
        val queue = ArrayDeque<Pair<String, List<KnowledgeTripleEntity>>>()
        val visited = HashSet<String>()
        queue.add(startKey to emptyList())
        visited.add(startKey)

        while (queue.isNotEmpty()) {
            val (current, path) = queue.removeFirst()
            if (path.size >= maxDepth) continue
            for ((neighbor, edge) in adjacency[current].orEmpty()) {
                val nextPath = path + edge
                if (neighbor == endKey) return nextPath
                if (visited.add(neighbor)) {
                    queue.add(neighbor to nextPath)
                }
            }
        }
        return emptyList()
    }

    suspend fun applyFeedback(tripleIds: List<Long>, positive: Boolean) {
        if (tripleIds.isEmpty()) return
        val triples = dao.getTriplesByIds(tripleIds)
        val now = System.currentTimeMillis()
        for (t in triples) {
            val delta = if (positive) 0.11f else -0.16f
            val newConf = (t.confidence + delta).coerceIn(0.08f, 0.99f)
            dao.updateTriple(
                t.copy(
                    confidence = newConf,
                    reinforcementCount = if (positive) t.reinforcementCount + 1 else t.reinforcementCount,
                    contradictionCount = if (!positive) t.contradictionCount + 1 else t.contradictionCount,
                    updatedAt = now
                )
            )
        }
    }

    suspend fun deleteTriple(id: Long) {
        dao.deleteTripleById(id)
    }

    suspend fun materializeLogicRules(maxNewFacts: Int = 25): RuleMaterializationOutcome {
        val rules = dao.getEnabledLogicRulesSnapshot()
        val triples = dao.getAllTriplesSnapshot()
        if (rules.isEmpty() || triples.isEmpty()) return RuleMaterializationOutcome(0, 0)

        val outgoing = triples.groupBy { it.subjectKey }
        val existingSet = triples.mapTo(HashSet()) { "${it.subjectKey}|${it.predicate}|${it.objectKey}" }
        var created = 0
        var firedRules = 0

        for (rule in rules) {
            var ruleFires = 0
            for (hop1 in triples) {
                if (hop1.predicate != rule.premise1Predicate) continue
                val seconds = outgoing[hop1.objectKey].orEmpty()
                for (hop2 in seconds) {
                    if (hop2.predicate != rule.premise2Predicate) continue
                    if (hop1.subjectKey == hop2.objectKey) continue
                    val sig = "${hop1.subjectKey}|${rule.conclusionPredicate}|${hop2.objectKey}"
                    if (sig in existingSet) continue

                    val conf = (hop1.confidence * hop2.confidence * rule.confidenceFactor).coerceIn(0.35f, 0.94f)
                    if (conf < 0.45f) continue

                    val saved = upsertTriple(
                        subject = hop1.subjectDisplay,
                        predicate = rule.conclusionPredicate,
                        obj = hop2.objectDisplay,
                        confidence = conf,
                        sourceType = KnowledgeTripleEntity.SOURCE_INFERRED,
                        sourceUrl = "local://rule/${rule.id}",
                        sourceTitle = "Rule: ${rule.ruleName}",
                        evidenceSentence = "Deduced via '${rule.ruleName}': ${hop1.subjectDisplay} ${hop1.predicate.replace('_', ' ')} ${hop1.objectDisplay}, and ${hop1.objectDisplay} ${hop2.predicate.replace('_', ' ')} ${hop2.objectDisplay}."
                    )
                    if (saved != null) {
                        existingSet.add(sig)
                        created++
                        ruleFires++
                        if (created >= maxNewFacts) break
                    }
                }
                if (created >= maxNewFacts) break
            }
            if (ruleFires > 0) {
                dao.incrementRuleFireCount(rule.id, ruleFires)
                firedRules++
            }
            if (created >= maxNewFacts) break
        }
        return RuleMaterializationOutcome(firedRuleCount = firedRules, newFactsCreated = created)
    }

    suspend fun resolveConflictKeepWinner(conflict: KnowledgeConflict, winnerId: Long) {
        val now = System.currentTimeMillis()
        dao.confirmTripleWinner(winnerId, now)
        for (candidate in conflict.candidates) {
            if (candidate.id != winnerId) {
                dao.deleteTripleById(candidate.id)
            }
        }
        dao.upsertDismissedConflict(DismissedConflictEntity(conflict.conflictKey, now))
    }

    suspend fun resolveConflictKeepBoth(conflict: KnowledgeConflict) {
        val now = System.currentTimeMillis()
        val ids = conflict.candidates.map { it.id }
        if (ids.isNotEmpty()) {
            dao.clearTripleContradictions(ids, now)
        }
        dao.upsertDismissedConflict(DismissedConflictEntity(conflict.conflictKey, now))
    }

    suspend fun dismissFlaggedTriple(tripleId: Long) {
        val now = System.currentTimeMillis()
        dao.confirmTripleWinner(tripleId, now)
        dao.upsertDismissedConflict(DismissedConflictEntity("single|$tripleId", now))
    }

    suspend fun recordQuizOutcome(tripleId: Long?, memoryId: Long?, correct: Boolean) {
        val now = System.currentTimeMillis()
        if (tripleId != null) {
            val existing = dao.getTriplesByIds(listOf(tripleId)).firstOrNull()
            if (existing != null) {
                val delta = if (correct) 0.09f else -0.07f
                dao.updateTriple(
                    existing.copy(
                        confidence = (existing.confidence + delta).coerceIn(0.12f, 0.99f),
                        reinforcementCount = if (correct) existing.reinforcementCount + 1 else existing.reinforcementCount,
                        updatedAt = now
                    )
                )
            }
        }
        if (memoryId != null && correct) {
            dao.recordMemoryRecall(memoryId, now)
        }
    }

    suspend fun saveChatMessage(message: ChatMessageEntity): Long = dao.insertChatMessage(message)

    suspend fun updateMessageFeedback(messageId: Long, feedback: Int) {
        dao.updateMessageFeedback(messageId, feedback)
    }

    suspend fun retainInMemoryBank(
        title: String,
        content: String,
        tags: String,
        category: String,
        importance: Float = 0.78f,
        pinned: Boolean = false,
        sourceUrl: String = "",
        retainedTarget: String = MemoryBankEntryEntity.TARGET_DEVICE,
        memoryBankLimit: Int = 300
    ): Long {
        val cleanTitle = title.trim().ifBlank { "Symbolic Memory" }.take(90)
        val cleanContent = content.trim().take(1200)
        val key = TextParser.canonicalize(cleanTitle).ifBlank { "mem_${System.currentTimeMillis()}" }
        val existing = dao.getMemoryByKey(key)
        val now = System.currentTimeMillis()
        val id = if (existing != null) {
            dao.upsertMemoryEntry(
                existing.copy(
                    content = cleanContent,
                    tags = (existing.tags.split(",") + tags.split(","))
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .distinct()
                        .take(8)
                        .joinToString(", "),
                    importanceScore = maxOf(existing.importanceScore, importance).coerceIn(0.1f, 1f),
                    pinned = existing.pinned || pinned,
                    sourceUrl = existing.sourceUrl.ifBlank { sourceUrl },
                    retainedTarget = retainedTarget,
                    lastRecalledAt = now
                )
            )
        } else {
            dao.upsertMemoryEntry(
                MemoryBankEntryEntity(
                    memoryKey = key,
                    title = cleanTitle,
                    content = cleanContent,
                    tags = tags,
                    category = category,
                    importanceScore = importance.coerceIn(0.1f, 1f),
                    pinned = pinned,
                    sourceUrl = sourceUrl,
                    retainedTarget = retainedTarget,
                    createdAt = now,
                    lastRecalledAt = now
                )
            )
        }
        val currentMemories = dao.getMemoryBankSnapshot()
        if (currentMemories.size > memoryBankLimit) {
            dao.pruneOldestUnpinnedMemories(currentMemories.size - memoryBankLimit)
        }
        return id
    }

    suspend fun consolidateTopFactsToMemoryBank(
        retainedTarget: String,
        memoryBankLimit: Int
    ): Int {
        val allTriples = dao.getAllTriplesSnapshot()
        if (allTriples.isEmpty()) return 0
        val grouped = allTriples
            .filter { it.confidence >= 0.72f }
            .groupBy { it.subjectKey }
            .values
            .sortedByDescending { list -> list.sumOf { it.confidence.toDouble() } }
            .take(15)

        var saved = 0
        for (group in grouped) {
            val subjectName = group.first().subjectDisplay
            val summary = group.take(5).joinToString("; ") {
                "${it.subjectDisplay} ${it.predicate.replace('_', ' ')} ${it.objectDisplay}"
            }
            val tags = group.take(4).joinToString(", ") { it.objectDisplay }
            retainInMemoryBank(
                title = subjectName,
                content = summary,
                tags = tags,
                category = MemoryBankEntryEntity.CATEGORY_CORE_FACT,
                importance = group.maxOf { it.confidence },
                pinned = false,
                sourceUrl = group.firstOrNull { it.sourceUrl.startsWith("http") }?.sourceUrl.orEmpty(),
                retainedTarget = retainedTarget,
                memoryBankLimit = memoryBankLimit
            )
            saved++
        }
        return saved
    }

    suspend fun enforceCapacityLimits(
        maxTriplesCapacity: Int,
        maxDocumentsCapacity: Int,
        memoryBankLimit: Int
    ) {
        val tripleCount = dao.getTripleCount()
        if (tripleCount > maxTriplesCapacity) {
            dao.pruneWeakestTriples(tripleCount - maxTriplesCapacity)
        }
        val docCount = dao.getDocumentCount()
        if (docCount > maxDocumentsCapacity) {
            dao.pruneOldestDocuments(docCount - maxDocumentsCapacity)
        }
        val memCount = dao.getMemoryBankSnapshot().size
        if (memCount > memoryBankLimit) {
            dao.pruneOldestUnpinnedMemories(memCount - memoryBankLimit)
        }
    }

    suspend fun toggleMemoryPinned(id: Long, pinned: Boolean) {
        dao.setMemoryPinned(id, pinned)
    }

    suspend fun deleteMemoryEntry(id: Long) {
        dao.deleteMemoryById(id)
    }

    suspend fun updateAllMemoryTargets(target: String) {
        dao.updateAllMemoryTargets(target)
    }

    suspend fun resetToTabulaRasa(preserveMemoryBank: Boolean = false) {
        dao.clearTriples()
        dao.clearNodes()
        dao.clearDocuments()
        dao.clearFrontier()
        dao.clearChatMessages()
        dao.clearDismissedConflicts()
        if (!preserveMemoryBank) {
            dao.clearMemoryBank()
        }
    }

    fun generatePythonGraphSnapshot(
        nodes: List<ConceptNodeEntity>,
        triples: List<KnowledgeTripleEntity>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("# Tabula Symbolic Knowledge Graph Snapshot (Non-LLM)")
        sb.appendLine("from dataclasses import dataclass, field")
        sb.appendLine("from collections import defaultdict, deque")
        sb.appendLine()
        sb.appendLine("@dataclass")
        sb.appendLine("class FactEdge:")
        sb.appendLine("    subject: str")
        sb.appendLine("    predicate: str")
        sb.appendLine("    obj: str")
        sb.appendLine("    confidence: float = 0.75")
        sb.appendLine("    source: str = 'WEB_SCRAPE'")
        sb.appendLine()
        sb.appendLine("class SymbolicKnowledgeGraph:")
        sb.appendLine("    def __init__(self):")
        sb.appendLine("        self.nodes = set()")
        sb.appendLine("        self.edges = defaultdict(list)")
        sb.appendLine()
        sb.appendLine("    def add_fact(self, subject: str, predicate: str, obj: str, confidence: float = 0.75, source: str = 'WEB_SCRAPE'):")
        sb.appendLine("        s, p, o = subject.lower().strip(), predicate.lower().strip(), obj.lower().strip()")
        sb.appendLine("        self.nodes.update([s, o])")
        sb.appendLine("        for edge in self.edges[s]:")
        sb.appendLine("            if edge.predicate == p and edge.obj == o:")
        sb.appendLine("                edge.confidence = min(0.99, 1.0 - (1.0 - edge.confidence) * 0.72)")
        sb.appendLine("                return edge")
        sb.appendLine("        edge = FactEdge(s, p, o, confidence, source)")
        sb.appendLine("        self.edges[s].append(edge)")
        sb.appendLine("        return edge")
        sb.appendLine()
        sb.appendLine("    def query(self, concept: str, hops: int = 2):")
        sb.appendLine("        q = deque([(concept.lower().strip(), 0)])")
        sb.appendLine("        visited, results = set(), []")
        sb.appendLine("        while q:")
        sb.appendLine("            curr, d = q.popleft()")
        sb.appendLine("            if curr in visited or d >= hops: continue")
        sb.appendLine("            visited.add(curr)")
        sb.appendLine("            for e in self.edges.get(curr, []):")
        sb.appendLine("                results.append(e)")
        sb.appendLine("                q.append((e.obj, d + 1))")
        sb.appendLine("        return results")
        sb.appendLine()
        sb.appendLine("# Live Learned Knowledge (${nodes.size} nodes, ${triples.size} facts)")
        sb.appendLine("kg = SymbolicKnowledgeGraph()")
        for (t in triples.take(40)) {
            val s = t.subjectDisplay.replace("'", "\\'")
            val p = t.predicate.replace("'", "\\'")
            val o = t.objectDisplay.replace("'", "\\'")
            val conf = String.format("%.2f", t.confidence)
            sb.appendLine("kg.add_fact('$s', '$p', '$o', $conf, '${t.sourceType}')")
        }
        if (triples.size > 40) {
            sb.appendLine("# ... +${triples.size - 40} more symbolic facts stored in Room")
        }
        return sb.toString()
    }

    companion object {
        private val FUNCTIONAL_PREDICATES = setOf(
            "has_capital",
            "created_by",
            "occurred_in",
            "born_in",
            "founded_in",
            "headquartered_in"
        )

        fun detectConflicts(
            triples: List<KnowledgeTripleEntity>,
            dismissedKeys: Set<String>
        ): List<KnowledgeConflict> {
            val conflicts = mutableListOf<KnowledgeConflict>()
            val grouped = triples.groupBy { "${it.subjectKey}|${it.predicate}" }

            for ((groupKey, list) in grouped) {
                val sample = list.first()
                val distinctObjects = list.distinctBy { it.objectKey }
                val hasContradictionFlag = list.any { it.contradictionCount > 0 }
                val isFunctional = sample.predicate in FUNCTIONAL_PREDICATES

                if (distinctObjects.size >= 2 && (isFunctional || hasContradictionFlag)) {
                    if (groupKey !in dismissedKeys) {
                        val reason = if (isFunctional) {
                            "Competing values for single-answer relation '${sample.predicate.replace('_', ' ')}'"
                        } else {
                            "Multiple conflicting claims flagged for review"
                        }
                        conflicts += KnowledgeConflict(
                            conflictKey = groupKey,
                            subjectDisplay = sample.subjectDisplay,
                            predicate = sample.predicate,
                            reason = reason,
                            candidates = list.sortedByDescending { it.confidence },
                            isSingleFlagged = false
                        )
                    }
                } else if (groupKey !in dismissedKeys) {
                    for (t in list) {
                        val singleKey = "single|${t.id}"
                        if (t.contradictionCount > 0 && singleKey !in dismissedKeys) {
                            conflicts += KnowledgeConflict(
                                conflictKey = singleKey,
                                subjectDisplay = t.subjectDisplay,
                                predicate = t.predicate,
                                reason = "Flagged ${t.contradictionCount}x during feedback or sync",
                                candidates = listOf(t),
                                isSingleFlagged = true
                            )
                        }
                    }
                }
            }
            return conflicts.sortedByDescending { c ->
                c.candidates.sumOf { it.contradictionCount } * 10 + c.candidates.size
            }
        }
    }
}

