package com.example.chinlern

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

internal class BookExamples(catalog: JSONObject, private val supplemental: Boolean = false) {
    private val cards = catalog.getJSONObject("cards")
    private val examples = catalog.getJSONArray("examples")

    fun fill(text: String): String = try {
        fillValidWords(text)
    } catch (_: org.json.JSONException) {
        // Leave malformed legacy data to the existing vocabulary loader.
        text
    }

    private fun fillValidWords(text: String): String {
        val root = if (text.trimStart().startsWith("[")) null else JSONObject(text)
        val words = root?.getJSONArray("words") ?: JSONArray(text)
        var changed = false
        for (i in 0 until words.length()) {
            val word = words.getJSONObject(i)
            val entry = cards.optJSONObject(word.optString("hanzi")) ?: continue
            if (!entry.getString("numbered").equals(word.optString("numbered"), ignoreCase = true)) continue
            val senses = entry.getJSONArray("senses")
            val ignoreGlossNote = entry.optBoolean("ignoreGlossNote")
            val meanings = word.getJSONArray("meanings").asMeanings(ignoreGlossNote)
            if ((0 until senses.length()).none { senses.getJSONArray(it).asMeanings(ignoreGlossNote) == meanings }) continue
            val hasExample = exampleFields.any { word.optString(it).isNotBlank() }
            val row = examples.getJSONArray(entry.getInt("row"))
            val hint = word.optString("hint")
            val note = row.getString(3)
            if (hasExample) {
                if (supplemental && hint.isBlank() && note.isNotBlank()) {
                    word.put("hint", note)
                    changed = true
                }
                continue
            }
            word.put("example", row.getString(0)).put("examplePinyin", row.getString(1))
                .put("exampleTranslation", row.getString(2))
            val combined = listOf(hint, note).filter { it.isNotBlank() }.joinToString("\n\n")
            if (note !in hint && combined.length <= 2000) word.put("hint", combined)
            changed = true
        }
        return if (changed) (root ?: words).toString() else text
    }

    private fun JSONArray.asMeanings(ignoreGlossNote: Boolean) = (0 until length()).map { index ->
        val meaning = getString(index)
        Answers.meaning(if (ignoreGlossNote) meaning.replace(trailingGlossNote, "") else meaning)
    }.toSet()

    companion object {
        private val trailingGlossNote = Regex("\\s+\\([^()]*\\)\\s*$")
        private val exampleFields = listOf("example", "examplePinyin", "exampleTranslation")

        fun migrate(context: Context, prefs: SharedPreferences) {
            migrateCatalog(context, prefs, "book-examples.json", "bookExamplesV1")
            migrateCatalog(context, prefs, "supplemental-examples.json", "supplementalExamplesV1", supplemental = true)
        }

        private fun migrateCatalog(
            context: Context, prefs: SharedPreferences, asset: String, marker: String, supplemental: Boolean = false
        ) {
            if (prefs.getBoolean(marker, false)) return
            val catalog = context.assets.open(asset).bufferedReader().use { BookExamples(JSONObject(it.readText()), supplemental) }
            val editor = prefs.edit()
            val packs = JSONObject(prefs.getString("packs", "{}")!!)
            val originalPackWords = JSONObject()
            for (id in packs.keys()) {
                val pack = packs.getJSONObject(id)
                if (!pack.has("words")) continue
                val original = pack.getString("words")
                val updated = catalog.fill(original)
                if (updated != original) {
                    pack.put("words", updated)
                    originalPackWords.put(id, original)
                }
            }
            val recovery = JSONObject()
            if (originalPackWords.length() > 0) {
                editor.putString("packs", packs.toString())
                recovery.put("packs", originalPackWords)
            }
            prefs.getString("words", null)?.let { original ->
                val updated = catalog.fill(original)
                if (updated != original) {
                    editor.putString("words", updated)
                    recovery.put("activeWords", original)
                }
            }
            if (supplemental && recovery.length() > 0) editor.putString("beforeSupplementalExamples", recovery.toString())
            editor.putBoolean(marker, true).apply()
        }
    }
}
