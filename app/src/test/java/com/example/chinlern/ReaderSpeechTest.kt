package com.example.chinlern

import com.example.chinlern.texts.ReaderSpeech
import com.example.chinlern.texts.ReaderWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderSpeechTest {
    @Test fun hanpingUsesReadingsFromTheSourceSpanAndAcceptsErhua() {
        val text = "外。你好，这儿！"
        val annotations = listOf(
            annotation(0, 1, "wai4"),
            annotation(2, 4, "ni3 hao3"),
            annotation(5, 7, "zher4")
        )
        val word = ReaderSpeech.hanping(text, ReaderWords.Span(2, text.length), annotations) { it.numbered }
        assertEquals("你好这儿", word?.hanzi)
        assertEquals("ni3 hao3 zhe4 r5", HanpingPinyin.encode(requireNotNull(word).numbered))
    }

    @Test fun incompleteHanpingInputKeepsTheOriginalFragmentAvailableForDeviceSpeech() {
        val annotations = listOf(annotation(0, 2, "ni3 hao3"))
        assertNull(ReaderSpeech.hanping("你好𠀀。", ReaderWords.Span(0, 5), annotations) { it.numbered })
        assertNull(ReaderSpeech.hanping("你好5。", ReaderWords.Span(0, 4), annotations) { it.numbered })
        assertNull(ReaderSpeech.hanping("你好。", ReaderWords.Span(1, 3), annotations) { it.numbered })
        assertNull(ReaderSpeech.hanpingWord("你好", "ni3"))
    }

    private fun annotation(start: Int, end: Int, numbered: String) =
        ReaderWords.Annotation(ReaderWords.Span(start, end), null, numbered)
}
