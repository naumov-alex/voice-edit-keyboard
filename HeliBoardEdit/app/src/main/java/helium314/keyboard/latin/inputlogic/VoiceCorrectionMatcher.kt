// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.inputlogic

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

internal object VoiceCorrectionMatcher {
    private const val MAX_CORRECTION_LENGTH = 120
    private const val MAX_CORRECTION_WORDS = 12
    private val words = Regex("[\\p{L}\\p{N}]+(?:['’][\\p{L}\\p{N}]+)*")
    private val sentenceBreak = Regex("[.!?…\\r\\n]")
    private val latinSounds = Regex("tch|sh|ch|zh|sch|ph|ck|qu|ee|oo|ai|ay|[cqwx]")
    private val englishQuestionWords = setOf("how", "what", "when", "where", "which", "who", "whom", "whose", "why")
    private val cyrillic = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e",
        'ё' to "yo", 'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k",
        'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r",
        'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts",
        'ч' to "ch", 'ш' to "sh", 'щ' to "sh", 'ъ' to "", 'ы' to "i", 'ь' to "",
        'э' to "e", 'ю' to "yu", 'я' to "ya",
    )
    private val kana = buildMap {
        val rows = listOf(
            "あいうえお" to "a i u e o", "かきくけこ" to "ka ki ku ke ko",
            "さしすせそ" to "sa shi su se so", "たちつてと" to "ta chi tsu te to",
            "なにぬねの" to "na ni nu ne no", "はひふへほ" to "ha hi fu he ho",
            "まみむめも" to "ma mi mu me mo", "やゆよ" to "ya yu yo",
            "らりるれろ" to "ra ri ru re ro", "わをん" to "wa o n",
            "がぎぐげご" to "ga gi gu ge go", "ざじずぜぞ" to "za ji zu ze zo",
            "だぢづでど" to "da ji zu de do", "ばびぶべぼ" to "ba bi bu be bo",
            "ぱぴぷぺぽ" to "pa pi pu pe po", "ぁぃぅぇぉゃゅょ" to "a i u e o ya yu yo",
        )
        for ((symbols, sounds) in rows) {
            symbols.asIterable().zip(sounds.split(' ')).forEach { (hiragana, sound) ->
                put(hiragana, sound)
                put(hiragana + 0x60, sound)
            }
        }
    }

    data class Replacement(val start: Int, val end: Int, val text: String)

    data class Attempt(val spoken: String, val replacement: Replacement?)

    fun plan(
        text: String,
        spoken: String,
        startsAtFieldBoundary: Boolean,
        endsAtFieldBoundary: Boolean,
        detectLanguage: () -> String? = { null },
    ): List<Attempt> {
        val language by lazy { detectLanguage() ?: dominantLanguage(text) }
        val query = words.findAll(spoken).toList()
        if (query.isEmpty()) return emptyList()

        val phrase = spoken.substring(query.first().range.first, query.last().range.last + 1)
        if (phrase.length > MAX_CORRECTION_LENGTH || query.size > MAX_CORRECTION_WORDS) {
            return listOf(Attempt(phrase, null))
        }
        val wholeMatch = find(text, phrase, startsAtFieldBoundary, endsAtFieldBoundary) { language }
        if (wholeMatch != null || query.size == 1) return listOf(Attempt(phrase, wholeMatch))

        val attempts = query.map { word ->
            Attempt(word.value, find(text, word.value, startsAtFieldBoundary, endsAtFieldBoundary) { language })
        }
        return attempts.map { attempt ->
            val replacement = attempt.replacement ?: return@map attempt
            val overlaps = attempts.any { other ->
                val candidate = other.replacement
                candidate != null && candidate != replacement &&
                    candidate.start < replacement.end && replacement.start < candidate.end
            }
            if (overlaps) attempt.copy(replacement = null) else attempt
        }
    }

    fun find(
        text: String,
        spoken: String,
        startsAtFieldBoundary: Boolean,
        endsAtFieldBoundary: Boolean,
        fallbackLanguage: () -> String? = { dominantLanguage(text) },
    ): Replacement? {
        val query = words.findAll(spoken).toList()
        if (spoken.length > MAX_CORRECTION_LENGTH || query.isEmpty() || query.size > MAX_CORRECTION_WORDS) return null
        val replacement = spoken.substring(query.first().range.first, query.last().range.last + 1)
        val queryText = query.joinToString("") { it.value.lowercase(Locale.ROOT) }
        val querySounds = query.joinToString("") { phonetic(it.value) }
        val tokens = words.findAll(text).filter { word ->
            (startsAtFieldBoundary || word.range.first != 0) &&
                (endsAtFieldBoundary || word.range.last != text.lastIndex)
        }.toList()
        // Require stronger evidence for short corrections and reject competing near-matches.
        val limit = if (queryText.length <= 4) 0.26 else 0.34
        fun bestMatch(forms: List<String?>, target: String, matchSpelling: Boolean = false): Replacement? {
            var best: Replacement? = null
            var bestScore = Double.POSITIVE_INFINITY
            var nextScore = Double.POSITIVE_INFINITY
            for (start in tokens.indices) {
                val candidate = StringBuilder()
                for (end in start until minOf(start + query.size + 1, tokens.size)) {
                    if (end > start) {
                        val gap = text.substring(tokens[end - 1].range.last + 1, tokens[end].range.first)
                        if (sentenceBreak.containsMatchIn(gap)) break
                    }
                    candidate.append(forms[end] ?: break)
                    val count = end - start + 1
                    if (count < query.size - 1) continue
                    val score = distance(candidate.toString(), target) + 0.04 * abs(count - query.size)
                    val withinLimit = score <= limit ||
                        (matchSpelling && query.size == 1 && count == 1 &&
                            target.length >= 2 && candidate.length == target.length && score <= 1.0 / target.length)
                    if (matchSpelling && !withinLimit) continue
                    if (score < bestScore) {
                        nextScore = bestScore
                        bestScore = score
                        best = if (withinLimit) {
                            Replacement(tokens[start].range.first, tokens[end].range.last + 1, replacement)
                        } else null
                    } else if (score < nextScore) {
                        nextScore = score
                    }
                }
            }
            return best?.takeIf { nextScore - bestScore >= 0.06 }
        }

        val match = bestMatch(tokens.map { phonetic(it.value) }, querySounds) ?: run {
            val language = fallbackLanguage() ?: return null
            if (!usesLanguage(queryText, language)) return null
            val spellings = tokens.map { token ->
                token.value.lowercase(Locale.ROOT).takeIf { usesLanguage(it, language) }
            }
            bestMatch(spellings, queryText, matchSpelling = true)
        } ?: return null
        val firstWord = query.first().value
        val sourceInitial = text[match.start]
        val spokenInitial = firstWord.first()
        val englishStem = firstWord.takeWhile { it != '\'' && it != '’' }.lowercase(Locale.ROOT)
        val lowercaseMidSentence = sourceInitial.isLowerCase() || englishStem in englishQuestionWords
        if (!lowercaseMidSentence || !spokenInitial.isUpperCase() ||
            firstWord.drop(1).any(Char::isUpperCase) ||
            Character.UnicodeScript.of(sourceInitial.code) != Character.UnicodeScript.of(spokenInitial.code) ||
            startsSentence(text, match.start, startsAtFieldBoundary)
        ) return match

        return match.copy(text = match.text.replaceFirstChar { it.lowercase(Locale.ROOT) })
    }

    private fun dominantLanguage(text: String): String? {
        val lowercase = text.lowercase(Locale.ROOT)
        val letters = lowercase.count(Char::isLetter)
        if (letters < 3) return null
        return when {
            lowercase.count { usesAlphabet(it, "en") } * 3 >= letters * 2 -> "en"
            lowercase.count { usesAlphabet(it, "ru") || usesAlphabet(it, "uk") } * 3 >= letters * 2 ->
                if (lowercase.any { it in "ґєії" }) "uk" else "ru"
            else -> null
        }
    }

    private fun usesLanguage(text: String, language: String): Boolean =
        text.any { usesAlphabet(it, language) } && text.all { !it.isLetter() || usesAlphabet(it, language) }

    private fun usesAlphabet(letter: Char, language: String): Boolean = when (language) {
        "en" -> letter in 'a'..'z'
        "ru" -> letter in 'а'..'я' || letter == 'ё'
        "uk" -> (letter in 'а'..'я' && letter !in "ъыэ") || letter in "ґєії"
        else -> false
    }

    private fun startsSentence(text: String, start: Int, startsAtFieldBoundary: Boolean): Boolean {
        val preceding = text.take(start).lastOrNull { character ->
            character in "\r\n" || (!character.isWhitespace() && character !in "\"'«»“”‘’()[]{}—–-")
        }
        return if (preceding == null) startsAtFieldBoundary else preceding in ".!?…\r\n"
    }

    private fun phonetic(word: String): String {
        val normalized = Normalizer.normalize(word.lowercase(Locale.ROOT), Normalizer.Form.NFC)
        val latin = if (normalized.any { it in cyrillic }) normalized else latinSounds.replace(normalized) {
            when (it.value) {
                "tch" -> "ch"
                "sch" -> "sh"
                "ph" -> "f"
                "ck", "c", "q" -> "k"
                "qu" -> "kv"
                "ee" -> "i"
                "oo" -> "u"
                "ai", "ay" -> "ei"
                "w" -> "v"
                "x" -> "ks"
                else -> it.value
            }
        }
        return buildString {
            for (letter in latin) append(cyrillic[letter] ?: kana[letter] ?: letter.toString())
        }
    }

    private fun distance(first: String, second: String): Double {
        val length = maxOf(first.length, second.length)
        if (first == second) return 0.0
        if (abs(first.length - second.length) > length * 0.45) return 1.0
        var previous = IntArray(second.length + 1) { it }
        var current = IntArray(second.length + 1)
        for (i in first.indices) {
            current[0] = i + 1
            for (j in second.indices) {
                current[j + 1] = minOf(
                    previous[j + 1] + 1,
                    current[j] + 1,
                    previous[j] + if (first[i] == second[j]) 0 else 1,
                )
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous.last().toDouble() / length
    }
}
