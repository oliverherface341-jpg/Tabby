package com.example

import com.example.data.db.KnowledgeTripleEntity
import com.example.data.db.MemoryBankEntryEntity
import com.example.engine.BrainStage
import com.example.engine.KnowledgeGraphEngine
import com.example.engine.StudyQuizEngine
import com.example.engine.StudyTopicMode
import com.example.engine.TextParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SymbolicEngineUnitTest {

    @Test
    fun extractsSymbolicTriplesAndResolvesPronouns() {
        val sample = "Photosynthesis is a biological process used by plants. It converts light energy into chemical energy. It occurs in chloroplasts."
        val triples = TextParser.extractTriples(sample, defaultTopicSubject = "Photosynthesis")

        assertTrue(triples.isNotEmpty())
        assertTrue(triples.any { it.subject.equals("Photosynthesis", ignoreCase = true) && it.predicate == "is_a" })
    }

    @Test
    fun evaluatesSymbolicArithmeticDeterministically() {
        val value = TextParser.tryEvaluateArithmetic("What is (12 + 8) * 3 - 4?")
        assertNotNull(value)
        assertEquals(56.0, value!!, 0.0001)
    }

    @Test
    fun computesCognitiveStageProgression() {
        assertEquals(BrainStage.TABULA_RASA, BrainStage.fromTripleCount(0))
        assertEquals(BrainStage.SEEDLING, BrainStage.fromTripleCount(5))
        assertEquals(BrainStage.APPRENTICE, BrainStage.fromTripleCount(40))
        assertEquals(BrainStage.SCHOLAR, BrainStage.fromTripleCount(150))
        assertEquals(BrainStage.FUNCTIONAL_AI, BrainStage.fromTripleCount(320))
    }

    @Test
    fun detectsFunctionalPredicateConflictsUnlessDismissed() {
        val triples = listOf(
            KnowledgeTripleEntity(
                id = 1,
                subjectKey = "france",
                subjectDisplay = "France",
                predicate = "has_capital",
                objectKey = "paris",
                objectDisplay = "Paris",
                confidence = 0.92f
            ),
            KnowledgeTripleEntity(
                id = 2,
                subjectKey = "france",
                subjectDisplay = "France",
                predicate = "has_capital",
                objectKey = "lyon",
                objectDisplay = "Lyon",
                confidence = 0.55f,
                contradictionCount = 1
            )
        )

        val found = KnowledgeGraphEngine.detectConflicts(triples, emptySet())
        assertEquals(1, found.size)
        assertEquals(2, found.first().candidates.size)

        val cleared = KnowledgeGraphEngine.detectConflicts(triples, setOf("france|has_capital"))
        assertTrue(cleared.isEmpty())
    }

    @Test
    fun generatesQuizDeckFromTriplesAndMemoryBank() {
        val triples = listOf(
            KnowledgeTripleEntity(id = 1, subjectKey = "kotlin", subjectDisplay = "Kotlin", predicate = "is_a", objectKey = "programming language", objectDisplay = "Programming Language"),
            KnowledgeTripleEntity(id = 2, subjectKey = "mars", subjectDisplay = "Mars", predicate = "is_a", objectKey = "planet", objectDisplay = "Planet"),
            KnowledgeTripleEntity(id = 3, subjectKey = "water", subjectDisplay = "Water", predicate = "is_a", objectKey = "molecule", objectDisplay = "Molecule")
        )
        val memories = listOf(
            MemoryBankEntryEntity(id = 10, memoryKey = "kotlin", title = "Kotlin", content = "Modern JVM language designed for Android.")
        )

        val deck = StudyQuizEngine.generateDeck(triples, memories, StudyTopicMode.ALL)
        assertTrue(deck.size >= 3)
        assertTrue(deck.all { it.correctAnswer in it.options })
    }
}

