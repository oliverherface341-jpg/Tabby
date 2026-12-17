package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.engine.BrainMetrics
import com.example.ui.TabulaViewModel
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.GraphScreen
import com.example.ui.screens.PeersScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TrainScreen
import com.example.ui.screens.WebStudyScreen
import com.example.ui.theme.LocalTabulaColors
import com.example.ui.theme.TabulaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TabulaTheme {
                TabulaApp()
            }
        }
    }
}

private enum class TabulaTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    ASSISTANT("assistant", R.string.tab_assistant, Icons.Rounded.Psychology, Icons.Outlined.Psychology),
    GRAPH("graph", R.string.tab_graph, Icons.Rounded.Hub, Icons.Outlined.Hub),
    WEB_STUDY("web_study", R.string.tab_crawler, Icons.Rounded.Language, Icons.Outlined.Language),
    PEERS("peers", R.string.tab_peers, Icons.Rounded.Groups, Icons.Outlined.Groups),
    TRAIN("train", R.string.tab_train, Icons.Rounded.School, Icons.Outlined.School)
}

@Composable
fun TabulaApp(viewModel: TabulaViewModel = viewModel()) {
    val metrics by viewModel.metrics.collectAsStateWithLifecycle()
    val nodes by viewModel.nodes.collectAsStateWithLifecycle()
    val triples by viewModel.triples.collectAsStateWithLifecycle()
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val frontier by viewModel.frontier.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val crawlerState by viewModel.crawlerState.collectAsStateWithLifecycle()
    val isThinking by viewModel.isThinking.collectAsStateWithLifecycle()
    val autoLearnOnUnknown by viewModel.autoLearnOnUnknown.collectAsStateWithLifecycle()
    val statusToast by viewModel.statusToast.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val memoryBank by viewModel.memoryBank.collectAsStateWithLifecycle()
    val logicRules by viewModel.logicRules.collectAsStateWithLifecycle()
    val conflicts by viewModel.conflicts.collectAsStateWithLifecycle()
    val driveSyncState by viewModel.driveSyncState.collectAsStateWithLifecycle()
    val p2pState by viewModel.p2pState.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(TabulaTab.ASSISTANT) }
    var showSettings by remember { mutableStateOf(false) }
    var openConflictsSignal by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }

    BackHandler(enabled = showSettings) {
        showSettings = false
    }

    LaunchedEffect(statusToast) {
        statusToast?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusToast()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 640.dp

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail && !showSettings) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        TabulaTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        Spacer(Modifier.height(12.dp))
                        TabulaTab.entries.forEach { tab ->
                            val selected = !showSettings && currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    showSettings = false
                                    currentTab = tab
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .statusBarsPadding()
                ) {
                    if (showSettings) {
                        SettingsScreen(
                            settings = settings,
                            metrics = metrics,
                            driveSyncState = driveSyncState,
                            memoryBank = memoryBank,
                            hasDriveToken = !viewModel.currentDriveToken().isNullOrBlank(),
                            onBack = { showSettings = false },
                            onDriveTokenGranted = viewModel::onDriveAccessTokenGranted,
                            onToggleUseGoogleDrive = viewModel::setUseGoogleDrive,
                            onToggleAutoSyncDrive = viewModel::setAutoSyncDrive,
                            onDisconnectDrive = viewModel::disconnectDrive,
                            onSyncDriveNow = { viewModel.syncMemoryBankToDrive() },
                            onRestoreDriveNow = { viewModel.restoreMemoryBankFromDrive() },
                            onSaveDeviceBackup = viewModel::saveMemoryBankOnDevice,
                            onRestoreDeviceBackup = viewModel::restoreMemoryBankFromDevice,
                            onApplyPreset = viewModel::applyCapacityPreset,
                            onUpdateCustomParameters = viewModel::updateCustomParameters,
                            onConsolidateMemoryBank = viewModel::consolidateToMemoryBank,
                            onToggleMemoryPinned = viewModel::toggleMemoryPinned,
                            onDeleteMemoryEntry = viewModel::deleteMemoryEntry,
                            onShowMessage = viewModel::showMessage,
                            modifier = Modifier
                                .weight(1f)
                                .navigationBarsPadding()
                        )
                    } else {
                        CognitiveHeaderBar(
                            metrics = metrics,
                            conflictCount = conflicts.size,
                            isCrawling = crawlerState.isAutoStudying,
                            useDrive = settings.useGoogleDrive,
                            onOpenConflicts = {
                                currentTab = TabulaTab.GRAPH
                                openConflictsSignal++
                            },
                            onOpenSettings = { showSettings = true }
                        )

                        when (currentTab) {
                            TabulaTab.ASSISTANT -> AssistantScreen(
                                messages = chatMessages,
                                metrics = metrics,
                                isThinking = isThinking,
                                autoLearnOnUnknown = autoLearnOnUnknown,
                                onToggleAutoLearn = viewModel::toggleAutoLearnOnUnknown,
                                onSendMessage = viewModel::sendChatMessage,
                                onFeedback = viewModel::giveFeedback,
                                onSaveToMemoryBank = viewModel::retainMessageInMemoryBank,
                                modifier = Modifier.weight(1f)
                            )

                            TabulaTab.GRAPH -> GraphScreen(
                                nodes = nodes,
                                triples = triples,
                                conflicts = conflicts,
                                openConflictsSignal = openConflictsSignal,
                                onBoostTriple = viewModel::boostTriple,
                                onDeleteTriple = viewModel::deleteTriple,
                                onResolveConflictWinner = viewModel::resolveConflictKeepWinner,
                                onResolveConflictKeepBoth = viewModel::resolveConflictKeepBoth,
                                onDismissFlaggedTriple = viewModel::dismissFlaggedTriple,
                                onCrawlConcept = { concept ->
                                    viewModel.crawlTopicOrUrl(concept)
                                    currentTab = TabulaTab.WEB_STUDY
                                },
                                onGeneratePythonSnapshot = viewModel::generatePythonSnapshot,
                                modifier = Modifier.weight(1f)
                            )

                            TabulaTab.WEB_STUDY -> WebStudyScreen(
                                crawlerState = crawlerState,
                                frontier = frontier,
                                documents = documents,
                                onToggleAutoStudy = viewModel::toggleAutoStudy,
                                onCrawlNow = viewModel::crawlTopicOrUrl,
                                modifier = Modifier.weight(1f)
                            )

                            TabulaTab.PEERS -> PeersScreen(
                                settings = settings,
                                p2pState = p2pState,
                                onToggleP2p = viewModel::setP2pEnabled,
                                onSaveIdentity = viewModel::saveP2pIdentity,
                                onUpdateSharingScope = viewModel::updateP2pSharingScope,
                                onRefreshDiscovery = viewModel::refreshPeerDiscovery,
                                onSyncWithPeer = viewModel::syncWithPeer,
                                onBuildSharePacket = viewModel::buildSharePacket,
                                onImportPacket = viewModel::importSharePacket,
                                modifier = Modifier.weight(1f)
                            )

                            TabulaTab.TRAIN -> TrainScreen(
                                metrics = metrics,
                                triples = triples,
                                memories = memoryBank,
                                logicRules = logicRules,
                                onTeachTriple = viewModel::teachTriple,
                                onIngestText = viewModel::ingestRawText,
                                onAddLogicRule = viewModel::addLogicRule,
                                onToggleLogicRule = viewModel::toggleLogicRule,
                                onDeleteLogicRule = viewModel::deleteLogicRule,
                                onRunRulesPass = viewModel::runLogicRulesMaterialization,
                                onRecordQuizOutcome = viewModel::recordQuizOutcome,
                                onResetBrain = { viewModel.resetBrain(preserveMemoryBank = false) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CognitiveHeaderBar(
    metrics: BrainMetrics,
    conflictCount: Int,
    isCrawling: Boolean,
    useDrive: Boolean,
    onOpenConflicts: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val semantic = LocalTabulaColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Tabula",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isCrawling) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(semantic.nodeTaught)
                            )
                        }
                        Text(
                            text = metrics.stage.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (conflictCount > 0) {
                    Surface(
                        onClick = onOpenConflicts,
                        shape = RoundedCornerShape(10.dp),
                        color = semantic.nodeInferred.copy(alpha = 0.16f),
                        modifier = Modifier.testTag("header_conflicts_badge")
                    ) {
                        Text(
                            text = "$conflictCount conflict${if (conflictCount == 1) "" else "s"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.nodeInferred,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 14.dp)
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${metrics.nodeCount} nodes • ${metrics.tripleCount} facts",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (useDrive) {
                        Text(
                            text = "Drive Sync On",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.nodeWeb
                        )
                    }
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("open_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.open_settings),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        LinearProgressIndicator(
            progress = { metrics.progressToNextStage },
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
        )
    }
}
