package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.db.KnowledgeTripleEntity
import com.example.data.db.MemoryBankEntryEntity
import com.example.engine.QuizQuestion
import com.example.engine.StudyQuizEngine
import com.example.engine.StudyTopicMode
import com.example.ui.theme.LocalTabulaColors

@Composable
fun StudyQuizSection(
    triples: List<KnowledgeTripleEntity>,
    memories: List<MemoryBankEntryEntity>,
    onRecordOutcome: (tripleId: Long?, memoryId: Long?, correct: Boolean) -> Unit
) {
    val semantic = LocalTabulaColors.current
    var studyFormat by remember { mutableIntStateOf(0) } // 0 = Quiz, 1 = Flashcards
    var topicMode by remember { mutableStateOf(StudyTopicMode.ALL) }
    var selectedTopicKey by remember { mutableStateOf<String?>(null) }
    var deckSeed by remember { mutableIntStateOf(0) }

    val topTopics = remember(triples) { StudyQuizEngine.extractTopTopics(triples) }
    val deck: List<QuizQuestion> = remember(triples.size, memories.size, topicMode, selectedTopicKey, deckSeed) {
        StudyQuizEngine.generateDeck(
            triples = triples,
            memories = memories,
            mode = topicMode,
            selectedConceptKey = selectedTopicKey,
            maxQuestions = 10
        )
    }

    var currentIndex by remember(deck) { mutableIntStateOf(0) }
    var correctCount by remember(deckSeed, topicMode, selectedTopicKey) { mutableIntStateOf(0) }
    var answeredCount by remember(deckSeed, topicMode, selectedTopicKey) { mutableIntStateOf(0) }
    var streak by remember(deckSeed, topicMode, selectedTopicKey) { mutableIntStateOf(0) }
    var selectedOption by remember(currentIndex, deck) { mutableStateOf<String?>(null) }
    var cardFlipped by remember(currentIndex, deck) { mutableStateOf(false) }

    // Controls Header Card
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
                        imageVector = Icons.Rounded.Quiz,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Two-Way Study Partner",
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                if (answeredCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = semantic.nodeTaught.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "$correctCount/$answeredCount • Streak $streak",
                            style = MaterialTheme.typography.labelMedium,
                            color = semantic.nodeTaught,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = studyFormat == 0,
                    onClick = { studyFormat = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                ) {
                    Text("Multiple Choice")
                }
                SegmentedButton(
                    selected = studyFormat == 1,
                    onClick = { studyFormat = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                ) {
                    Text("Flashcards")
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StudyTopicMode.entries.forEach { mode ->
                    FilterChip(
                        selected = topicMode == mode,
                        onClick = {
                            topicMode = mode
                            if (mode == StudyTopicMode.BY_CONCEPT && selectedTopicKey == null) {
                                selectedTopicKey = topTopics.firstOrNull()?.first
                            }
                        },
                        label = { Text(mode.label) }
                    )
                }
            }

            AnimatedVisibility(visible = topicMode == StudyTopicMode.BY_CONCEPT && topTopics.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    topTopics.forEach { (key, display) ->
                        FilterChip(
                            selected = selectedTopicKey == key,
                            onClick = { selectedTopicKey = key },
                            label = { Text(display) }
                        )
                    }
                }
            }
        }
    }

    if (deck.isEmpty()) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    text = "Not Enough Learned Material Yet",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Teach a few symbolic facts, study a topic on the web, or save entries in your memory_bank to generate quizzes and flashcards.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    if (currentIndex >= deck.size) {
        // Session Complete Summary Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, semantic.nodeTaught.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = semantic.nodeTaught,
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = "Study Session Complete!",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = "Score: $correctCount out of $answeredCount • Tabula updated triple confidence & memory recall counts from your answers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = {
                        deckSeed++
                        currentIndex = 0
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Start Fresh Deck")
                }
            }
        }
        return
    }

    val current = deck[currentIndex]
    val progress = (currentIndex + 1).toFloat() / deck.size.toFloat()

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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Card ${currentIndex + 1} of ${deck.size}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                if (current.subjectTag.isNotBlank()) {
                    Text(
                        text = current.subjectTag,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LinearProgressIndicator(
                progress = { progress },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )

            Text(
                text = current.prompt,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Text(
                text = current.hint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (studyFormat == 0 && current.options.size >= 2) {
                // Multiple Choice Quiz
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    current.options.forEach { option ->
                        val isAnswered = selectedOption != null
                        val isChosen = selectedOption == option
                        val isCorrect = option == current.correctAnswer

                        val borderColor = when {
                            !isAnswered -> MaterialTheme.colorScheme.outline
                            isCorrect -> semantic.nodeTaught
                            isChosen -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        }
                        val bgColor = when {
                            !isAnswered -> MaterialTheme.colorScheme.surfaceVariant
                            isCorrect -> semantic.nodeTaught.copy(alpha = 0.16f)
                            isChosen -> MaterialTheme.colorScheme.errorContainer
                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        }

                        Surface(
                            onClick = {
                                if (!isAnswered) {
                                    selectedOption = option
                                    val right = option == current.correctAnswer
                                    answeredCount++
                                    if (right) {
                                        correctCount++
                                        streak++
                                    } else {
                                        streak = 0
                                    }
                                    onRecordOutcome(current.sourceTripleId, current.sourceMemoryId, right)
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = bgColor,
                            border = BorderStroke(1.dp, borderColor),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = option,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = selectedOption != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = current.explanation,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { currentIndex++ },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("quiz_next_button")
                        ) {
                            Text(if (currentIndex + 1 < deck.size) "Next Question" else "Finish Deck")
                        }
                    }
                }
            } else {
                // Flashcard Active Recall Mode
                Surface(
                    onClick = { cardFlipped = !cardFlipped },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        if (cardFlipped) semantic.nodeTaught else MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("flashcard_surface")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!cardFlipped) {
                            Icon(
                                imageVector = Icons.Rounded.Flip,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = "Tap card to reveal symbolic answer",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Text(
                                text = current.correctAnswer,
                                style = MaterialTheme.typography.titleLarge,
                                color = semantic.nodeTaught,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = current.explanation,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                if (cardFlipped) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                answeredCount++
                                streak = 0
                                onRecordOutcome(current.sourceTripleId, current.sourceMemoryId, false)
                                currentIndex++
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Review Again")
                        }
                        Button(
                            onClick = {
                                answeredCount++
                                correctCount++
                                streak++
                                onRecordOutcome(current.sourceTripleId, current.sourceMemoryId, true)
                                currentIndex++
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = semantic.nodeTaught,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Got It")
                        }
                    }
                }
            }
        }
    }
}
