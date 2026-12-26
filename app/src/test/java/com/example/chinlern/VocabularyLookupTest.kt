package com.example.chinlern

import com.example.chinlern.dictionary.OfflineDictionary
import com.example.chinlern.dictionary.SearchQuery
import com.example.chinlern.dictionary.SourcedDefinition
import com.example.chinlern.dictionary.rankedDictionaryResults
import org.junit.Assert.*
import org.junit.Test

class VocabularyLookupTest {
    private val word = Word("one", "学习", "xué xí", "xue2 xi2", listOf("учиться"), emptyList(), alternatives = listOf("學習"))
    private val entries = listOf(
        VocabularyLookup.Entry(word, "a", "First"),
        VocabularyLookup.Entry(word.copy(id = "copy"), "b", "Hidden"),
        VocabularyLookup.Entry(word.copy(id = "sense", meanings = listOf("изучение")), "c", "Other sense")
    )
    private val lookup = VocabularyLookup(entries)

    @Test fun findsFormsPronunciationAndMeaningsWithoutCombiningSenses() {
        for (query in listOf("學習", "学习", " XUÉ XÍ ", "xue2 xi2", "xuéxí", "xuexi"))
            assertEquals(3, lookup.search(query).size)
        assertTrue(lookup.search("xue2 xi4").isEmpty())
        assertEquals(2, lookup.search("УЧИТЬСЯ").size)
        assertEquals(listOf("c"), lookup.search("изучение").map { it.packId })
        assertTrue(lookup.search("  ").isEmpty())
        assertTrue(lookup.search("不存在").isEmpty())
    }

    @Test fun membershipsKeepDifferentMeaningsSeparateAndSearchIsRepeatable() {
        assertEquals(listOf("First", "Hidden"), lookup.memberships(word))
        val before = entries.toList()
        repeat(5) { lookup.search("学习"); lookup.memberships(word) }
        assertEquals(before, entries)
    }

    @Test fun findsCardsByPackOrPackAndHeadword() {
        assertEquals(listOf("b"), lookup.search("hidden").map { it.packId })
        assertEquals(listOf("c"), lookup.search("other sense 学习").map { it.packId })
    }

    @Test fun exactFormRanksBeforeLongerMatch() {
        val extended = word.copy(hanzi = "学习者", alternatives = emptyList())
        val search = VocabularyLookup(listOf(VocabularyLookup.Entry(extended, "a", "A"), entries.first()))
        assertEquals(word, search.search("学习").first().word)
    }

    @Test fun exactTranslationsBeatIncidentalMatchesAcrossSourcesAndCardsWinTies() {
        val direct = entries.first().copy(word = word.copy(meanings = listOf("Изучать", "учиться")))
        val incidental = entries[1].copy(word = word.copy(hanzi = "学校", alternatives = emptyList(),
            meanings = listOf("школа, где можно учиться")))
        val query = SearchQuery("УЧИТЬСЯ")
        val definitions = listOf(
            SourcedDefinition(OfflineDictionary.Source.RU_WIKTIONARY,
                OfflineDictionary.Entry("學生", "学生", "xue2 sheng1", listOf("тот, кто может учиться"))),
            SourcedDefinition(OfflineDictionary.Source.RU_WIKTIONARY,
                OfflineDictionary.Entry("學", "学", "xue2", listOf("обучаться", "учиться")))
        )
        val hits = rankedDictionaryResults(VocabularyLookup(listOf(incidental, direct)).search(query), definitions, query)
        assertEquals(listOf("学习", "学", "学校", "学生"), hits.map { it.result.forms.simplified })
        assertEquals("учиться", hits[1].result.definitions.single().preview)
        assertEquals(listOf("обучаться", "учиться"), hits[1].result.definitions.single().entry.meanings)
    }

    @Test fun aStrongerDictionaryMatchCanOpenADifferentReadingOfASavedForm() {
        val saved = entries.first().copy(word = word.copy(hanzi = "行", pinyin = "háng", numbered = "hang2",
            meanings = listOf("row (go across)"), alternatives = emptyList()))
        val query = SearchQuery("go")
        val definition = SourcedDefinition(OfflineDictionary.Source.CEDICT,
            OfflineDictionary.Entry("行", "行", "xing2", listOf("to go")))
        val hits = rankedDictionaryResults(VocabularyLookup(listOf(saved)).search(query), listOf(definition), query)
        assertEquals(listOf("xing2", "hang2"), hits.map { it.reading })
        assertNull(hits.first().card)
        assertEquals(saved, hits.last().card)
    }
}
