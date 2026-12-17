package com.example.engine

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.example.data.db.KnowledgeTripleEntity
import com.example.data.db.MemoryBankEntryEntity
import com.example.data.db.TabulaDao
import com.example.data.settings.TabulaSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest

data class DiscoveredPeerNode(
    val id: String,
    val serviceName: String,
    val alias: String,
    val host: String,
    val port: Int,
    val discoveredAt: Long = System.currentTimeMillis()
)

data class PeerSyncLog(
    val id: Long = System.nanoTime(),
    val message: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class P2pNetworkUiState(
    val isNodeActive: Boolean = false,
    val localHost: String = "",
    val localPort: Int = 0,
    val isDiscovering: Boolean = false,
    val discoveredPeers: List<DiscoveredPeerNode> = emptyList(),
    val logs: List<PeerSyncLog> = emptyList(),
    val lastError: String? = null
)

data class PeerImportOutcome(
    val sourceAlias: String,
    val triplesImported: Int,
    val memoriesImported: Int
)

/**
 * Pure data-only P2P knowledge exchange node (NSD local discovery + TCP JSON sockets + shareable packets).
 * Exchanges only symbolic triples and memory_bank entries selected by the user — never files.
 */
class PeerKnowledgeNetwork(
    context: Context,
    private val dao: TabulaDao,
    private val graphEngine: KnowledgeGraphEngine
) {
    private val appContext = context.applicationContext
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager

    private val _uiState = MutableStateFlow(P2pNetworkUiState())
    val uiState: StateFlow<P2pNetworkUiState> = _uiState.asStateFlow()

    @Volatile
    private var currentSettings: TabulaSettings = TabulaSettings()

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var registeredServiceName: String = ""

    fun updateSettingsSnapshot(settings: TabulaSettings) {
        currentSettings = settings
    }

    private fun appendLog(msg: String) {
        _uiState.update { state ->
            state.copy(logs = (listOf(PeerSyncLog(message = msg)) + state.logs).take(30))
        }
    }

    fun startNode(scope: CoroutineScope, settings: TabulaSettings) {
        currentSettings = settings
        if (_uiState.value.isNodeActive) return

        acceptJob = scope.launch(Dispatchers.IO) {
            try {
                val server = ServerSocket(0)
                serverSocket = server
                val port = server.localPort
                val hostIp = resolveLocalIpv4Address()

                _uiState.update {
                    it.copy(
                        isNodeActive = true,
                        localHost = hostIp,
                        localPort = port,
                        lastError = null
                    )
                }
                appendLog("P2P data node online at $hostIp:$port (${settings.p2pNodeAlias})")

                withContext(Dispatchers.Main) {
                    registerNsdService(settings.p2pNodeAlias, port)
                    startNsdDiscovery()
                }

                while (isActive && !server.isClosed) {
                    val client = try {
                        server.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch { handleIncomingPeerConnection(client) }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isNodeActive = false,
                        lastError = e.message ?: "Unable to start P2P node"
                    )
                }
                appendLog("Node start error: ${e.message}")
            }
        }
    }

    fun stopNode() {
        acceptJob?.cancel()
        acceptJob = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null

        try {
            registrationListener?.let { nsdManager?.unregisterService(it) }
        } catch (_: Exception) {
        }
        registrationListener = null

        try {
            discoveryListener?.let { nsdManager?.stopServiceDiscovery(it) }
        } catch (_: Exception) {
        }
        discoveryListener = null

        _uiState.update {
            it.copy(
                isNodeActive = false,
                isDiscovering = false,
                localPort = 0
            )
        }
        appendLog("P2P data node stopped")
    }

    fun refreshDiscovery() {
        if (!_uiState.value.isNodeActive) return
        try {
            discoveryListener?.let { nsdManager?.stopServiceDiscovery(it) }
        } catch (_: Exception) {
        }
        discoveryListener = null
        startNsdDiscovery()
    }

    private fun registerNsdService(alias: String, port: Int) {
        val manager = nsdManager ?: return
        val safeAlias = alias.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(22).ifBlank { "Node" }
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "Tabula_$safeAlias"
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                registeredServiceName = info.serviceName
            }

            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                appendLog("NSD broadcast skipped (code $errorCode) — direct IP:Port remains active")
            }

            override fun onServiceUnregistered(info: NsdServiceInfo) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
        }
        registrationListener = listener
        try {
            manager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
        }
    }

    private fun startNsdDiscovery() {
        val manager = nsdManager ?: return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                _uiState.update { it.copy(isDiscovering = true) }
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                if (service.serviceType != SERVICE_TYPE && !service.serviceType.startsWith("_tabula._tcp")) return
                if (service.serviceName == registeredServiceName) return
                try {
                    manager.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                        override fun onServiceResolved(resolved: NsdServiceInfo) {
                            val host = resolved.host?.hostAddress ?: return
                            val port = resolved.port
                            if (port <= 0) return
                            val alias = resolved.serviceName.removePrefix("Tabula_").replace("_", " ")
                            val peer = DiscoveredPeerNode(
                                id = "${resolved.serviceName}@$host:$port",
                                serviceName = resolved.serviceName,
                                alias = alias,
                                host = host,
                                port = port
                            )
                            _uiState.update { state ->
                                val filtered = state.discoveredPeers.filterNot { it.host == host && it.port == port }
                                state.copy(discoveredPeers = listOf(peer) + filtered)
                            }
                        }
                    })
                } catch (_: Exception) {
                }
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                _uiState.update { state ->
                    state.copy(discoveredPeers = state.discoveredPeers.filterNot { it.serviceName == service.serviceName })
                }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _uiState.update { it.copy(isDiscovering = false) }
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _uiState.update { it.copy(isDiscovering = false) }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                _uiState.update { it.copy(isDiscovering = false) }
            }
        }
        discoveryListener = listener
        try {
            manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
        }
    }

    private suspend fun handleIncomingPeerConnection(socket: Socket) {
        withContext(Dispatchers.IO) {
            socket.use { s ->
                s.soTimeout = 5000
                val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                val writer = PrintWriter(s.getOutputStream(), true, Charsets.UTF_8)

                val line = reader.readLine()?.take(2048) ?: return@withContext
                val req = try {
                    JSONObject(line)
                } catch (_: Exception) {
                    return@withContext
                }

                val cfg = currentSettings
                if (!cfg.p2pEnabled) {
                    writer.println(JSONObject().put("error", "Peer sharing disabled").toString())
                    return@withContext
                }

                // Verify optional Friends Circle Passphrase hash
                val expectedHash = hashPassphrase(cfg.p2pFriendKey)
                val providedHash = req.optString("circleHash")
                if (expectedHash.isNotEmpty() && expectedHash != providedHash) {
                    writer.println(JSONObject().put("error", "Friends Circle key mismatch").toString())
                    appendLog("Blocked peer sync attempt (circle key mismatch)")
                    return@withContext
                }

                val packet = buildKnowledgePacketJson(cfg)
                writer.println(packet)
                val requester = req.optString("alias", "Friend Node").take(30)
                appendLog("Shared symbolic knowledge data with $requester")
            }
        }
    }

    suspend fun syncWithPeer(host: String, port: Int): Result<PeerImportOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanHost = host.trim()
            require(cleanHost.isNotEmpty() && port in 1..65535) { "Invalid peer host or port" }
            val cfg = currentSettings

            Socket().use { socket ->
                socket.connect(InetSocketAddress(cleanHost, port), 5000)
                socket.soTimeout = 7000
                val writer = PrintWriter(socket.getOutputStream(), true, Charsets.UTF_8)
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))

                val req = JSONObject()
                    .put("action", "PULL_KNOWLEDGE")
                    .put("alias", cfg.p2pNodeAlias)
                    .put("circleHash", hashPassphrase(cfg.p2pFriendKey))
                writer.println(req.toString())

                val rawLine = reader.readLine() ?: error("Empty response from peer")
                require(rawLine.length <= MAX_PACKET_BYTES) { "Peer packet exceeded size limit" }

                val json = JSONObject(rawLine)
                if (json.has("error")) {
                    error(json.getString("error"))
                }
                val outcome = ingestKnowledgePacketJson(json)
                appendLog("Learned +${outcome.triplesImported} facts & +${outcome.memoriesImported} memories from ${outcome.sourceAlias}")
                outcome
            }
        }
    }

    suspend fun buildShareablePacketString(settings: TabulaSettings): String = withContext(Dispatchers.IO) {
        "$PACKET_PREFIX${buildKnowledgePacketJson(settings)}"
    }

    suspend fun importShareablePacketString(rawInput: String): Result<PeerImportOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = rawInput.trim()
            val payload = if (trimmed.startsWith(PACKET_PREFIX)) {
                trimmed.removePrefix(PACKET_PREFIX).trim()
            } else {
                trimmed
            }
            require(payload.length <= MAX_PACKET_BYTES) { "Knowledge packet exceeds 256 KB limit" }
            val json = JSONObject(payload)
            val outcome = ingestKnowledgePacketJson(json)
            appendLog("Imported +${outcome.triplesImported} facts & +${outcome.memoriesImported} memories from ${outcome.sourceAlias}")
            outcome
        }
    }

    private suspend fun buildKnowledgePacketJson(settings: TabulaSettings): String {
        val allTriples = dao.getAllTriplesSnapshot()
        val selectedTriples = allTriples.filter { t ->
            when (t.sourceType) {
                KnowledgeTripleEntity.SOURCE_USER_TAUGHT -> settings.p2pShareTaughtFacts
                KnowledgeTripleEntity.SOURCE_WEB_SCRAPE -> settings.p2pShareWebFacts
                else -> settings.p2pShareTaughtFacts
            }
        }.take(120)

        val selectedMemories = if (settings.p2pShareMemoryBank) {
            dao.getMemoryBankSnapshot().take(40)
        } else {
            emptyList()
        }

        val root = JSONObject()
            .put("protocol", PROTOCOL_VERSION)
            .put("sourceAlias", settings.p2pNodeAlias)
            .put("sentAt", System.currentTimeMillis())

        val triplesArr = JSONArray()
        for (t in selectedTriples) {
            triplesArr.put(
                JSONObject()
                    .put("s", t.subjectDisplay)
                    .put("p", t.predicate)
                    .put("o", t.objectDisplay)
                    .put("c", t.confidence.toDouble())
                    .put("ev", t.evidenceSentence.take(240))
            )
        }
        root.put("triples", triplesArr)

        val memArr = JSONArray()
        for (m in selectedMemories) {
            memArr.put(
                JSONObject()
                    .put("t", m.title)
                    .put("c", m.content.take(500))
                    .put("tags", m.tags)
                    .put("imp", m.importanceScore.toDouble())
            )
        }
        root.put("memory_bank", memArr)

        return root.toString()
    }

    private suspend fun ingestKnowledgePacketJson(json: JSONObject): PeerImportOutcome {
        val protocol = json.optString("protocol")
        require(protocol == PROTOCOL_VERSION) { "Unsupported knowledge packet format" }

        val sourceAlias = json.optString("sourceAlias", "Friend Node")
            .replace(Regex("[^a-zA-Z0-9\\s_-]"), "")
            .trim()
            .ifBlank { "Friend Node" }
            .take(30)

        val cfg = currentSettings
        var triplesImported = 0
        val tArr = json.optJSONArray("triples") ?: JSONArray()
        for (i in 0 until minOf(tArr.length(), 150)) {
            val o = tArr.getJSONObject(i)
            val s = o.optString("s")
            val p = o.optString("p")
            val obj = o.optString("o")
            val conf = o.optDouble("c", 0.72).toFloat().coerceIn(0.35f, 0.90f)
            val ev = o.optString("ev")
            if (graphEngine.upsertTriple(
                    subject = s,
                    predicate = p,
                    obj = obj,
                    confidence = conf * 0.95f,
                    sourceType = KnowledgeTripleEntity.SOURCE_PEER_P2P,
                    sourceUrl = "p2p://$sourceAlias",
                    sourceTitle = "Peer: $sourceAlias",
                    evidenceSentence = ev
                ) != null
            ) {
                triplesImported++
            }
        }

        var memoriesImported = 0
        val mArr = json.optJSONArray("memory_bank") ?: JSONArray()
        val target = if (cfg.useGoogleDrive) MemoryBankEntryEntity.TARGET_BOTH else MemoryBankEntryEntity.TARGET_DEVICE
        for (i in 0 until minOf(mArr.length(), 50)) {
            val m = mArr.getJSONObject(i)
            val title = m.optString("t").trim()
            val content = m.optString("c").trim()
            if (title.isNotEmpty() && content.isNotEmpty()) {
                graphEngine.retainInMemoryBank(
                    title = title,
                    content = content,
                    tags = (m.optString("tags") + ", peer:$sourceAlias").trim(',', ' '),
                    category = MemoryBankEntryEntity.CATEGORY_CORE_FACT,
                    importance = m.optDouble("imp", 0.75).toFloat(),
                    pinned = false,
                    sourceUrl = "p2p://$sourceAlias",
                    retainedTarget = target,
                    memoryBankLimit = cfg.memoryBankLimit
                )
                memoriesImported++
            }
        }

        graphEngine.enforceCapacityLimits(
            maxTriplesCapacity = cfg.maxTriplesCapacity,
            maxDocumentsCapacity = cfg.maxDocumentsCapacity,
            memoryBankLimit = cfg.memoryBankLimit
        )

        return PeerImportOutcome(
            sourceAlias = sourceAlias,
            triplesImported = triplesImported,
            memoriesImported = memoriesImported
        )
    }

    private fun hashPassphrase(passphrase: String): String {
        val clean = passphrase.trim()
        if (clean.isEmpty()) return ""
        val digest = MessageDigest.getInstance("SHA-256").digest(clean.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun resolveLocalIpv4Address(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback) continue
                for (addr in intf.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        return addr.hostAddress ?: "127.0.0.1"
                    }
                }
            }
            "127.0.0.1"
        } catch (_: Exception) {
            "127.0.0.1"
        }
    }

    companion object {
        private const val SERVICE_TYPE = "_tabula._tcp."
        private const val PROTOCOL_VERSION = "tabula.kg.p2p.v1"
        private const val PACKET_PREFIX = "TABULA_PEER_DATA_V1:"
        private const val MAX_PACKET_BYTES = 262_144
    }
}
