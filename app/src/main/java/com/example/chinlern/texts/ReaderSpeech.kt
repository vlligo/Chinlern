package com.example.chinlern.texts

import android.icu.text.BreakIterator
import com.example.chinlern.HanpingPinyin
import com.example.chinlern.StarterVocabulary
import com.example.chinlern.VocabularyLookup
import com.example.chinlern.Word
import com.example.chinlern.dictionary.OfflineDictionary
import com.example.chinlern.dictionary.Pinyin

internal object ReaderSpeech {
    private val punctuation = Regex("[\\p{P}&&[^:]]+")

    fun hanpingExample(source: Word, vocabulary: VocabularyLookup, dictionary: OfflineDictionary): Word? {
        val text = source.example
        if (text.codePoints().anyMatch { Character.isLetterOrDigit(it) && !isHan(it) }) return null
        val hanzi = text.replace(Regex("[^\\p{IsHan}]"), "")
        val supplied = StarterVocabulary.exampleReading(source) ?: punctuation.replace(source.examplePinyin, " ")
        hanpingWord(hanzi, supplied)?.let { return it }

        val document = TextLibrary.Document("", "", text, 0, "")
        val boundaries = BreakIterator.getCharacterInstance().run {
            setText(text)
            generateSequence(first()) { next().takeUnless { it == BreakIterator.DONE } }.toList().toIntArray()
        }
        val readings = ReaderAnnotations.load(document, boundaries, vocabulary, dictionary)
        return hanping(text, ReaderWords.Span(0, text.length), readings) { it.numbered }
    }

    fun hanpingWord(text: String, reading: String): Word? {
        val numbered = AnnotatedText.numbered(reading)
        val count = text.codePointCount(0, text.length)
        if (numbered.isEmpty() || !text.codePoints().allMatch(::isHan) ||
            HanpingPinyin.encode(numbered).split(' ').size != count) return null
        return Word("", text, "", numbered, emptyList(), emptyList())
    }

    fun hanping(
        text: String,
        span: ReaderWords.Span,
        annotations: List<ReaderWords.Annotation>,
        reading: (ReaderWords.Annotation) -> String?
    ): Word? {
        val start = annotations.binarySearchBy(span.start) { it.span.start }
        var index = if (start < 0) -start - 1 else start
        val written = StringBuilder()
        val pinyin = mutableListOf<String>()
        var cursor = span.start
        while (index < annotations.size) {
            val annotation = annotations[index++]
            val part = annotation.span
            if (part.start >= span.end) break
            if (part.end > span.end || hasSpeech(text, cursor, part.start)) return null
            val form = text.substring(part.start, part.end)
            val word = hanpingWord(form, reading(annotation).orEmpty()) ?: return null
            written.append(word.hanzi)
            pinyin.add(word.numbered)
            cursor = part.end
        }
        if (written.isEmpty() || hasSpeech(text, cursor, span.end)) return null
        return Word("", written.toString(), "", pinyin.joinToString(" "), emptyList(), emptyList())
    }

    fun matches(marked: String, reading: String) =
        Pinyin.readingKey(marked) == Pinyin.readingKey(Pinyin.marked(reading))

    private fun isHan(codePoint: Int) = Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN

    private fun hasSpeech(text: String, start: Int, end: Int) =
        text.substring(start, end).codePoints().anyMatch(Character::isLetterOrDigit)
}
