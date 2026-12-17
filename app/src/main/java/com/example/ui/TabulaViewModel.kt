package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.db.ChatMessageEntity
import com.example.data.db.ConceptNodeEntity
import com.example.data.db.CrawlFrontierEntity
import com.example.data.db.KnowledgeTripleEntity
import com.example.data.db.LogicRuleEntity
import com.example.data.db.MemoryBankEntryEntity
import com.example.data.db.SourceDocumentEntity
import com.example.data.db.TabulaDatabase
import com.example.data.drive.GoogleDriveMemoryClient
import com.example.data.settings.CapacityPreset
import com.example.data.settings.SettingsRepository
import com.example.data.settings.TabulaSettings
import com.example.engine.AutonomousWebLearner
import com.example.engine.BrainMetrics
import com.example.engine.CrawlerUiState
import com.example.engine.KnowledgeConflict
import com.example.engine.KnowledgeGraphEngine
import com.example.engine.P2pNetworkUiState
import com.example.engine.PeerKnowledgeNetwork
import com.example.engine.SymbolicReasoningEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DriveSyncUiState(
    val hasSessionToken: Boolean = false,
    val isBusy: Boolean = false,
    val quotaSummary: String = "",
    val driveFilePresent: Boolean = false,
    val driveFileSizeBytes: Long = 0L,
    val deviceBackupSizeBytes: Long = 0L
)

class TabulaViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = TabulaDatabase.getInstance(application).tabulaDao()
    private val settingsRepo = SettingsRepository(application)
    private val driveClient = GoogleDriveMemoryClient(application)
    private val graphEngine = KnowledgeGraphEngine(dao)
    private val webLearner = AutonomousWebLearner(dao, graphEngine)
    private val reasoningEngine = SymbolicReasoningEngine(dao, graphEngine, webLearner)
    private val peerNetwork = PeerKnowledgeNetwork(application, dao, graphEngine)

    // Held strictly in memory — never persisted to disk
    @Volatile
    private var inMemoryDriveToken: String? = null

    val settings: StateFlow<TabulaSettings> = settingsRepo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = TabulaSettings()
    )

    val metrics: StateFlow<BrainMetrics> = graphEngine.metricsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = BrainMetrics()
    )

    val nodes: StateFlow<List<ConceptNodeEntity>> = graphEngine.allNodesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val triples: StateFlow<List<KnowledgeTripleEntity>> = graphEngine.allTriplesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val documents: StateFlow<List<SourceDocumentEntity>> = graphEngine.allDocumentsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val frontier: StateFlow<List<CrawlFrontierEntity>> = graphEngine.frontierFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val chatMessages: StateFlow<List<ChatMessageEntity>> = graphEngine.chatMessagesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val memoryBank: StateFlow<List<MemoryBankEntryEntity>> = graphEngine.memoryBankFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val logicRules: StateFlow<List<LogicRuleEntity>> = graphEngine.logicRulesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val conflicts: StateFlow<List<KnowledgeConflict>> = combine(
        graphEngine.allTriplesFlow,
        graphEngine.dismissedConflictsFlow
    ) { allTriples, dismissed ->
        val dismissedKeys = dismissed.mapTo(HashSet()) { it.conflictKey }
        KnowledgeGraphEngine.detectConflicts(allTriples, dismissedKeys)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val crawlerState: StateFlow<CrawlerUiState> = webLearner.state
    val p2pState: StateFlow<P2pNetworkUiState> = peerNetwork.uiState

    private val _driveSyncState = MutableStateFlow(
        DriveSyncUiState(deviceBackupSizeBytes = driveClient.getDeviceBackupSizeBytes())
    )
    val driveSyncState: StateFlow<DriveSyncUiState> = _driveSyncState.asStateFlow()

    private val _isThinking = MutableStateFlow(false)
    val isThinking: StateFlow<Boolean> = _isThinking.asStateFlow()

    private val _autoLearnOnUnknown = MutableStateFlow(true)
    val autoLearnOnUnknown: StateFlow<Boolean> = _autoLearnOnUnknown.asStateFlow()

    private val _statusToast = MutableStateFlow<String?>(null)
    val statusToast: StateFlow<String?> = _statusToast.asStateFlow()

    init {
        viewModelScope.launch {
            graphEngine.ensureDefaultLogicRules()
        }
        viewModelScope.launch {
            settingsRepo.settingsFlow.collect { cfg ->
                webLearner.maxCrawlDepth = cfg.crawlDepth
                webLearner.maxDocumentsCapacity = cfg.maxDocumentsCapacity
                webLearner.maxTriplesCapacity = cfg.maxTriplesCapacity
                webLearner.memoryBankLimit = cfg.memoryBankLimit
                webLearner.memoryTarget = if (cfg.useGoogleDrive) {
                    MemoryBankEntryEntity.TARGET_BOTH
                } else {
                    MemoryBankEntryEntity.TARGET_DEVICE
                }
                peerNetwork.updateSettingsSnapshot(cfg)
                if (cfg.p2pEnabled && !peerNetwork.uiState.value.isNodeActive) {
                    peerNetwork.startNode(viewModelScope, cfg)
                } else if (!cfg.p2pEnabled && peerNetwork.uiState.value.isNodeActive) {
                    peerNetwork.stopNode()
                }
            }
        }
    }

    fun toggleAutoLearnOnUnknown() {
        _autoLearnOnUnknown.value = !_autoLearnOnUnknown.value
    }

    fun clearStatusToast() {
        _statusToast.value = null
    }

    fun showMessage(msg: String) {
        _statusToast.value = msg
    }

    fun currentDriveToken(): String? = inMemoryDriveToken

    fun sendChatMessage(rawText: String) {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty() || _isThinking.value) return

        viewModelScope.launch {
            _isThinking.value = true
            try {
                val cfg = settings.value
                graphEngine.saveChatMessage(
                    ChatMessageEntity(
                        sender = ChatMessageEntity.SENDER_USER,
                        text = trimmed
                    )
                )
                val reply = reasoningEngine.processUserMessage(
                    rawInput = trimmed,
                    autoWebLearnOnUnknown = _autoLearnOnUnknown.value,
                    inferenceHops = cfg.inferenceHops
                )
                graphEngine.saveChatMessage(
                    ChatMessageEntity(
                        sender = ChatMessageEntity.SENDER_ASSISTANT,
                        text = reply.answerText,
                        reasoningTrace = reply.reasoningTrace,
                        supportingTripleIds = reply.supportingTripleIds.joinToString(","),
                        sourceUrls = reply.sourceUrls.joinToString("|"),
                        confidence = reply.confidence
                    )
                )
                graphEngine.enforceCapacityLimits(
                    maxTriplesCapacity = cfg.maxTriplesCapacity,
                    maxDocumentsCapacity = cfg.maxDocumentsCapacity,
                    memoryBankLimit = cfg.memoryBankLimit
                )
                maybeAutoSyncDrive()
            } finally {
                _isThinking.value = false
            }
        }
    }

    fun giveFeedback(message: ChatMessageEntity, positive: Boolean) {
        val newFeedback = if (positive) 1 else -1
        if (message.feedback == newFeedback) return
        viewModelScope.launch {
            graphEngine.updateMessageFeedback(message.id, newFeedback)
            val ids = message.supportingTripleIds
                .split(",")
                .mapNotNull { it.trim().toLongOrNull() }
            graphEngine.applyFeedback(ids, positive)
            _statusToast.value = if (positive) {
                "Reinforced ${ids.size} symbolic fact(s)"
            } else {
                "Penalized ${ids.size} fact(s) for review"
            }
        }
    }

    fun retainMessageInMemoryBank(message: ChatMessageEntity) {
        viewModelScope.launch {
            val cfg = settings.value
            val title = message.text.lineSequence().firstOrNull()?.take(60)?.ifBlank { "Assistant Memory" }
                ?: "Assistant Memory"
            val target = if (cfg.useGoogleDrive) MemoryBankEntryEntity.TARGET_BOTH else MemoryBankEntryEntity.TARGET_DEVICE
            graphEngine.retainInMemoryBank(
                title = title,
                content = message.text.take(800),
                tags = "assistant, retained",
                category = MemoryBankEntryEntity.CATEGORY_USER_PINNED,
                importance = maxOf(0.85f, message.confidence),
                pinned = true,
                sourceUrl = message.sourceUrls.split("|").firstOrNull().orEmpty(),
                retainedTarget = target,
                memoryBankLimit = cfg.memoryBankLimit
            )
            _statusToast.value = "Saved to memory_bank"
            maybeAutoSyncDrive()
        }
    }

    fun teachTriple(subject: String, predicate: String, obj: String) {
        if (subject.isBlank() || predicate.isBlank() || obj.isBlank()) return
        viewModelScope.launch {
            val cfg = settings.value
            val saved = graphEngine.upsertTriple(
                subject = subject,
                predicate = predicate,
                obj = obj,
                confidence = 0.94f,
                sourceType = KnowledgeTripleEntity.SOURCE_USER_TAUGHT,
                sourceUrl = "local://train_studio",
                sourceTitle = "Train Studio",
                evidenceSentence = "$subject ${predicate.replace('_', ' ')} $obj."
            )
            if (saved != null) {
                graphEngine.enforceCapacityLimits(
                    maxTriplesCapacity = cfg.maxTriplesCapacity,
                    maxDocumentsCapacity = cfg.maxDocumentsCapacity,
                    memoryBankLimit = cfg.memoryBankLimit
                )
                _statusToast.value = "Learned: (${saved.subjectDisplay}) → [${saved.predicate}] → (${saved.objectDisplay})"
                maybeAutoSyncDrive()
            } else {
                _statusToast.value = "Could not store fact — check subject and object."
            }
        }
    }

    fun ingestRawText(title: String, body: String) {
        if (body.isBlank()) return
        viewModelScope.launch {
            val cfg = settings.value
            val count = webLearner.ingestRawText(title, body)
            graphEngine.enforceCapacityLimits(
                maxTriplesCapacity = cfg.maxTriplesCapacity,
                maxDocumentsCapacity = cfg.maxDocumentsCapacity,
                memoryBankLimit = cfg.memoryBankLimit
            )
            _statusToast.value = if (count > 0) {
                "Extracted $count symbolic fact(s) from text"
            } else {
                "No structured Subject–Predicate–Object facts matched. Try clearer declarative sentences."
            }
            if (count > 0) maybeAutoSyncDrive()
        }
    }

    fun crawlTopicOrUrl(input: String) {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val outcome = webLearner.learnAboutQuery(trimmed)
            _statusToast.value = if (outcome.learnedTriples > 0) {
                "Crawled ${outcome.crawledPages} page(s): +${outcome.learnedTriples} facts learned"
            } else {
                outcome.errorMessage ?: "No new facts extracted from \"$trimmed\""
            }
            if (outcome.learnedTriples > 0) maybeAutoSyncDrive()
        }
    }

    fun toggleAutoStudy(seedInput: String = "") {
        if (crawlerState.value.isAutoStudying) {
            webLearner.stopAutoStudy()
            viewModelScope.launch { maybeAutoSyncDrive() }
        } else {
            val seeds = seedInput.split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            webLearner.startAutoStudy(viewModelScope, seeds)
        }
    }

    fun boostTriple(triple: KnowledgeTripleEntity) {
        viewModelScope.launch {
            graphEngine.applyFeedback(listOf(triple.id), positive = true)
        }
    }

    fun deleteTriple(id: Long) {
        viewModelScope.launch {
            graphEngine.deleteTriple(id)
        }
    }

    fun resetBrain(preserveMemoryBank: Boolean = false) {
        viewModelScope.launch {
            webLearner.stopAutoStudy()
            graphEngine.resetToTabulaRasa(preserveMemoryBank = preserveMemoryBank)
            _statusToast.value = if (preserveMemoryBank) {
                "Graph cleared while retaining memory_bank"
            } else {
                "Brain reset to Tabula Rasa (0 facts)"
            }
        }
    }

    fun generatePythonSnapshot(): String {
        return graphEngine.generatePythonGraphSnapshot(nodes.value, triples.value)
    }

    // --- Settings, Capacity Parameters, Memory Bank & Google Drive Sync ---

    fun applyCapacityPreset(preset: CapacityPreset) {
        viewModelScope.launch {
            settingsRepo.applyCapacityPreset(preset)
            graphEngine.enforceCapacityLimits(
                maxTriplesCapacity = preset.maxTriples,
                maxDocumentsCapacity = preset.maxDocs,
                memoryBankLimit = preset.memoryBankLimit
            )
            _statusToast.value = "Applied ${preset.label} capacity profile (${preset.maxTriples} max facts)"
        }
    }

    fun updateCustomParameters(
        maxTriples: Int,
        maxDocuments: Int,
        inferenceHops: Int,
        crawlDepth: Int,
        memoryBankLimit: Int
    ) {
        viewModelScope.launch {
            settingsRepo.updateCustomParameters(
                maxTriples = maxTriples,
                maxDocuments = maxDocuments,
                inferenceHops = inferenceHops,
                crawlDepth = crawlDepth,
                memoryBankLimit = memoryBankLimit
            )
            graphEngine.enforceCapacityLimits(
                maxTriplesCapacity = maxTriples,
                maxDocumentsCapacity = maxDocuments,
                memoryBankLimit = memoryBankLimit
            )
        }
    }

    fun setUseGoogleDrive(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setUseGoogleDrive(enabled)
            val target = if (enabled) MemoryBankEntryEntity.TARGET_BOTH else MemoryBankEntryEntity.TARGET_DEVICE
            graphEngine.updateAllMemoryTargets(target)
        }
    }

    fun setAutoSyncDrive(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setAutoSyncDrive(enabled)
        }
    }

    fun onDriveAccessTokenGranted(accessToken: String, pendingAction: String? = null) {
        inMemoryDriveToken = accessToken
        viewModelScope.launch {
            _driveSyncState.update { it.copy(hasSessionToken = true, isBusy = true) }
            settingsRepo.setUseGoogleDrive(true)
            graphEngine.updateAllMemoryTargets(MemoryBankEntryEntity.TARGET_BOTH)

            val quotaRes = driveClient.fetchDriveQuota(accessToken)
            val fileRes = driveClient.findMemoryBankFile(accessToken)

            val quotaInfo = quotaRes.getOrNull()
            val fileInfo = fileRes.getOrNull()
            val quotaStr = if (quotaInfo != null && quotaInfo.limitBytes > 0) {
                val usedMb = quotaInfo.usageBytes / (1024 * 1024)
                val limitGb = quotaInfo.limitBytes / (1024.0 * 1024.0 * 1024.0)
                String.format("%d MB / %.1f GB used", usedMb, limitGb)
            } else {
                ""
            }

            settingsRepo.updateDriveMetadata(
                fileId = fileInfo?.id,
                email = quotaInfo?.accountEmail,
                syncedAt = null
            )

            _driveSyncState.update {
                it.copy(
                    hasSessionToken = true,
                    isBusy = false,
                    quotaSummary = quotaStr,
                    driveFilePresent = fileInfo != null,
                    driveFileSizeBytes = fileInfo?.sizeBytes ?: 0L
                )
            }

            when (pendingAction) {
                "SYNC" -> syncMemoryBankToDrive(accessToken)
                "RESTORE" -> restoreMemoryBankFromDrive(accessToken)
                else -> _statusToast.value = "Google Drive connected (${quotaInfo?.accountEmail?.ifBlank { "Authorized" } ?: "Authorized"})"
            }
        }
    }

    fun disconnectDrive() {
        inMemoryDriveToken = null
        viewModelScope.launch {
            settingsRepo.clearDriveMetadata()
            graphEngine.updateAllMemoryTargets(MemoryBankEntryEntity.TARGET_DEVICE)
            _driveSyncState.update {
                DriveSyncUiState(deviceBackupSizeBytes = driveClient.getDeviceBackupSizeBytes())
            }
            _statusToast.value = "Disconnected Google Drive; memory_bank set to device-only"
        }
    }

    fun syncMemoryBankToDrive(tokenOverride: String? = null) {
        val token = tokenOverride ?: inMemoryDriveToken
        if (token.isNullOrBlank()) {
            _statusToast.value = "Connect Google Drive first to sync"
            return
        }
        viewModelScope.launch {
            _driveSyncState.update { it.copy(isBusy = true) }
            val cfg = settings.value
            val json = driveClient.serializeSnapshot(
                settings = cfg,
                memories = dao.getMemoryBankSnapshot(),
                triples = dao.getAllTriplesSnapshot(),
                documents = dao.getAllDocumentsSnapshot()
            )
            // Always save local device snapshot alongside Drive upload
            val savedAt = driveClient.saveSnapshotToDevice(json)
            settingsRepo.setDeviceBackupTimestamp(savedAt)

            val result = driveClient.uploadMemoryBank(
                accessToken = token,
                knownFileId = cfg.driveFileId.ifBlank { null },
                jsonPayload = json
            )
            result.onSuccess { info ->
                val now = System.currentTimeMillis()
                settingsRepo.updateDriveMetadata(fileId = info.id, email = null, syncedAt = now)
                _driveSyncState.update {
                    it.copy(
                        isBusy = false,
                        driveFilePresent = true,
                        driveFileSizeBytes = info.sizeBytes,
                        deviceBackupSizeBytes = driveClient.getDeviceBackupSizeBytes()
                    )
                }
                _statusToast.value = "Synced memory_bank to Google Drive (${info.sizeBytes / 1024 + 1} KB)"
            }.onFailure { err ->
                _driveSyncState.update { it.copy(isBusy = false) }
                _statusToast.value = "Drive sync error: ${err.message}"
            }
        }
    }

    fun restoreMemoryBankFromDrive(tokenOverride: String? = null) {
        val token = tokenOverride ?: inMemoryDriveToken
        if (token.isNullOrBlank()) {
            _statusToast.value = "Connect Google Drive first to restore"
            return
        }
        viewModelScope.launch {
            _driveSyncState.update { it.copy(isBusy = true) }
            val cfg = settings.value
            val fileId = cfg.driveFileId.ifBlank {
                driveClient.findMemoryBankFile(token).getOrNull()?.id.orEmpty()
            }
            if (fileId.isBlank()) {
                _driveSyncState.update { it.copy(isBusy = false) }
                _statusToast.value = "No tabula_memory_bank.json found in Google Drive yet"
                return@launch
            }
            val downloadResult = driveClient.downloadMemoryBank(token, fileId)
            downloadResult.onSuccess { rawJson ->
                val restoredCount = importSnapshotJson(rawJson, MemoryBankEntryEntity.TARGET_BOTH)
                settingsRepo.updateDriveMetadata(fileId = fileId, email = null, syncedAt = System.currentTimeMillis())
                _driveSyncState.update { it.copy(isBusy = false, driveFilePresent = true) }
                _statusToast.value = "Restored $restoredCount items from Google Drive memory_bank"
            }.onFailure { err ->
                _driveSyncState.update { it.copy(isBusy = false) }
                _statusToast.value = "Drive restore error: ${err.message}"
            }
        }
    }

    fun saveMemoryBankOnDevice() {
        viewModelScope.launch {
            val cfg = settings.value
            val json = driveClient.serializeSnapshot(
                settings = cfg,
                memories = dao.getMemoryBankSnapshot(),
                triples = dao.getAllTriplesSnapshot(),
                documents = dao.getAllDocumentsSnapshot()
            )
            val savedAt = driveClient.saveSnapshotToDevice(json)
            settingsRepo.setDeviceBackupTimestamp(savedAt)
            _driveSyncState.update {
                it.copy(deviceBackupSizeBytes = driveClient.getDeviceBackupSizeBytes())
            }
            _statusToast.value = "Saved memory_bank snapshot on device"
        }
    }

    fun restoreMemoryBankFromDevice() {
        viewModelScope.launch {
            val raw = driveClient.readSnapshotFromDevice()
            if (raw.isNullOrBlank()) {
                _statusToast.value = "No on-device memory_bank backup found yet"
                return@launch
            }
            val count = importSnapshotJson(raw, MemoryBankEntryEntity.TARGET_DEVICE)
            _statusToast.value = "Restored $count items from on-device memory_bank"
        }
    }

    fun consolidateToMemoryBank() {
        viewModelScope.launch {
            val cfg = settings.value
            val target = if (cfg.useGoogleDrive) MemoryBankEntryEntity.TARGET_BOTH else MemoryBankEntryEntity.TARGET_DEVICE
            val count = graphEngine.consolidateTopFactsToMemoryBank(
                retainedTarget = target,
                memoryBankLimit = cfg.memoryBankLimit
            )
            _statusToast.value = if (count > 0) {
                "Consolidated $count core concepts into memory_bank"
            } else {
                "Learn some facts first before consolidating into memory_bank"
            }
            if (count > 0) maybeAutoSyncDrive()
        }
    }

    fun toggleMemoryPinned(entry: MemoryBankEntryEntity) {
        viewModelScope.launch {
            graphEngine.toggleMemoryPinned(entry.id, !entry.pinned)
        }
    }

    fun deleteMemoryEntry(id: Long) {
        viewModelScope.launch {
            graphEngine.deleteMemoryEntry(id)
        }
    }

    private suspend fun importSnapshotJson(rawJson: String, target: String): Int {
        val snapshot = driveClient.parseSnapshot(rawJson)
        val cfg = settings.value
        var imported = 0
        for (m in snapshot.memories) {
            graphEngine.retainInMemoryBank(
                title = m.title,
                content = m.content,
                tags = m.tags,
                category = m.category,
                importance = m.importanceScore,
                pinned = m.pinned,
                sourceUrl = m.sourceUrl,
                retainedTarget = target,
                memoryBankLimit = cfg.memoryBankLimit
            )
            imported++
        }
        for (t in snapshot.triples) {
            if (graphEngine.upsertTriple(
                    subject = t.subjectDisplay,
                    predicate = t.predicate,
                    obj = t.objectDisplay,
                    confidence = t.confidence,
                    sourceType = t.sourceType,
                    sourceUrl = t.sourceUrl,
                    sourceTitle = t.sourceTitle,
                    evidenceSentence = t.evidenceSentence
                ) != null
            ) {
                imported++
            }
        }
        for (d in snapshot.documents) {
            dao.upsertDocument(d)
        }
        graphEngine.enforceCapacityLimits(
            maxTriplesCapacity = cfg.maxTriplesCapacity,
            maxDocumentsCapacity = cfg.maxDocumentsCapacity,
            memoryBankLimit = cfg.memoryBankLimit
        )
        return imported
    }

    private fun maybeAutoSyncDrive() {
        val cfg = settings.value
        val token = inMemoryDriveToken
        if (cfg.useGoogleDrive && cfg.autoSyncDrive && !token.isNullOrBlank()) {
            syncMemoryBankToDrive(token)
        }
    }

    // --- P2P Friends Knowledge Network ---

    fun setP2pEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setP2pEnabled(enabled)
        }
    }

    fun saveP2pIdentity(alias: String, friendKey: String) {
        viewModelScope.launch {
            settingsRepo.updateP2pIdentity(alias, friendKey)
            _statusToast.value = "Updated P2P node identity"
        }
    }

    fun updateP2pSharingScope(taught: Boolean, web: Boolean, memory: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateP2pSharingScope(taught, web, memory)
        }
    }

    fun refreshPeerDiscovery() {
        peerNetwork.refreshDiscovery()
    }

    fun syncWithPeer(host: String, port: Int) {
        viewModelScope.launch {
            val res = peerNetwork.syncWithPeer(host, port)
            res.onSuccess { out ->
                _statusToast.value = "Learned +${out.triplesImported} facts & +${out.memoriesImported} memories from ${out.sourceAlias}"
                maybeAutoSyncDrive()
            }.onFailure { err ->
                _statusToast.value = "Peer sync failed: ${err.message}"
            }
        }
    }

    fun buildSharePacket(onReady: (String) -> Unit) {
        viewModelScope.launch {
            val packet = peerNetwork.buildShareablePacketString(settings.value)
            onReady(packet)
            _statusToast.value = "Prepared symbolic knowledge data packet"
        }
    }

    fun importSharePacket(rawPacket: String) {
        viewModelScope.launch {
            val res = peerNetwork.importShareablePacketString(rawPacket)
            res.onSuccess { out ->
                _statusToast.value = "Learned +${out.triplesImported} facts & +${out.memoriesImported} memories from ${out.sourceAlias}"
                maybeAutoSyncDrive()
            }.onFailure { err ->
                _statusToast.value = "Invalid knowledge packet: ${err.message}"
            }
        }
    }

    // --- Custom Logic Rules, Contradiction Review & Quiz Study ---

    fun addLogicRule(
        ruleName: String,
        premise1Predicate: String,
        premise2Predicate: String,
        conclusionPredicate: String
    ) {
        viewModelScope.launch {
            graphEngine.addLogicRule(
                ruleName = ruleName,
                premise1Predicate = premise1Predicate,
                premise2Predicate = premise2Predicate,
                conclusionPredicate = conclusionPredicate
            )
            _statusToast.value = "Added symbolic deduction rule"
        }
    }

    fun toggleLogicRule(id: Long, enabled: Boolean) {
        viewModelScope.launch {
            graphEngine.toggleLogicRule(id, enabled)
        }
    }

    fun deleteLogicRule(id: Long) {
        viewModelScope.launch {
            graphEngine.deleteLogicRule(id)
        }
    }

    fun runLogicRulesMaterialization() {
        viewModelScope.launch {
            val outcome = graphEngine.materializeLogicRules()
            val cfg = settings.value
            if (outcome.newFactsCreated > 0) {
                graphEngine.enforceCapacityLimits(
                    maxTriplesCapacity = cfg.maxTriplesCapacity,
                    maxDocumentsCapacity = cfg.maxDocumentsCapacity,
                    memoryBankLimit = cfg.memoryBankLimit
                )
                maybeAutoSyncDrive()
                _statusToast.value = "Applied ${outcome.firedRuleCount} rule(s): deduced +${outcome.newFactsCreated} new fact(s)"
            } else {
                _statusToast.value = "No new deductions found from current triples yet"
            }
        }
    }

    fun resolveConflictKeepWinner(conflict: KnowledgeConflict, winnerId: Long) {
        viewModelScope.launch {
            graphEngine.resolveConflictKeepWinner(conflict, winnerId)
            _statusToast.value = "Conflict resolved — winning fact reinforced"
            maybeAutoSyncDrive()
        }
    }

    fun resolveConflictKeepBoth(conflict: KnowledgeConflict) {
        viewModelScope.launch {
            graphEngine.resolveConflictKeepBoth(conflict)
            _statusToast.value = "Kept both facts as valid context"
        }
    }

    fun dismissFlaggedTriple(tripleId: Long) {
        viewModelScope.launch {
            graphEngine.dismissFlaggedTriple(tripleId)
            _statusToast.value = "Verified fact and cleared review flag"
        }
    }

    fun recordQuizOutcome(tripleId: Long?, memoryId: Long?, correct: Boolean) {
        viewModelScope.launch {
            graphEngine.recordQuizOutcome(tripleId, memoryId, correct)
        }
    }

    override fun onCleared() {
        webLearner.stopAutoStudy()
        peerNetwork.stopNode()
        inMemoryDriveToken = null
        super.onCleared()
    }
}

