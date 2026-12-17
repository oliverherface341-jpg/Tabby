package com.example.engine

import com.example.data.db.KnowledgeTripleEntity
import com.example.data.db.MemoryBankEntryEntity
import java.util.Locale

enum class StudyTopicMode(val label: String) {
    ALL("All Facts"),
    WEAK_FACTS("Needs Review"),
    MEMORY_BANK("Memory Bank"),
    BY_CONCEPT("By Topic")
}

data class QuizQuestion(
    val id: String,
    val prompt: String,
    val correctAnswer: String,
    val options: List<String>,
    val hint: String,
    val explanation: String,
    val sourceTripleId: Long? = null,
    val sourceMemoryId: Long? = null,
    val subjectTag: String = ""
)

object StudyQuizEngine {

    fun extractTopTopics(triples: List<KnowledgeTripleEntity>, limit: Int = 8): List<Pair<String, String>> {
        return triples
            .groupBy { it.subjectKey }
            .values
            .sortedByDescending { it.size }
            .take(limit)
            .map { group -> group.first().subjectKey to group.first().subjectDisplay }
    }

    fun generateDeck(
        triples: List<KnowledgeTripleEntity>,
        memories: List<MemoryBankEntryEntity>,
        mode: StudyTopicMode,
        selectedConceptKey: String? = null,
        maxQuestions: Int = 12
    ): List<QuizQuestion> {
        val candidateTriples = when (mode) {
            StudyTopicMode.ALL -> triples.sortedByDescending { it.confidence * 0.5f + it.reinforcementCount * 0.1f }
            StudyTopicMode.WEAK_FACTS -> triples
                .filter { it.confidence < 0.78f || it.contradictionCount > 0 || it.reinforcementCount <= 1 }
                .sortedBy { it.confidence }
                .ifEmpty { triples.sortedBy { it.confidence } }
            StudyTopicMode.BY_CONCEPT -> if (!selectedConceptKey.isNullOrBlank()) {
                triples.filter { it.subjectKey == selectedConceptKey || it.objectKey == selectedConceptKey }
            } else {
                triples
            }
            StudyTopicMode.MEMORY_BANK -> emptyList()
        }

        val allObjectPool = triples
            .flatMap { listOf(it.objectDisplay, it.subjectDisplay) }
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinctBy { it.lowercase(Locale.US) }

        val questions = mutableListOf<QuizQuestion>()

        // Triple-based study questions
        if (mode != StudyTopicMode.MEMORY_BANK) {
            for (t in candidateTriples.take(maxQuestions * 2)) {
                val cleanPred = formatPredicateQuestion(t.predicate)
                val prompt = "What $cleanPred ${t.subjectDisplay}?"
                    .let {
                        if (t.predicate in listOf("is_a", "defined_as", "located_in", "part_of", "created_by", "used_for", "contains", "causes")) {
                            "Complete the fact: ${t.subjectDisplay} ${t.predicate.replace('_', ' ')} ___?"
                        } else {
                            "In Tabula's graph, ${t.subjectDisplay} ${t.predicate.replace('_', ' ')} what?"
                        }
                    }

                val distractors = allObjectPool
                    .filter {
                        !it.equals(t.objectDisplay, ignoreCase = true) &&
                            !it.equals(t.subjectDisplay, ignoreCase = true)
                    }
                    .shuffled()
                    .take(3)

                val options = (listOf(t.objectDisplay) + distractors).shuffled()
                val sourceHint = when (t.sourceType) {
                    KnowledgeTripleEntity.SOURCE_USER_TAUGHT -> "Taught directly by you"
                    KnowledgeTripleEntity.SOURCE_PEER_P2P -> "Learned from a peer node"
                    KnowledgeTripleEntity.SOURCE_INFERRED -> "Deduced by a logic rule"
                    else -> t.sourceTitle.ifBlank { "Web Study" }
                }

                questions += QuizQuestion(
                    id = "t_${t.id}",
                    prompt = prompt,
                    correctAnswer = t.objectDisplay,
                    options = options,
                    hint = "Predicate: ${t.predicate.replace('_', ' ')} • Source: $sourceHint",
                    explanation = t.evidenceSentence.ifBlank {
                        "${t.subjectDisplay} ${t.predicate.replace('_', ' ')} ${t.objectDisplay}."
                    },
                    sourceTripleId = t.id,
                    sourceMemoryId = null,
                    subjectTag = t.subjectDisplay
                )
            }
        }

        // Memory-bank active recall questions
        if (mode == StudyTopicMode.MEMORY_BANK || (mode == StudyTopicMode.ALL && questions.size < maxQuestions)) {
            val memPool = memories.map { it.content.take(90).trim() }.filter { it.isNotBlank() }.distinct()
            for (mem in memories.take(maxQuestions)) {
                val answerSnippet = mem.content.lineSequence().firstOrNull()?.take(90)?.trim().orEmpty()
                if (answerSnippet.isBlank()) continue
                val distractors = memPool
                    .filter { !it.equals(answerSnippet, ignoreCase = true) }
                    .shuffled()
                    .take(3)
                val options = (listOf(answerSnippet) + distractors).shuffled()
                questions += QuizQuestion(
                    id = "m_${mem.id}",
                    prompt = "Memory Bank Recall: What did Tabula retain about \"${mem.title}\"?",
                    correctAnswer = answerSnippet,
                    options = options,
                    hint = "Category: ${mem.category} • Tags: ${mem.tags.ifBlank { "general" }}",
                    explanation = mem.content,
                    sourceTripleId = null,
                    sourceMemoryId = mem.id,
                    subjectTag = mem.title
                )
            }
        }

        return questions.distinctBy { it.id }.shuffled().take(maxQuestions)
    }

    private fun formatPredicateQuestion(predicate: String): String = when (predicate) {
        "has_capital" -> "is the capital of"
        "created_by" -> "was created by"
        "located_in" -> "is located in"
        else -> predicate.replace('_', ' ')
    }
}
