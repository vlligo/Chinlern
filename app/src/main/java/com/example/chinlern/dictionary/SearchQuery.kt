package com.example.chinlern.dictionary

import com.example.chinlern.Answers
import java.text.Normalizer
import java.util.Locale

internal enum class SearchRelevance {
    NONE, PACK_TEXT, PARTIAL, MEANING_TERMS, MEANING_PHRASE, MEANING_PREFIX, FORM_PREFIX, EXACT_TEXT, EXACT_FORM
}

internal class SearchQuery(query: String) {
    val text = normalize(query)
    private val terms = tokens.findAll(text).map { it.value }.distinct().toList()
    private val readingKey = OfflineDictionary.pinyinKey(text)
        .takeIf { pinyinInput.matches(Normalizer.normalize(text, Normalizer.Form.NFD)) }
    private val toned = readingKey != null && OfflineDictionary.hasExplicitTone(text)
    private val toneMatches = mutableMapOf<String, Boolean>()

    fun form(form: String) = when {
        text.isEmpty() -> SearchRelevance.NONE
        form == text -> SearchRelevance.EXACT_FORM
        form.startsWith(text) -> SearchRelevance.FORM_PREFIX
        text in form -> SearchRelevance.PARTIAL
        else -> SearchRelevance.NONE
    }

    fun reading(reading: String, key: String = OfflineDictionary.pinyinKey(reading)): Boolean =
        key.isNotEmpty() && key == readingKey &&
            (!toned || toneMatches.getOrPut(reading) { Answers.pinyinMatches(text, reading) })

    fun meaning(meaning: String): SearchRelevance {
        if (text.isEmpty()) return SearchRelevance.NONE
        val gloss = meaning.removePrefix("to ")
        if (meaning == text || gloss == text) return SearchRelevance.EXACT_TEXT
        if (terms.isNotEmpty() && (meaning.startsWithTerm(text) || gloss.startsWithTerm(text))) {
            return SearchRelevance.MEANING_PREFIX
        }
        if (terms.isNotEmpty() && meaning.containsTerm(text)) return SearchRelevance.MEANING_PHRASE
        if (terms.size > 1 && terms.all { meaning.containsTerm(it) }) return SearchRelevance.MEANING_TERMS
        if (text in meaning) return SearchRelevance.PARTIAL
        return SearchRelevance.NONE
    }

    fun definition(entry: OfflineDictionary.Entry): SearchRelevance = maxOf(
        form(normalize(entry.simplified)), form(normalize(entry.traditional)),
        if (reading(entry.pinyin)) SearchRelevance.EXACT_TEXT else SearchRelevance.NONE,
        entry.meanings.maxOfOrNull { meaning(normalize(it)) } ?: SearchRelevance.NONE
    )

    fun bestMeaning(meanings: List<String>): String? = meanings.maxByOrNull { meaning(normalize(it)) }

    private fun String.startsWithTerm(term: String) =
        startsWith(term) && (length == term.length || !Character.isLetterOrDigit(codePointAt(term.length)))

    private fun String.containsTerm(term: String): Boolean {
        var start = indexOf(term)
        while (start >= 0) {
            val end = start + term.length
            if ((start == 0 || !Character.isLetterOrDigit(codePointBefore(start))) &&
                (end == length || !Character.isLetterOrDigit(codePointAt(end)))) return true
            start = indexOf(term, start + 1)
        }
        return false
    }

    companion object {
        private val tokens = Regex("[\\p{L}\\p{N}]+")
        private val pinyinInput = Regex("[a-z:1-5\\p{M}\\s'’·-]+")

        fun normalize(value: String) = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFC)
            .trim().replace('ё', 'е')
    }
}
