package com.example.engine

import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

data class ParsedTriple(
    val subject: String,
    val predicate: String,
    val obj: String,
    val confidence: Float,
    val evidenceSentence: String
)

object TextParser {

    private val STOP_WORDS = setOf(
        "a", "an", "the", "and", "or", "but", "if", "then", "else", "when", "where", "why", "how",
        "what", "who", "whom", "which", "this", "that", "these", "those", "is", "are", "was", "were",
        "be", "been", "being", "have", "has", "had", "do", "does", "did", "will", "would", "shall",
        "should", "can", "could", "may", "might", "must", "in", "on", "at", "to", "for", "of", "with",
        "by", "from", "up", "about", "into", "over", "after", "beneath", "under", "above", "it", "its",
        "they", "them", "their", "he", "him", "his", "she", "her", "we", "our", "you", "your", "i",
        "me", "my", "also", "such", "as", "not", "no", "nor", "only", "own", "same", "so", "than",
        "too", "very", "just", "often", "usually", "generally", "typically", "mainly", "especially",
        "however", "therefore", "moreover", "furthermore", "meanwhile", "including", "known", "called"
    )

    private val LEADING_ARTICLES = Regex("^(a|an|the|some|many|most|several|certain)\\s+", RegexOption.IGNORE_CASE)
    private val PAREN_CITATIONS = Regex("\\[[0-9a-zA-Z\\s,]+\\]|\\([^)]{40,}\\)")
    private val MULTI_SPACE = Regex("\\s+")
    private val PRONOUN_PREFIX = Regex("^(It|This|They|He|She|The system|The process|The concept)\\b", RegexOption.IGNORE_CASE)

    private data class RelationPattern(
        val predicate: String,
        val regex: Regex,
        val baseConfidence: Float,
        val swapSides: Boolean = false
    )

