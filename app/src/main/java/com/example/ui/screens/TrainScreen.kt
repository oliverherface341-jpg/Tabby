package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.PsychologyAlt
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.KnowledgeTripleEntity
import com.example.data.db.LogicRuleEntity
import com.example.data.db.MemoryBankEntryEntity
import com.example.engine.BrainMetrics
import com.example.engine.BrainStage
import com.example.engine.TextParser
import com.example.ui.theme.LocalTabulaColors

@Composable
fun TrainScreen(
    metrics: BrainMetrics,
    triples: List<KnowledgeTripleEntity>,
    memories: List<MemoryBankEntryEntity>,
    logicRules: List<LogicRuleEntity>,
    onTeachTriple: (subject: String, predicate: String, obj: String) -> Unit,
    onIngestText: (title: String, body: String) -> Unit,
    onAddLogicRule: (ruleName: String, premise1: String, premise2: String, conclusion: String) -> Unit,
    onToggleLogicRule: (Long, Boolean) -> Unit,
    onDeleteLogicRule: (Long) -> Unit,
    onRunRulesPass: () -> Unit,
    onRecordQuizOutcome: (tripleId: Long?, memoryId: Long?, correct: Boolean) -> Unit,
    onResetBrain: () -> Unit,
    modifier: Modifier = Modifier
) {
    var trainMode by remember { mutableIntStateOf(0) } // 0 = Teach, 1 = Rules, 2 = Quiz & Study
    var subject by remember { mutableStateOf("") }
    var selectedPredicate by remember { mutableStateOf("is_a") }
    var obj by remember { mutableStateOf("") }

    var docTitle by remember { mutableStateOf("") }
    var docBody by remember { mutableStateOf("") }
    var showResetDialog by remember { mutableStateOf(false) }

    val semantic = LocalTabulaColors.current
    val previewTriples = remember(docBody, docTitle) {
        if (docBody.length < 16) emptyList()
        else TextParser.extractTriples(docBody, defaultTopicSubject = docTitle.ifBlank { null }, maxTriples = 20)
    }

    val predicates = listOf(
        "is_a", "located_in", "created_by", "uses", "used_for", "contains", "causes", "part_of", "has_property"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = trainMode == 0,
                onClick = { trainMode = 0 },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
                modifier = Modifier.testTag("train_tab_teach")
            ) {
                Text("Teach")
            }
            SegmentedButton(
                selected = trainMode == 1,
                onClick = { trainMode = 1 },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
                modifier = Modifier.testTag("train_tab_rules")
            ) {
                Text("Rules (${logicRules.count { it.enabled }})")
            }
            SegmentedButton(
                selected = trainMode == 2,
                onClick = { trainMode = 2 },
                shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
                modifier = Modifier.testTag("train_tab_quiz")
            ) {
                Text("Quiz")
            }
        }

        if (trainMode == 1) {
            LogicRulesSection(
                rules = logicRules,
                tripleCount = metrics.tripleCount,
                onAddRule = onAddLogicRule,
                onToggleRule = onToggleLogicRule,
                onDeleteRule = onDeleteLogicRule,
                onRunRulesPass = onRunRulesPass
            )
            Spacer(Modifier.height(12.dp))
        } else if (trainMode == 2) {
            StudyQuizSection(
                triples = triples,
                memories = memories,
                onRecordOutcome = onRecordQuizOutcome
            )
            Spacer(Modifier.height(12.dp))
        } else {
        // Growth Ladder Card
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoGraph,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Cognitive Growth: ${metrics.stage.label}",
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                Text(
                    text = metrics.stage.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                LinearProgressIndicator(
                    progress = { metrics.progressToNextStage },
                    color = semantic.nodeTaught,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    BrainStage.entries.forEach { stage ->
                        val reached = metrics.tripleCount >= stage.minTriples
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = if (reached) semantic.nodeTaught else MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stage.label.split(" ").first(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (reached) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Direct Symbolic Triple Builder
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.School,
                        contentDescription = null,
                        tint = semantic.nodeTaught
                    )
                    Text(
                        text = stringResource(R.string.teach_fact_title),
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text("Subject (e.g., Quantum Computer)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("teach_subject_input")
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    predicates.forEach { pred ->
                        FilterChip(
                            selected = selectedPredicate == pred,
                            onClick = { selectedPredicate = pred },
                            label = { Text(pred) }
                        )
                    }
                }

                OutlinedTextField(
                    value = obj,
                    onValueChange = { obj = it },
                    label = { Text("Object (e.g., Qubits)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("teach_object_input")
                )

                Button(
                    onClick = {
                        onTeachTriple(subject, selectedPredicate, obj)
                        subject = ""
                        obj = ""
                    },
                    enabled = subject.isNotBlank() && obj.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("teach_fact_button")
                ) {
                    Text("Commit Symbolic Fact")
                }
            }
        }

        // Batch Text / Article Parser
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PsychologyAlt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                    Text(
                        text = "Parse & Learn From Text",
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                OutlinedTextField(
                    value = docTitle,
                    onValueChange = { docTitle = it },
                    label = { Text("Topic Title (optional, resolves pronouns)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = docBody,
                    onValueChange = { docBody = it },
                    label = { Text("Paste sentences or an article...") },
                    minLines = 4,
                    maxLines = 7,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ingest_text_input")
                )

                if (previewTriples.isNotEmpty()) {
                    Text(
                        text = "Live Parser Preview: ${previewTriples.size} symbolic fact(s) detected",
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.nodeTaught
                    )
                    previewTriples.take(3).forEach { p ->
                        Text(
                            text = "• (${p.subject}) --[${p.predicate}]--> (${p.obj})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Button(
                    onClick = {
                        onIngestText(docTitle, docBody)
                        docTitle = ""
                        docBody = ""
                    },
                    enabled = docBody.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ingest_text_button")
                ) {
                    Text("Extract & Learn Facts")
                }
            }
        }

        // Reset to Tabula Rasa
        OutlinedButton(
            onClick = { showResetDialog = true },
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.error
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
                .testTag("reset_brain_button")
        ) {
            Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Reset Brain to Tabula Rasa")
        }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Reset to Tabula Rasa?") },
            text = { Text("This clears all learned concepts, symbolic triples, crawled documents, and chat history so you can train Tabula from scratch again.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        onResetBrain()
                    }
                ) {
                    Text("Reset", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
