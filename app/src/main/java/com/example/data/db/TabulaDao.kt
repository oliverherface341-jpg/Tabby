package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TabulaDao {
    // Concept Nodes
    @Query("SELECT * FROM concept_nodes ORDER BY activationScore DESC, mentionCount DESC")
    fun observeAllNodes(): Flow<List<ConceptNodeEntity>>

    @Query("SELECT * FROM concept_nodes ORDER BY activationScore DESC, mentionCount DESC")
    suspend fun getAllNodesSnapshot(): List<ConceptNodeEntity>

    @Query("SELECT * FROM concept_nodes WHERE canonicalName = :key LIMIT 1")
    suspend fun getNodeByKey(key: String): ConceptNodeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNode(node: ConceptNodeEntity): Long

    // Knowledge Triples
    @Query("SELECT * FROM knowledge_triples ORDER BY confidence DESC, updatedAt DESC")
    fun observeAllTriples(): Flow<List<KnowledgeTripleEntity>>

    @Query("SELECT * FROM knowledge_triples ORDER BY confidence DESC, updatedAt DESC")
    suspend fun getAllTriplesSnapshot(): List<KnowledgeTripleEntity>

    @Query(
        "SELECT * FROM knowledge_triples WHERE subjectKey = :subjectKey AND predicate = :predicate AND objectKey = :objectKey LIMIT 1"
    )
    suspend fun findExactTriple(
        subjectKey: String,
        predicate: String,
        objectKey: String
    ): KnowledgeTripleEntity?

    @Query("SELECT * FROM knowledge_triples WHERE subjectKey = :key AND predicate = :predicate")
    suspend fun findBySubjectAndPredicate(
        key: String,
        predicate: String
    ): List<KnowledgeTripleEntity>

    @Query("SELECT * FROM knowledge_triples WHERE subjectKey = :key OR objectKey = :key ORDER BY confidence DESC")
    suspend fun getConnectedTriples(key: String): List<KnowledgeTripleEntity>

    @Query("SELECT * FROM knowledge_triples WHERE id IN (:ids)")
    suspend fun getTriplesByIds(ids: List<Long>): List<KnowledgeTripleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTriple(triple: KnowledgeTripleEntity): Long

    @Update
    suspend fun updateTriple(triple: KnowledgeTripleEntity)

    @Query("DELETE FROM knowledge_triples WHERE id = :id")
    suspend fun deleteTripleById(id: Long)

    // Source Documents
    @Query("SELECT * FROM source_documents ORDER BY fetchedAt DESC")
    fun observeAllDocuments(): Flow<List<SourceDocumentEntity>>

    @Query("SELECT * FROM source_documents ORDER BY fetchedAt DESC")
    suspend fun getAllDocumentsSnapshot(): List<SourceDocumentEntity>

    @Query("SELECT * FROM source_documents WHERE url = :url LIMIT 1")
    suspend fun getDocumentByUrl(url: String): SourceDocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocument(document: SourceDocumentEntity): Long

    // Crawl Frontier
    @Query("SELECT * FROM crawl_frontier ORDER BY CASE WHEN status = 'PENDING' THEN 0 ELSE 1 END, priority DESC, addedAt ASC")
    fun observeFrontier(): Flow<List<CrawlFrontierEntity>>

    @Query("SELECT * FROM crawl_frontier WHERE status = 'PENDING' ORDER BY priority DESC, depth ASC, addedAt ASC LIMIT 1")
    suspend fun popNextPendingFrontier(): CrawlFrontierEntity?

    @Query("SELECT * FROM crawl_frontier WHERE url = :url LIMIT 1")
    suspend fun getFrontierItem(url: String): CrawlFrontierEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFrontierIfAbsent(item: CrawlFrontierEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFrontier(item: CrawlFrontierEntity)

    @Query("UPDATE crawl_frontier SET status = :status WHERE url = :url")
    suspend fun updateFrontierStatus(url: String, status: String)

    // Chat Messages
    @Query("SELECT * FROM chat_messages ORDER BY createdAt ASC, id ASC")
    fun observeChatMessages(): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChatMessage(message: ChatMessageEntity): Long

    @Query("UPDATE chat_messages SET feedback = :feedback WHERE id = :messageId")
    suspend fun updateMessageFeedback(messageId: Long, feedback: Int)

    // Memory Bank (memory_bank)
    @Query("SELECT * FROM memory_bank ORDER BY pinned DESC, importanceScore DESC, lastRecalledAt DESC")
    fun observeMemoryBank(): Flow<List<MemoryBankEntryEntity>>

    @Query("SELECT * FROM memory_bank ORDER BY pinned DESC, importanceScore DESC, lastRecalledAt DESC")
    suspend fun getMemoryBankSnapshot(): List<MemoryBankEntryEntity>

    @Query("SELECT * FROM memory_bank WHERE memoryKey = :key LIMIT 1")
    suspend fun getMemoryByKey(key: String): MemoryBankEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemoryEntry(entry: MemoryBankEntryEntity): Long

    @Query("UPDATE memory_bank SET pinned = :pinned WHERE id = :id")
    suspend fun setMemoryPinned(id: Long, pinned: Boolean)

    @Query("UPDATE memory_bank SET recallCount = recallCount + 1, lastRecalledAt = :now, importanceScore = MIN(1.0, importanceScore + 0.04) WHERE id = :id")
    suspend fun recordMemoryRecall(id: Long, now: Long)

    @Query("UPDATE memory_bank SET retainedTarget = :target")
    suspend fun updateAllMemoryTargets(target: String)

    @Query("DELETE FROM memory_bank WHERE id = :id")
    suspend fun deleteMemoryById(id: Long)

    @Query("DELETE FROM memory_bank WHERE id IN (SELECT id FROM memory_bank WHERE pinned = 0 ORDER BY importanceScore ASC, lastRecalledAt ASC LIMIT :count)")
    suspend fun pruneOldestUnpinnedMemories(count: Int)

    // Capacity Enforcement Pruning
    @Query("SELECT COUNT(*) FROM knowledge_triples")
    suspend fun getTripleCount(): Int

    @Query("DELETE FROM knowledge_triples WHERE id IN (SELECT id FROM knowledge_triples ORDER BY confidence ASC, reinforcementCount ASC, updatedAt ASC LIMIT :count)")
    suspend fun pruneWeakestTriples(count: Int)

    @Query("SELECT COUNT(*) FROM source_documents")
    suspend fun getDocumentCount(): Int

    @Query("DELETE FROM source_documents WHERE id IN (SELECT id FROM source_documents ORDER BY fetchedAt ASC LIMIT :count)")
    suspend fun pruneOldestDocuments(count: Int)

    // Logic Rules (If-Then Symbolic Deduction)
    @Query("SELECT * FROM logic_rules ORDER BY builtin DESC, fireCount DESC, createdAt DESC")
    fun observeLogicRules(): Flow<List<LogicRuleEntity>>

    @Query("SELECT * FROM logic_rules WHERE enabled = 1 ORDER BY confidenceFactor DESC")
    suspend fun getEnabledLogicRulesSnapshot(): List<LogicRuleEntity>

    @Query("SELECT COUNT(*) FROM logic_rules")
    suspend fun getLogicRuleCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLogicRule(rule: LogicRuleEntity): Long

    @Query("UPDATE logic_rules SET enabled = :enabled WHERE id = :id")
    suspend fun setLogicRuleEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE logic_rules SET fireCount = fireCount + :delta WHERE id = :id")
    suspend fun incrementRuleFireCount(id: Long, delta: Int)

    @Query("DELETE FROM logic_rules WHERE id = :id")
    suspend fun deleteLogicRuleById(id: Long)

    // Contradiction Resolution
    @Query("SELECT * FROM dismissed_conflicts ORDER BY resolvedAt DESC")
    fun observeDismissedConflicts(): Flow<List<DismissedConflictEntity>>

    @Query("SELECT * FROM dismissed_conflicts")
    suspend fun getDismissedConflictsSnapshot(): List<DismissedConflictEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDismissedConflict(entry: DismissedConflictEntity)

    @Query("UPDATE knowledge_triples SET contradictionCount = 0, confidence = MAX(confidence, 0.88), updatedAt = :now WHERE id = :id")
    suspend fun confirmTripleWinner(id: Long, now: Long)

    @Query("UPDATE knowledge_triples SET contradictionCount = 0, updatedAt = :now WHERE id IN (:ids)")
    suspend fun clearTripleContradictions(ids: List<Long>, now: Long)

    // Reset Brain (Tabula Rasa)
    @Query("DELETE FROM knowledge_triples")
    suspend fun clearTriples()

    @Query("DELETE FROM concept_nodes")
    suspend fun clearNodes()

    @Query("DELETE FROM source_documents")
    suspend fun clearDocuments()

    @Query("DELETE FROM crawl_frontier")
    suspend fun clearFrontier()

    @Query("DELETE FROM chat_messages")
    suspend fun clearChatMessages()

    @Query("DELETE FROM memory_bank")
    suspend fun clearMemoryBank()

    @Query("DELETE FROM dismissed_conflicts")
    suspend fun clearDismissedConflicts()
}

