package com.example.chinlern.texts

import android.icu.text.BreakIterator
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

internal object TextImport {
    const val MAX_INPUT_LENGTH = 500_000

    data class Draft(
        val title: String,
        val text: String,
        val source: String,
        val sentences: List<TextLibrary.SentenceTranslation>
    )

    fun parse(raw: String): Draft {
        require(raw.length <= MAX_INPUT_LENGTH) { "Ответ слишком длинный." }
        val input = raw.trim().removePrefix("\uFEFF").trim()
        val json = if (input.startsWith("{")) input else {
            val blocks = Regex("(?ms)^```(?:json)?[ \\t]*\\r?\\n(.*?)^```[ \\t]*$").findAll(input).toList()
            require(blocks.size == 1) { "Вставьте JSON или один блок JSON из ответа модели." }
            blocks.single().groupValues[1]
        }
        try {
            val tokenizer = JSONTokener(json)
            val root = tokenizer.nextValue()
            require(root is JSONObject && tokenizer.nextClean() == '\u0000') { "Нужен один объект JSON." }
            val title = root.string("title").trim()
            val text = root.string("text")
            val source = if (root.has("source")) root.string("source") else ""
            require(title.length in 1..120) { "Введите название до 120 символов." }
            require(text.isNotBlank() && text.length <= 20_000) { "Текст должен содержать от 1 до 20 000 символов." }
            require(source.length <= 1_000) { "Источник слишком длинный." }
            val rows = if (root.has("sentences")) root.getJSONArray("sentences") else null
            val sentences = buildList {
                if (rows == null || rows.length() == 0) return@buildList
                var offset = 0
                val boundaries = BreakIterator.getCharacterInstance().apply { setText(text) }
                repeat(rows.length()) { index ->
                    val row = rows.getJSONObject(index)
                    val quote = row.string("text")
                    val translation = row.string("translation").trim()
                    while (offset < text.length && text[offset].isWhitespace()) offset++
                    val end = offset + quote.length
                    require(quote.isNotBlank() && quote == quote.trim() && text.startsWith(quote, offset) &&
                        boundaries.isBoundary(offset) && boundaries.isBoundary(end)) {
                        "Предложение №${index + 1} не совпадает с оригиналом. Проверьте порядок и знаки препинания."
                    }
                    if (translation.isNotEmpty()) add(TextLibrary.SentenceTranslation(offset, end, quote, translation))
                    offset = end
                }
                require((offset until text.length).all { text[it].isWhitespace() }) {
                    "В списке предложений пропущен конец текста."
                }
            }
            TextLibrary.validateSentenceTranslations(text, sentences)
            return Draft(title, text, source, sentences)
        } catch (error: JSONException) {
            throw IllegalArgumentException("Проверьте JSON и поля title, text, source и sentences.", error)
        }
    }

    private fun JSONObject.string(key: String): String =
        get(key) as? String ?: throw IllegalArgumentException("Поле «$key» должно быть строкой.")

    val prompt = """
        Подготовь мой китайский текст для приложения Chinlern. Верни один JSON-объект без пояснений.

        {"title":"Приветствие","source":"","text":"你好！\n你好吗？","sentences":[{"text":"你好！","translation":"Привет!"},{"text":"你好吗？","translation":"Как дела?"}]}

        1. title — название до 120 символов. source — источник до 1000 символов, если я его указал.
        2. text — весь китайский оригинал до 20 000 символов. Сохрани написание, пунктуацию, пробелы и абзацы. Кодируй переносы строк как \n.
        3. sentences — предложения подряд, от начала до конца текста. В каждом объекте text — точная цитата из оригинала со знаками препинания, без пробельных символов по краям. Оставляй повторы на своих местах. translation — естественный русский перевод этой цитаты. Общая длина переводов — до 20 000 символов.
        4. Оставь translation пустым, если конкретное предложение не нужно переводить. Если переводы совсем не нужны, можно опустить sentences.
        5. Проверь, что цитаты идут в исходном порядке, а между ними в оригинале есть только пробельные символы. Используй двойные кавычки, без комментариев и лишних запятых.

        Мой китайский текст:
        [Вставьте сюда оригинал.]
    """.trimIndent()
}
