package com.example.chinlern

import com.example.chinlern.dictionary.OfflineDictionary
import com.example.chinlern.dictionary.SearchQuery
import com.example.chinlern.dictionary.SearchQuery.Companion.normalize
import com.example.chinlern.dictionary.SearchRelevance

/** Immutable lookup snapshot. Deliberately independent of learning state and Android. */
class VocabularyLookup(private val entries: List<Entry>) {
    data class Entry(val word: Word, val packId: String, val packName: String) {
        val reference get() = com.example.chinlern.data.VocabularyReference(packId, word.id)
    }

    internal data class Match(val entry: Entry, val relevance: SearchRelevance)

    private data class Indexed(
        val entry: Entry, val forms: Set<String>, val meanings: List<String>,
        val readings: List<String>, val numbered: String, val readingKey: String, val cardText: String
    )
    private val index by lazy {
        entries.map { entry ->
            val word = entry.word
            val reading = word.numbered.ifBlank { word.pinyin }
            Indexed(entry, word.writtenForms.map(::normalize).toSet(), word.meanings.map(::normalize),
                listOf(word.pinyin, word.numbered).map(::normalize), reading, OfflineDictionary.pinyinKey(reading),
                normalize("${entry.packName} ${word.hanzi} ${word.pinyin} ${word.numbered} ${word.meanings.joinToString(" ")}"))
        }
    }
    private val byForm by lazy {
        buildMap<String, MutableList<Entry>> {
            this@VocabularyLookup.entries.forEach { entry ->
                entry.word.writtenForms.map(::normalize).toSet().forEach { form ->
                    getOrPut(form) { mutableListOf() }.add(entry)
                }
            }
        }
    }

    fun exact(form: String): List<Entry> = byForm[normalize(form)]?.toList().orEmpty()

    internal fun readingForms(): Map<String, Set<String>> = buildMap<String, MutableSet<String>> {
        this@VocabularyLookup.entries.forEach { entry ->
            entry.word.writtenForms.forEach { form ->
                getOrPut(form) { linkedSetOf() }.add(entry.word.numbered)
            }
        }
    }

    fun search(query: String): List<Entry> = search(SearchQuery(query)).map { it.entry }

    internal fun search(query: SearchQuery): List<Match> {
        val key = query.text
        if (key.isEmpty()) return emptyList()
        return index.mapNotNull { item ->
            val form = item.forms.maxOfOrNull(query::form) ?: SearchRelevance.NONE
            val relevance = when {
                form == SearchRelevance.EXACT_FORM -> form
                key in item.readings || query.reading(item.numbered, item.readingKey) -> SearchRelevance.EXACT_TEXT
                else -> maxOf(form, item.meanings.maxOfOrNull(query::meaning) ?: SearchRelevance.NONE, when {
                    item.readings.any { key in it } -> SearchRelevance.PARTIAL
                    key in item.cardText -> SearchRelevance.PACK_TEXT
                    else -> SearchRelevance.NONE
                })
            }
            if (relevance == SearchRelevance.NONE) null else Match(item.entry, relevance)
        }
            .sortedByDescending { it.relevance }
    }

    private val progressIdentities by lazy { SharedWords.progressIdentities(entries.map { SharedWords.identity(it.word) }) }

    fun memberships(word: Word): List<String> {
        val identity = progressIdentities[SharedWords.identity(word)] ?: return emptyList()
        return entries.filter { progressIdentities[SharedWords.identity(it.word)] == identity }
            .map { it.packName }.distinct()
    }
}