    private val RELATION_PATTERNS = listOf(
        RelationPattern(
            predicate = "defined_as",
            regex = Regex("^(.{2,60}?)\\s+(?:is defined as|refers to|means|denotes)\\s+(.{2,90})$", RegexOption.IGNORE_CASE),
            baseConfidence = 0.86f
        ),
        RelationPattern(
            predicate = "created_by",
            regex = Regex("^(.{2,60}?)\\s+(?:was|were)?\\s*(?:created|invented|developed|designed|discovered|founded|written|built|proposed)\\s+by\\s+(.{2,75})$", RegexOption.IGNORE_CASE),
            baseConfidence = 0.88f
        ),
        RelationPattern(
            predicate = "created",
            regex = Regex("^(.{2,55}?)\\s+(?:created|invented|developed|designed|discovered|founded|wrote|built|proposed)\\s+(?:the\\s+)?(.{2,75})$", RegexOption.IGNORE_CASE),
            baseConfidence = 0.84f
        ),
        RelationPattern(
            predicate = "located_in",
            regex = Regex("^(.{2,60}?)\\s+(?:is|are|was)?\\s*(?:located in|situated in|found in|headquartered in|based in)\\s+(.{2,70})$", RegexOption.IGNORE_CASE),
            baseConfidence = 0.87f
        ),
        RelationPattern(
            predicate = "has_capital",
            regex = Regex("^(?:the\\s+)?capital\\s+of\\s+(.{2,55}?)\\s+is\\s+(.{2,55})$", RegexOption.IGNORE_CASE),
            baseConfidence = 0.90f
        ),
        RelationPattern(
            predicate = "part_of",
            regex = Regex("^(.{2,60}?)\\s+(?:is|are)\\s+(?:a\\s+)?(?:part of|component of|branch of|subset of|type of|kind of|form of|class of)\\s+(.{2,75})$", RegexOption.IGNORE_CASE),
            baseConfidence = 0.85f
        ),
        RelationPattern(
            predicate = "used_for",
            regex = Regex("^(.{2,60}?)\\s+(?:is|are)\\s+(?:primarily\\s+|commonly\\s+|widely\\s+)?used\\s+(?:for|to|in)\\s+(.{2,85})$", RegexOption.IGNORE_CASE),
            baseConfidence = 0.82f
        ),
        RelationPattern(
            predicate = "uses",
            regex = Regex("^(.{2,60}?)\\s+(?:uses|utilizes|employs|relies on|depends on|requires)\\s+(.{2,80})$", RegexOption.IGNORE_CASE),
            baseConfidence = 0.80f
        ),
        RelationPattern(
            predicate = "contains",
            regex = Regex("^(.{2,60}?)\\s+(?:contains|consists of|comprises|includes|holds)\\s+(.{2,85})$", RegexOption.IGNORE_CASE),
            baseConfidence = 0.79f
        ),
        RelationPattern(
            predicate = "causes",
            regex = Regex("^(.{2,60}?)\\s+(?:causes|produces|generates|triggers|leads to|results in)\\s+(.{2,85})$", RegexOption.IGNORE_CASE),
            baseConfidence = 0.80f
        ),
        RelationPattern(
            predicate = "enables",
            regex = Regex("^(.{2,60}?)\\s+(?:enables|allows|supports|powers|drives)\\s+(.{2,85})$", RegexOption.IGNORE_CASE),
            baseConfidence = 0.78f
        ),
        RelationPattern(
            predicate = "occurred_in",
            regex = Regex("^(.{2,60}?)\\s+(?:was born in|occurred in|happened in|was released in|was established in|started in)\\s+(.{2,55})$", RegexOption.IGNORE_CASE),
            baseConfidence = 0.84f
        ),
        RelationPattern(
            predicate = "has_property",
            regex = Regex("^(.{2,55}?)\\s+(?:has|possesses|exhibits|features)\\s+(.{2,80})$", RegexOption.IGNORE_CASE),
            baseConfidence = 0.75f
        ),
        RelationPattern(
            predicate = "is_a",
            regex = Regex("^(.{2,55}?)\\s+(?:is|are|was|were)\\s+(?:a|an|the)\\s+(.{2,85})$", RegexOption.IGNORE_CASE),
            baseConfidence = 0.83f
        ),
        RelationPattern(
            predicate = "is_a",
            regex = Regex("^(.{2,50}?)\\s+(?:is|are)\\s+([a-zA-Z0-9\\s\\-]{3,65})$", RegexOption.IGNORE_CASE),
            baseConfidence = 0.70f
        )
    )

    fun canonicalize(raw: String): String {
        return raw
            .lowercase(Locale.US)
            .replace(PAREN_CITATIONS, " ")
            .replace(Regex("[^a-z0-9\\s\\-]"), " ")
            .replace(MULTI_SPACE, " ")
            .trim()
            .replace(LEADING_ARTICLES, "")
            .trim()
    }

    fun cleanDisplayPhrase(raw: String): String {
        var s = raw
            .replace(PAREN_CITATIONS, "")
            .replace(MULTI_SPACE, " ")
            .trim()
            .trimEnd('.', ',', ';', ':')
            .trim()
        s = s.replace(Regex("^(?:that|which|who|where|while|although|because)\\s+", RegexOption.IGNORE_CASE), "")
        if (s.length > 85) {
            val cut = s.lastIndexOf(' ', 80)
            s = if (cut > 20) s.substring(0, cut) else s.substring(0, 80)
        }
        return s.trim()
    }

    fun splitSentences(text: String): List<String> {
        val normalized = text
            .replace(PAREN_CITATIONS, "")
            .replace("\r\n", "\n")
            .replace("\n", " ")
            .replace(MULTI_SPACE, " ")
            .trim()
        if (normalized.isEmpty()) return emptyList()

        // Protect common abbreviations from splitting
        val protectedText = normalized
            .replace("e.g.", "e_g_")
            .replace("i.e.", "i_e_")
            .replace("Dr.", "Dr_")
            .replace("Mr.", "Mr_")
            .replace("Ms.", "Ms_")
            .replace("U.S.", "U_S_")
            .replace("et al.", "et_al_")

        return protectedText
            .split(Regex("(?<=[.!?])\\s+(?=[A-Z0-9\"])"))
            .map {
                it.replace("e_g_", "e.g.")
                    .replace("i_e_", "i.e.")
                    .replace("Dr_", "Dr.")
                    .replace("Mr_", "Mr.")
                    .replace("Ms_", "Ms.")
                    .replace("U_S_", "U.S.")
                    .replace("et_al_", "et al.")
                    .trim()
            }
            .filter { it.length in 14..320 }
    }

