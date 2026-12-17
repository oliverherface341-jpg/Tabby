package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.settings.TabulaSettings
import com.example.engine.P2pNetworkUiState
import com.example.ui.theme.LocalTabulaColors

@Composable
fun PeersScreen(
    settings: TabulaSettings,
    p2pState: P2pNetworkUiState,
    onToggleP2p: (Boolean) -> Unit,
    onSaveIdentity: (alias: String, friendKey: String) -> Unit,
    onUpdateSharingScope: (taught: Boolean, web: Boolean, memory: Boolean) -> Unit,
    onRefreshDiscovery: () -> Unit,
    onSyncWithPeer: (host: String, port: Int) -> Unit,
    onBuildSharePacket: (onReady: (String) -> Unit) -> Unit,
    onImportPacket: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val semantic = LocalTabulaColors.current

    var aliasInput by remember(settings.p2pNodeAlias) { mutableStateOf(settings.p2pNodeAlias) }
    var circleKeyInput by remember(settings.p2pFriendKey) { mutableStateOf(settings.p2pFriendKey) }
    var manualAddress by remember { mutableStateOf("") }
    var showImportDialog by remember { mutableStateOf(false) }
    var packetInput by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. P2P Node Control Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WifiTethering,
                            contentDescription = null,
                            tint = if (p2pState.isNodeActive) semantic.nodeTaught else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column {
                            Text(
                                text = "Friends P2P Knowledge Node",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (p2pState.isNodeActive) {
                                    "Online • ${p2pState.localHost}:${p2pState.localPort}"
                                } else {
                                    "Opt-in data-only node (facts & memory_bank, no files)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (p2pState.isNodeActive) semantic.nodeTaught else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Switch(
                        checked = settings.p2pEnabled,
                        onCheckedChange = onToggleP2p,
                        modifier = Modifier.testTag("toggle_p2p_node")
                    )
                }

                OutlinedTextField(
                    value = aliasInput,
                    onValueChange = { aliasInput = it },
                    label = { Text("Your Node Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = circleKeyInput,
                    onValueChange = { circleKeyInput = it },
                    label = { Text("Friends Circle Key (optional shared passphrase)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedButton(
                    onClick = { onSaveIdentity(aliasInput, circleKeyInput) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save Node Identity & Circle Key")
                }
            }
        }

        // 2. Selective Data Sharing Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Groups,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Data Shared With Friends",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Text(
                    text = "Choose which symbolic knowledge your AI shares when friends connect. Files are never shared.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                SharingToggleRow(
                    label = "User-Taught Symbolic Facts",
                    checked = settings.p2pShareTaughtFacts,
                    onCheckedChange = {
                        onUpdateSharingScope(it, settings.p2pShareWebFacts, settings.p2pShareMemoryBank)
                    }
                )
                SharingToggleRow(
                    label = "Web-Learned Facts",
                    checked = settings.p2pShareWebFacts,
                    onCheckedChange = {
                        onUpdateSharingScope(settings.p2pShareTaughtFacts, it, settings.p2pShareMemoryBank)
                    }
                )
                SharingToggleRow(
                    label = "memory_bank Distilled Memories",
                    checked = settings.p2pShareMemoryBank,
                    onCheckedChange = {
                        onUpdateSharingScope(settings.p2pShareTaughtFacts, settings.p2pShareWebFacts, it)
                    }
                )
            }
        }

        // 3. Nearby Peers & Direct Connect Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Hub,
                            contentDescription = null,
                            tint = semantic.nodeWeb
                        )
                        Text(
                            text = "Nearby & Direct Peers",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    IconButton(onClick = onRefreshDiscovery) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh nearby peers")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = manualAddress,
                        onValueChange = { manualAddress = it },
                        placeholder = { Text("Friend IP:Port (e.g. 192.168.1.24:45123)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val parts = manualAddress.trim().split(":")
                            val host = parts.getOrNull(0).orEmpty()
                            val port = parts.getOrNull(1)?.toIntOrNull() ?: 0
                            if (host.isNotBlank() && port in 1..65535) {
                                onSyncWithPeer(host, port)
                            }
                        },
                        enabled = manualAddress.contains(":"),
                        modifier = Modifier.height(52.dp)
                    ) {
                        Text("Learn")
                    }
                }

                if (p2pState.discoveredPeers.isEmpty()) {
                    Text(
                        text = if (p2pState.isNodeActive) {
                            "Scanning local network for friends' Tabula nodes... or use Knowledge Packet exchange below for remote friends."
                        } else {
                            "Enable your P2P node above to discover nearby friends on Wi-Fi, or exchange Knowledge Packets below."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    p2pState.discoveredPeers.forEach { peer ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = peer.alias,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${peer.host}:${peer.port}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Button(onClick = { onSyncWithPeer(peer.host, peer.port) }) {
                                    Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Learn")
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Remote Friends Data Packet Exchange (Works across any network)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Share Knowledge Data With Remote Friends",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Send or paste a compact symbolic knowledge packet so friends' AIs learn from each other across any network.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            onBuildSharePacket { packet ->
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Tabula AI Knowledge Data")
                                    putExtra(Intent.EXTRA_TEXT, packet)
                                }
                                context.startActivity(Intent.createChooser(intent, "Share AI Knowledge Data"))
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("share_knowledge_packet_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share Data")
                    }

                    OutlinedButton(
                        onClick = {
                            onBuildSharePacket { packet ->
                                clipboard.setText(AnnotatedString(packet))
                            }
                        },
                        modifier = Modifier.height(40.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy packet", modifier = Modifier.size(16.dp))
                    }

                    OutlinedButton(
                        onClick = { showImportDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_knowledge_packet_button")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Learn Packet")
                    }
                }
            }
        }

        // 5. Peer Activity Log
        if (p2pState.logs.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Peer Network Log", style = MaterialTheme.typography.titleSmall)
                    p2pState.logs.take(8).forEach { log ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(semantic.nodeWeb)
                            )
                            Text(
                                text = log.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Learn From Friend's Data Packet") },
            text = {
                OutlinedTextField(
                    value = packetInput,
                    onValueChange = { packetInput = it },
                    label = { Text("Paste TABULA_PEER_DATA_V1:... packet") },
                    minLines = 4,
                    maxLines = 7,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onImportPacket(packetInput)
                        packetInput = ""
                        showImportDialog = false
                    },
                    enabled = packetInput.isNotBlank()
                ) {
                    Text("Learn Facts")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SharingToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
