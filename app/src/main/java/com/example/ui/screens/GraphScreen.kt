package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.db.ConceptNodeEntity
import com.example.data.db.KnowledgeTripleEntity
import com.example.engine.KnowledgeConflict
import com.example.ui.theme.LocalTabulaColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GraphScreen(
    nodes: List<ConceptNodeEntity>,
    triples: List<KnowledgeTripleEntity>,
    conflicts: List<KnowledgeConflict>,
    openConflictsSignal: Int,
    onBoostTriple: (KnowledgeTripleEntity) -> Unit,
    onDeleteTriple: (Long) -> Unit,
    onResolveConflictWinner: (KnowledgeConflict, Long) -> Unit,
    onResolveConflictKeepBoth: (KnowledgeConflict) -> Unit,
    onDismissFlaggedTriple: (Long) -> Unit,
    onCrawlConcept: (String) -> Unit,
    onGeneratePythonSnapshot: () -> String,
    modifier: Modifier = Modifier
) {
    var viewMode by remember { mutableStateOf(0) } // 0 = Graph Canvas, 1 = Triples List, 2 = Conflicts
    var searchQuery by remember { mutableStateOf("") }
    var sourceFilter by remember { mutableStateOf("ALL") }
    var selectedNode by remember { mutableStateOf<ConceptNodeEntity?>(null) }
    var showPythonSheet by remember { mutableStateOf(false) }

    LaunchedEffect(openConflictsSignal) {
        if (openConflictsSignal > 0) {
            viewMode = 2
        }
    }

    val filteredTriples = remember(triples, searchQuery, sourceFilter) {
        triples.filter { t ->
            val matchesSource = sourceFilter == "ALL" || t.sourceType == sourceFilter
            val q = searchQuery.trim().lowercase()
            val matchesQuery = q.isEmpty() ||
                t.subjectDisplay.lowercase().contains(q) ||
                t.predicate.lowercase().contains(q) ||
                t.objectDisplay.lowercase().contains(q)
            matchesSource && matchesQuery
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                SegmentedButton(
                    selected = viewMode == 0,
                    onClick = { viewMode = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3)
                ) {
                    Text("Map", maxLines = 1)
                }
                SegmentedButton(
                    selected = viewMode == 1,
                    onClick = { viewMode = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3)
                ) {
                    Text("Facts (${triples.size})", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                SegmentedButton(
                    selected = viewMode == 2,
                    onClick = { viewMode = 2 },
                    shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
                    modifier = Modifier.testTag("graph_tab_conflicts")
                ) {
                    Text(
                        text = if (conflicts.isNotEmpty()) "Conflicts (${conflicts.size})" else "Conflicts",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            OutlinedButton(
                onClick = { showPythonSheet = true },
                modifier = Modifier.testTag("python_snapshot_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Code,
                    contentDescription = "Export Python snapshot",
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        if (viewMode == 2) {
            ConflictReviewSection(
                conflicts = conflicts,
                onKeepWinner = onResolveConflictWinner,
                onKeepBoth = onResolveConflictKeepBoth,
                onDismissFlagged = onDismissFlaggedTriple,
                onDeleteTriple = onDeleteTriple,
                modifier = Modifier.weight(1f)
            )
        } else if (nodes.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Hub,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Knowledge Graph is Empty",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Teach a symbolic fact or start Web Study to watch concept nodes and relational edges form here in real time.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else if (viewMode == 0) {
            // Interactive Canvas Knowledge Graph
            InteractiveGraphCanvas(
                nodes = nodes.take(32),
                triples = triples,
                selectedNode = selectedNode,
                onSelectNode = { selectedNode = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )

            // Selected Concept Inspector
            val activeNode = selectedNode ?: nodes.firstOrNull()
            if (activeNode != null) {
                val connected = remember(activeNode, triples) {
                    triples.filter {
                        it.subjectKey == activeNode.canonicalName || it.objectKey == activeNode.canonicalName
                    }.take(4)
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeNode.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${activeNode.category.uppercase()} • ${activeNode.mentionCount} mentions • ${(activeNode.activationScore * 100).toInt()}% activation",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(onClick = { onCrawlConcept(activeNode.displayName) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Language,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Deepen")
                            }
                        }
                        connected.forEach { t ->
                            Text(
                                text = "• (${t.subjectDisplay}) --[${t.predicate}]--> (${t.objectDisplay})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        } else {
            // Search & Filter Triples Inspector
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search subject, predicate, or object...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "ALL" to "All",
                    KnowledgeTripleEntity.SOURCE_WEB_SCRAPE to "Web Scraped",
                    KnowledgeTripleEntity.SOURCE_USER_TAUGHT to "User Taught",
                    KnowledgeTripleEntity.SOURCE_PEER_P2P to "Peer Shared"
                ).forEach { (code, label) ->
                    FilterChip(
                        selected = sourceFilter == code,
                        onClick = { sourceFilter = code },
                        label = { Text(label) }
                    )
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(filteredTriples, key = { it.id }) { triple ->
                    TripleItemCard(
                        triple = triple,
                        onBoost = { onBoostTriple(triple) },
                        onDelete = { onDeleteTriple(triple.id) }
                    )
                }
            }
        }
    }

    if (showPythonSheet) {
        val clipboard = LocalClipboardManager.current
        val pythonCode = remember(nodes, triples) { onGeneratePythonSnapshot() }
        ModalBottomSheet(onDismissRequest = { showPythonSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Symbolic Graph (Python Export)",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Button(onClick = {
                        clipboard.setText(AnnotatedString(pythonCode))
                        showPythonSheet = false
                    }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy")
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                ) {
                    Text(
                        text = pythonCode,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun InteractiveGraphCanvas(
    nodes: List<ConceptNodeEntity>,
    triples: List<KnowledgeTripleEntity>,
    selectedNode: ConceptNodeEntity?,
    onSelectNode: (ConceptNodeEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalTabulaColors.current
    val textMeasurer: TextMeasurer = rememberTextMeasurer()
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    val surfaceBg = MaterialTheme.colorScheme.surface
    val outlineColor = MaterialTheme.colorScheme.outline
    val labelColor = MaterialTheme.colorScheme.onSurface

    // Precompute deterministic radial-cluster positions in normalized [-1, 1] space
    val nodePositions = remember(nodes) {
        val map = HashMap<String, Offset>()
        val count = nodes.size.coerceAtLeast(1)
        nodes.forEachIndexed { idx, node ->
            if (idx == 0) {
                map[node.canonicalName] = Offset(0f, 0f)
            } else {
                val ring = if (idx <= 8) 0.42f else if (idx <= 20) 0.72f else 0.94f
                val angle = (idx * 2.399963) // Golden angle spiral for clean distribution
                map[node.canonicalName] = Offset(
                    x = (cos(angle) * ring).toFloat(),
                    y = (sin(angle) * ring).toFloat()
                )
            }
        }
        map
    }

    val nodeColorMap = remember(nodes, triples, semantic) {
        val edgeOrigin = HashMap<String, String>()
        for (t in triples) {
            edgeOrigin.putIfAbsent(t.subjectKey, t.sourceType)
        }
        nodes.associate { n ->
            val color = when {
                n.activationScore > 0.85f -> semantic.nodeInferred
                edgeOrigin[n.canonicalName] == KnowledgeTripleEntity.SOURCE_USER_TAUGHT -> semantic.nodeTaught
                else -> semantic.nodeWeb
            }
            n.canonicalName to color
        }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = surfaceBg,
        border = BorderStroke(1.dp, outlineColor),
        modifier = modifier
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(nodes) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            panOffset += dragAmount
                        }
                    }
                    .pointerInput(nodes, panOffset) {
                        detectTapGestures { tap ->
                            val center = Offset(size.width / 2f, size.height / 2f) + panOffset
                            val radiusScale = minOf(size.width, size.height) * 0.42f
                            val hit = nodes.minByOrNull { node ->
                                val norm = nodePositions[node.canonicalName] ?: Offset.Zero
                                val screenPos = center + Offset(norm.x * radiusScale, norm.y * radiusScale)
                                hypot(tap.x - screenPos.x, tap.y - screenPos.y)
                            }
                            if (hit != null) {
                                val norm = nodePositions[hit.canonicalName] ?: Offset.Zero
                                val screenPos = center + Offset(norm.x * radiusScale, norm.y * radiusScale)
                                if (hypot(tap.x - screenPos.x, tap.y - screenPos.y) < 64f) {
                                    onSelectNode(hit)
                                }
                            }
                        }
                    }
            ) {
                val center = Offset(size.width / 2f, size.height / 2f) + panOffset
                val scale = minOf(size.width, size.height) * 0.42f

                // Subtle lab grid rings
                listOf(0.38f, 0.72f, 1.0f).forEach { r ->
                    drawCircle(
                        color = semantic.subtleGrid.copy(alpha = 0.55f),
                        radius = scale * r,
                        center = center,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
                    )
                }

                val selectedKey = selectedNode?.canonicalName

                // Draw edges
                for (t in triples) {
                    val p1 = nodePositions[t.subjectKey] ?: continue
                    val p2 = nodePositions[t.objectKey] ?: continue
                    val sPos = center + Offset(p1.x * scale, p1.y * scale)
                    val ePos = center + Offset(p2.x * scale, p2.y * scale)
                    val isHighlighted = selectedKey != null && (t.subjectKey == selectedKey || t.objectKey == selectedKey)
                    drawLine(
                        color = if (isHighlighted) semantic.nodeWeb else semantic.edgeGlow.copy(alpha = 0.65f),
                        start = sPos,
                        end = ePos,
                        strokeWidth = if (isHighlighted) 2.5.dp.toPx() else 1.2.dp.toPx()
                    )
                }

                // Draw nodes + labels
                for (node in nodes) {
                    val norm = nodePositions[node.canonicalName] ?: continue
                    val pos = center + Offset(norm.x * scale, norm.y * scale)
                    val isSelected = node.canonicalName == selectedKey
                    val nodeRadius = (10f + (node.mentionCount.coerceAtMost(8) * 1.8f)).dp.toPx() / 2.2f
                    val color = nodeColorMap[node.canonicalName] ?: semantic.nodeWeb

                    if (isSelected) {
                        drawCircle(
                            color = color.copy(alpha = 0.25f),
                            radius = nodeRadius + 10.dp.toPx(),
                            center = pos
                        )
                    }
                    drawCircle(
                        color = color,
                        radius = nodeRadius,
                        center = pos
                    )

                    val shortLabel = if (node.displayName.length > 15) {
                        node.displayName.take(14) + "…"
                    } else {
                        node.displayName
                    }
                    val layoutResult = textMeasurer.measure(
                        text = shortLabel,
                        style = TextStyle(
                            color = labelColor,
                            fontSize = if (isSelected) 12.sp else 10.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    )
                    drawText(
                        textLayoutResult = layoutResult,
                        topLeft = Offset(
                            x = pos.x - layoutResult.size.width / 2f,
                            y = pos.y + nodeRadius + 4.dp.toPx()
                        )
                    )
                }
            }

            // Legend overlay
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(surfaceBg.copy(alpha = 0.85f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendDot("Web", semantic.nodeWeb)
                LegendDot("Taught", semantic.nodeTaught)
                LegendDot("Hub", semantic.nodeInferred)
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun TripleItemCard(
    triple: KnowledgeTripleEntity,
    onBoost: () -> Unit,
    onDelete: () -> Unit
) {
    val semantic = LocalTabulaColors.current
    val badgeColor = if (triple.sourceType == KnowledgeTripleEntity.SOURCE_USER_TAUGHT) {
        semantic.nodeTaught
    } else {
        semantic.nodeWeb
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "(${triple.subjectDisplay}) --[${triple.predicate}]--> (${triple.objectDisplay})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${(triple.confidence * 100).toInt()}% conf",
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor
                    )
                    Text(
                        text = "• ${triple.reinforcementCount}x reinforced",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onBoost) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Reinforce triple",
                    tint = semantic.nodeTaught,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete triple",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