    fun extractTriples(
        text: String,
        defaultTopicSubject: String? = null,
        maxTriples: Int = 40
    ): List<ParsedTriple> {
        val sentences = splitSentences(text)
        val results = mutableListOf<ParsedTriple>()
        val seen = HashSet<String>()
        var activeSubject = defaultTopicSubject?.takeIf { it.isNotBlank() }

        for (sentence in sentences) {
            if (results.size >= maxTriples) break
            // Break compound clauses on "; " or ", and " or ", which "
            val clauses = sentence
                .split(Regex(";\\s+|,\\s+(?:and|which|while)\\s+"))
                .map { it.trim().trimEnd('.') }
                .filter { it.length >= 10 }

            for (clause in clauses) {
                if (results.size >= maxTriples) break
                val resolvedClause = if (activeSubject != null && PRONOUN_PREFIX.containsMatchIn(clause)) {
                    clause.replaceFirst(PRONOUN_PREFIX, activeSubject)
                } else {
                    clause
                }

                for (pattern in RELATION_PATTERNS) {
                    val match = pattern.regex.find(resolvedClause) ?: continue
                    val rawS = match.groupValues[1]
                    val rawO = match.groupValues[2]

                    val subjDisplay = cleanDisplayPhrase(if (pattern.swapSides) rawO else rawS)
                    val objDisplay = cleanDisplayPhrase(if (pattern.swapSides) rawS else rawO)

                    val subjKey = canonicalize(subjDisplay)
                    val objKey = canonicalize(objDisplay)

                    if (isValidPhrase(subjKey, subjDisplay) &&
                        isValidPhrase(objKey, objDisplay) &&
                        subjKey != objKey
                    ) {
                        val dedupKey = "$subjKey|${pattern.predicate}|$objKey"
                        if (seen.add(dedupKey)) {
                            results += ParsedTriple(
                                subject = subjDisplay,
                                predicate = pattern.predicate,
                                obj = objDisplay,
                                confidence = pattern.baseConfidence,
                                evidenceSentence = sentence
                            )
                            if (activeSubject == null && subjDisplay.split(" ").size <= 4) {
                                activeSubject = subjDisplay
                            }
                        }
                        break
                    }
                }
            }
        }
        return results
    }

    private fun isValidPhrase(key: String, display: String): Boolean {
        if (key.length < 2 || key.length > 72) return false
        if (key in STOP_WORDS) return false
        val words = key.split(" ").filter { it.isNotBlank() }
        if (words.isEmpty() || words.size > 11) return false
        if (words.all { it in STOP_WORDS }) return false
        if (display.startsWith("http", ignoreCase = true)) return false
        return true
    }

