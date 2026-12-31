// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.inputlogic.VoiceCorrectionMatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VoiceCorrectionMatcherTest {
    @Test
    fun matchesRussianEnglishAndCrossScriptCorrections() {
        assertCorrection(
            "🎙 Сейчас я использую прокид ультра для распознавания речи.",
            "прокид ультра", "Parakeet Ultra.", "Parakeet Ultra",
        )
        assertCorrection("Это тестовый вод.", "тестовый вод", "тестовый ввод.", "тестовый ввод")
        assertCorrection("Use cash memory here.", "cash memory", "cache memory.", "cache memory")
        assertCorrection("Он написал privet!", "privet", "привет.", "привет")
    }

    @Test
    fun keepsMidSentenceCorrectionsInLowercase() {
        assertCorrection(
            "Я настроил Parakeet только для работы голос.",
            "голос", "Голоса.", "голоса",
        )
        assertCorrection("Use cash memory here.", "cash memory", "Cache memory.", "cache memory")
    }

    @Test
    fun lowercasesEnglishQuestionsAndContractionsAfterAComma() {
        val text = "Hello, Now is your pay?"
        assertCorrection(text, "Now is your pay", "How is your day?", "how is your day")
        assertCorrection(text, "Now is your pay", "How's your day?", "how's your day")
        assertCorrection(text, "Now is your pay", "How’s your day?", "how’s your day")
        assertCorrection("Now is your pay?", "Now is your pay", "How’s your day?", "How’s your day")
    }

    @Test
    fun preservesSentenceInitialsNamesAndAcronyms() {
        assertCorrection("Голос пока нет.", "Голос", "Голоса.", "Голоса")
        assertCorrection("Уже понятно. «голос нужен».", "голос", "Голоса.", "Голоса")
        assertCorrection("Включил Parakeat.", "Parakeat", "Parakeet.", "Parakeet")
        assertCorrection("Собрал апк.", "апк", "АПК.", "АПК")
    }

    @Test
    fun skipsAmbiguousMatchesAndWordsTruncatedByTheEditorWindow() {
        assertNull(VoiceCorrectionMatcher.find("прокид ультра и прокид ультра", "Parakeet Ultra", true, true))
        assertNull(VoiceCorrectionMatcher.find("прокид. Ультра", "Parakeet Ultra", true, true))
        assertNull(VoiceCorrectionMatcher.find("privet там", "привет", false, true))
    }

    @Test
    fun usesSpellingForShortWordsAfterPhoneticMatchingFails() {
        assertCorrection("Please go ahead.", "go", "No.", "no")
        assertCorrection("Hello, how's your pay?", "pay", "Day.", "day")
        assertCorrection("В парке был рад.", "рад", "Сад.", "сад")
        assertCorrection("Скажи, це помилка.", "це", "Де.", "де")
    }

    @Test
    fun usesSpellingToResolveAnAmbiguousPhoneticMatchForALongerWord() {
        assertCorrection("Find phoneboox and foneboox.", "phoneboox", "Phonebook.", "phonebook")
    }

    @Test
    fun usesSpellingToResolveAnAmbiguousPhoneticMatchForAWholePhrase() {
        assertCorrection(
            "Open the phoneboox app or the foneboox app.",
            "phoneboox app", "Phonebook app.", "phonebook app",
        )
    }

    @Test
    fun spellingFallbackRequiresOneCandidateInTheDetectedLanguage() {
        assertNull(VoiceCorrectionMatcher.find("My pay may drop.", "Day", true, true))
        assertNull(VoiceCorrectionMatcher.find("Я назвал это pay.", "Day", true, true))
        assertNull(VoiceCorrectionMatcher.find("Hello, how's your pay?", "Day", true, true) { "fr" })
    }

    @Test
    fun plansTwoCorrectionsAgainstTheOriginalText() {
        val text = "Я настроил параキ для работы голос."
        val first = text.indexOf("параキ")
        val second = text.indexOf("голос")
        val attempts = VoiceCorrectionMatcher.plan(text, "Parakeet Голоса!", true, true)
        assertEquals(
            listOf(
                VoiceCorrectionMatcher.Replacement(first, first + "параキ".length, "Parakeet"),
                VoiceCorrectionMatcher.Replacement(second, second + "голос".length, "голоса"),
            ),
            attempts.map { it.replacement },
        )
    }

    @Test
    fun splitsHowAndDayWhenTheFullPhraseDoesNotMatch() {
        val text = "Hello, Cow is your pay."
        val attempts = VoiceCorrectionMatcher.plan(text, "How Day.", true, true) { "en" }
        val how = text.indexOf("Cow")
        val day = text.indexOf("pay")
        assertEquals(
            listOf(
                VoiceCorrectionMatcher.Replacement(how, how + 3, "how"),
                VoiceCorrectionMatcher.Replacement(day, day + 3, "day"),
            ),
            attempts.map { it.replacement },
        )
    }

    @Test
    fun findsThreeSeparateWordsWithoutASpokenSeparator() {
        val text = "Hello, Cow is your pay. The cat sleeps."
        val attempts = VoiceCorrectionMatcher.plan(text, "How Day Bat", true, true) { "en" }
        assertEquals(listOf("how", "day", "bat"), attempts.map { it.replacement?.text })
    }

    @Test
    fun prefersAnAvailableWholePhraseMatch() {
        val text = "Сейчас я использую прокид ультра."
        val attempts = VoiceCorrectionMatcher.plan(text, "Parakeet Ultra.", true, true)
        val start = text.indexOf("прокид")
        assertEquals(
            VoiceCorrectionMatcher.Replacement(start, text.lastIndex, "Parakeet Ultra"),
            attempts.single().replacement,
        )
    }

    @Test
    fun keepsAnIndependentCorrectionWhenAnotherWordIsAmbiguous() {
        val text = "My pay may drop. Hello, Cow is coming."
        val attempts = VoiceCorrectionMatcher.plan(text, "Day How.", true, true) { "en" }
        assertEquals("Day", attempts.first().spoken)
        assertNull(attempts.first().replacement)
        assertEquals("how", attempts.last().replacement?.text)
    }

    @Test
    fun skipsCompetingCorrectionsThatWouldTouchTheSameWords() {
        val attempts = VoiceCorrectionMatcher.plan(
            "I checked my pay yesterday.",
            "Day May.",
            true,
            true,
        ) { "en" }
        assertEquals(listOf(null, null), attempts.map { it.replacement })
    }

    private fun assertCorrection(text: String, wrong: String, spoken: String, expected: String) {
        val start = text.indexOf(wrong)
        assertEquals(
            VoiceCorrectionMatcher.Replacement(start, start + wrong.length, expected),
            VoiceCorrectionMatcher.find(text, spoken, true, true),
        )
    }
}
