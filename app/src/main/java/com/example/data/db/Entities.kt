package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "concept_nodes",
    indices = [Index(value = ["canonicalName"], unique = true)]
)
data class ConceptNodeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val canonicalName: String,
    val displayName: String,
    val category: String = "concept",
    val activationScore: Float = 0.5f,
    val mentionCount: Int = 1,
    val summarySnippet: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "knowledge_triples",
    indices = [
        Index(value = ["subjectKey", "predicate", "objectKey"], unique = true),
        Index(value = ["subjectKey"]),
        Index(value = ["objectKey"])
    ]
)
data class KnowledgeTripleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subjectKey: String,
    val subjectDisplay: String,
    val predicate: String,
    val objectKey: String,
    val objectDisplay: String,
    val confidence: Float = 0.72f,
    val reinforcementCount: Int = 1,
    val contradictionCount: Int = 0,
    val sourceType: String = SOURCE_WEB_SCRAPE,
    val sourceUrl: String = "",
    val sourceTitle: String = "",
    val evidenceSentence: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val SOURCE_WEB_SCRAPE = "WEB_SCRAPE"
        const val SOURCE_USER_TAUGHT = "USER_TAUGHT"
        const val SOURCE_INFERRED = "INFERRED"
        const val SOURCE_PEER_P2P = "PEER_P2P"
    }
}

@Entity(
    tableName = "source_documents",
    indices = [Index(value = ["url"], unique = true)]
)
data class SourceDocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val title: String,
    val domain: String,
    val cleanText: String,
    val extractedTriplesCount: Int,
    val outboundLinksCount: Int,
    val fetchedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "crawl_frontier")
data class CrawlFrontierEntity(
    @PrimaryKey val url: String,
    val topicLabel: String,
    val priority: Float = 0.5f,
    val depth: Int = 0,
    val status: String = STATUS_PENDING,
    val discoveredFrom: String = "",
    val addedAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_CRAWLED = "CRAWLED"
        const val STATUS_FAILED = "FAILED"
    }
}

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val text: String,
    val reasoningTrace: String = "",
    val supportingTripleIds: String = "",
    val sourceUrls: String = "",
    val confidence: Float = 0f,
    val feedback: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val SENDER_USER = "USER"
        const val SENDER_ASSISTANT = "ASSISTANT"
    }
}

@Entity(
    tableName = "memory_bank",
    indices = [Index(value = ["memoryKey"], unique = true)]
)
data class MemoryBankEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val memoryKey: String,
    val title: String,
    val content: String,
    val tags: String = "",
    val category: String = CATEGORY_CORE_FACT,
    val importanceScore: Float = 0.75f,
    val pinned: Boolean = false,
    val sourceUrl: String = "",
    val retainedTarget: String = TARGET_DEVICE,
    val recallCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val lastRecalledAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val CATEGORY_CORE_FACT = "CORE_FACT"
        const val CATEGORY_EPISODIC_QA = "EPISODIC_QA"
        const val CATEGORY_WEB_DISTILLATE = "WEB_DISTILLATE"
        const val CATEGORY_USER_PINNED = "USER_PINNED"

        const val TARGET_DEVICE = "DEVICE"
        const val TARGET_DRIVE = "DRIVE"
        const val TARGET_BOTH = "BOTH"
    }
}

@Entity(
    tableName = "logic_rules",
    indices = [Index(value = ["premise1Predicate", "premise2Predicate", "conclusionPredicate"], unique = true)]
)
data class LogicRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ruleName: String,
    val premise1Predicate: String,
    val premise2Predicate: String,
    val conclusionPredicate: String,
    val confidenceFactor: Float = 0.88f,
    val enabled: Boolean = true,
    val builtin: Boolean = false,
    val fireCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "dismissed_conflicts")
data class DismissedConflictEntity(
    @PrimaryKey val conflictKey: String,
    val resolvedAt: Long = System.currentTimeMillis()
)

