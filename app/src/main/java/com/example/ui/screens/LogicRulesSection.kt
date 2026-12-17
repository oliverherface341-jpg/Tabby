package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.db.LogicRuleEntity
import com.example.ui.theme.LocalTabulaColors

@Composable
fun LogicRulesSection(
    rules: List<LogicRuleEntity>,
    tripleCount: Int,
    onAddRule: (ruleName: String, premise1: String, premise2: String, conclusion: String) -> Unit,
    onToggleRule: (Long, Boolean) -> Unit,
    onDeleteRule: (Long) -> Unit,
    onRunRulesPass: () -> Unit
) {
    val semantic = LocalTabulaColors.current
    val predicateChoices = listOf(
        "is_a", "part_of", "located_in", "used_for", "contains", "causes", "created_by", "has_property"
    )

    var ruleName by remember { mutableStateOf("") }
    var premise1 by remember { mutableStateOf("part_of") }
    var premise2 by remember { mutableStateOf("located_in") }
    var conclusion by remember { mutableStateOf("located_in") }

    // Custom Logic Rule Builder Card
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
                    imageVector = Icons.Rounded.AccountTree,
                    contentDescription = null,
                    tint = semantic.nodeInferred
                )
                Text(
                    text = "If–Then Deduction Rule Builder",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            Text(
                text = "Teach Tabula symbolic logic chains: IF (X → Y) AND (Y → Z), THEN deduce (X → Z).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "IF (?X) --[$premise1]--> (?Y)\nAND (?Y) --[$premise2]--> (?Z)\nTHEN (?X) --[$conclusion]--> (?Z)",
                    style = MaterialTheme.typography.labelLarge,
                    color = semantic.nodeInferred,
                    modifier = Modifier.padding(12.dp)
                )
            }

            OutlinedTextField(
                value = ruleName,
                onValueChange = { ruleName = it },
                label = { Text("Rule Name (optional)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("logic_rule_name_input")
            )

            Text(
                text = "1. First Link (?X → ?Y)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PredicateChipRow(
                choices = predicateChoices,
                selected = premise1,
                onSelect = { premise1 = it }
            )

            Text(
                text = "2. Second Link (?Y → ?Z)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PredicateChipRow(
                choices = predicateChoices,
                selected = premise2,
                onSelect = { premise2 = it }
            )

            Text(
                text = "3. Deduced Conclusion (?X → ?Z)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PredicateChipRow(
                choices = predicateChoices,
                selected = conclusion,
                onSelect = { conclusion = it }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        onAddRule(ruleName, premise1, premise2, conclusion)
                        ruleName = ""
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("save_logic_rule_button")
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save Rule")
                }

                OutlinedButton(
                    onClick = onRunRulesPass,
                    enabled = tripleCount > 1 && rules.any { it.enabled },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("run_rules_pass_button")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Run Deduction")
                }
            }
        }
    }

    // Active Rules List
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
                text = "Active Deduction Rules (${rules.count { it.enabled }} / ${rules.size})",
                style = MaterialTheme.typography.titleMedium
            )

            if (rules.isEmpty()) {
                Text(
                    text = "No deduction rules configured yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                rules.forEach { rule ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = rule.ruleName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${rule.premise1Predicate} + ${rule.premise2Predicate} → ${rule.conclusionPredicate}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = semantic.nodeWeb
                                )
                                Text(
                                    text = buildString {
                                        append("${(rule.confidenceFactor * 100).toInt()}% weight")
                                        append(" • Fired ${rule.fireCount}x")
                                        if (rule.builtin) append(" • Starter")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Switch(
                                checked = rule.enabled,
                                onCheckedChange = { onToggleRule(rule.id, it) }
                            )

                            if (!rule.builtin) {
                                IconButton(onClick = { onDeleteRule(rule.id) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete rule",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PredicateChipRow(
    choices: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        choices.forEach { pred ->
            FilterChip(
                selected = selected == pred,
                onClick = { onSelect(pred) },
                label = { Text(pred) }
            )
        }
    }
}