    fun tokenizeKeywords(text: String): List<String> {
        return text.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9\\s\\-]"), " ")
            .split(MULTI_SPACE)
            .map { it.trim() }
            .filter { it.length >= 2 && it !in STOP_WORDS }
            .distinct()
    }

    fun stemToken(token: String): String {
        var t = token.lowercase(Locale.US)
        if (t.length <= 4) return t
        val suffixes = listOf("ation", "ment", "ness", "ities", "ity", "ing", "ies", "ied", "ers", "ed", "es", "ly", "s")
        for (suf in suffixes) {
            if (t.endsWith(suf) && t.length - suf.length >= 3) {
                t = t.dropLast(suf.length)
                break
            }
        }
        return t
    }

    fun inferCategory(name: String, relatedPredicates: List<String>, relatedObjects: List<String>): String {
        val joined = (relatedPredicates + relatedObjects + name).joinToString(" ").lowercase(Locale.US)
        return when {
            joined.contains("located_in") || joined.contains("city") || joined.contains("country") ||
                joined.contains("continent") || joined.contains("capital") -> "place"
            joined.contains("born") || joined.contains("scientist") || joined.contains("author") ||
                joined.contains("inventor") || joined.contains("person") -> "person"
            joined.contains("software") || joined.contains("algorithm") || joined.contains("computer") ||
                joined.contains("language") || joined.contains("protocol") || joined.contains("ai") -> "technology"
            joined.contains("physics") || joined.contains("biology") || joined.contains("chemistry") ||
                joined.contains("cell") || joined.contains("energy") || joined.contains("quantum") -> "science"
            else -> "concept"
        }
    }

    fun bm25Score(queryTokens: List<String>, documentText: String, avgDocLen: Double = 120.0): Double {
        if (queryTokens.isEmpty() || documentText.isBlank()) return 0.0
        val docTokens = documentText.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(MULTI_SPACE)
            .filter { it.isNotBlank() }
            .map { stemToken(it) }
        if (docTokens.isEmpty()) return 0.0

        val freq = HashMap<String, Int>()
        for (t in docTokens) {
            freq[t] = (freq[t] ?: 0) + 1
        }
        val k1 = 1.5
        val b = 0.75
        val docLen = docTokens.size.toDouble()
        var score = 0.0
        for (q in queryTokens.map { stemToken(it) }.distinct()) {
            val tf = (freq[q] ?: 0).toDouble()
            if (tf > 0) {
                val idf = ln(2.0 + 1.0)
                val denom = tf + k1 * (1.0 - b + b * (docLen / avgDocLen))
                score += idf * ((tf * (k1 + 1.0)) / denom)
            }
        }
        return score
    }

    /**
     * Deterministic symbolic math evaluator (zero LLM). Returns null if input is not a pure arithmetic query.
     */
    fun tryEvaluateArithmetic(input: String): Double? {
        val cleaned = input.lowercase(Locale.US)
            .replace(Regex("^(?:calculate|compute|what is|evaluate|solve)\\s+"), "")
            .replace("×", "*")
            .replace("÷", "/")
            .replace(" ", "")
            .trimEnd('?', '=')
        if (!cleaned.matches(Regex("[0-9.+\\-*/^()]+"))) return null
        if (!cleaned.any { it in listOf('+', '-', '*', '/', '^') }) return null

        return try {
            val parser = object {
                var pos = 0
                fun peek(): Char? = cleaned.getOrNull(pos)
                fun next(): Char = cleaned[pos++]

                fun parseExpr(): Double {
                    var x = parseTerm()
                    while (true) {
                        x = when (peek()) {
                            '+' -> { next(); x + parseTerm() }
                            '-' -> { next(); x - parseTerm() }
                            else -> return x
                        }
                    }
                }

                fun parseTerm(): Double {
                    var x = parseFactor()
                    while (true) {
                        x = when (peek()) {
                            '*' -> { next(); x * parseFactor() }
                            '/' -> {
                                next()
                                val d = parseFactor()
                                if (d == 0.0) throw ArithmeticException("Division by zero")
                                x / d
                            }
                            else -> return x
                        }
                    }
                }

                fun parseFactor(): Double {
                    if (peek() == '+') { next(); return parseFactor() }
                    if (peek() == '-') { next(); return -parseFactor() }
                    var x: Double
                    val start = pos
                    if (peek() == '(') {
                        next()
                        x = parseExpr()
                        if (peek() == ')') next()
                    } else {
                        while (peek()?.let { it.isDigit() || it == '.' } == true) next()
                        if (pos == start) throw IllegalArgumentException("Unexpected char")
                        x = cleaned.substring(start, pos).toDouble()
                    }
                    if (peek() == '^') {
                        next()
                        x = x.pow(parseFactor())
                    }
                    return x
                }
            }

            val result = parser.parseExpr()
            if (parser.pos == cleaned.length && result.isFinite()) result else null
        } catch (_: Exception) {
            null
        }
    }
}
