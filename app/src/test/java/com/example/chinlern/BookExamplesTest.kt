package com.example.chinlern

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BookExamplesTest {
    private val catalog = BookExamples(JSONObject("""
        {
          "cards": {"在": {"numbered": "zai4", "senses": [["в данный момент"]], "row": 0}},
          "examples": [["我在写作业。", "Wǒ zài xiě zuòyè.", "Я сейчас делаю домашнее задание.", "在 стоит перед глаголом."]]
        }
    """.trimIndent()), supplemental = true)

    @Test fun addsUsageToMatchingCardAndLeavesOtherSensesAndReadingsAlone() {
        val progressive = card("в данный момент").put("hint", "Моя заметка")
        val place = card("находиться")
        val otherReading = card("в данный момент").put("numbered", "zai3")
        val original = JSONArray(listOf(progressive, place, otherReading)).toString()
        val filled = catalog.fill(original)
        val cards = JSONArray(filled)
        assertEquals("我在写作业。", cards.getJSONObject(0).getString("example"))
        assertEquals("Моя заметка\n\n在 стоит перед глаголом.", cards.getJSONObject(0).getString("hint"))
        assertEquals(progressive.getJSONArray("meanings").toString(), cards.getJSONObject(0).getJSONArray("meanings").toString())
        assertFalse(cards.getJSONObject(1).has("example"))
        assertFalse(cards.getJSONObject(2).has("example"))
        assertEquals(filled, catalog.fill(filled))
    }

    @Test fun fillsMissingNoteWithoutReplacingAnExistingExample() {
        val card = card("в данный момент").put("example", "他在看书。")
            .put("examplePinyin", "Tā zài kànshū.").put("exampleTranslation", "Он сейчас читает.")
        val original = JSONObject().put("words", JSONArray().put(card))
        val filled = JSONObject(catalog.fill(original.toString())).getJSONArray("words").getJSONObject(0)
        assertEquals("他在看书。", filled.getString("example"))
        assertEquals("Tā zài kànshū.", filled.getString("examplePinyin"))
        assertEquals("Он сейчас читает.", filled.getString("exampleTranslation"))
        assertEquals("在 стоит перед глаголом.", filled.getString("hint"))
    }

    private fun card(meaning: String) = JSONObject().put("hanzi", "在").put("numbered", "zai4")
        .put("meanings", JSONArray().put(meaning))
}
