package com.example.chinlern

import android.content.SharedPreferences
import com.example.chinlern.dictionary.DictionaryBookmarks
import com.example.chinlern.texts.TextLibrary
import org.json.JSONArray
import org.json.JSONObject

/** Portable settings and exercise state. Pack data, texts and cloud bookkeeping have their own storage. */
internal object BackupProfileState {
    private val strings = listOf("activePack", "route", "provider", "srsRetention", "practiceDay",
        "current", "previous", "mixedPrevious", "draft", "tones", "strokes")
    private val objects = listOf("introductions", "shortSession", "before", "answerUndo")
    private val arrays = listOf("choices", DictionaryBookmarks.KEY)
    private val booleans = listOf("audio", "speakAfterAnswer", "slow", "writing", "onboardingDone",
        "revealed", "answerIgnored", "readerInlinePinyin")
    private val integers = listOf("dailyNewWords", "feedback", "readerTextSize", "readerLineSpacing")
    private const val LAST_PRACTICE = "lastPracticeAt"
    private val keys = strings + objects + arrays + booleans + integers + LAST_PRACTICE

    fun snapshot(prefs: SharedPreferences): Map<String, Any> = buildMap {
        strings.forEach { key -> prefs.getString(key, null)?.let { put(key, it) } }
        objects.forEach { key -> prefs.getString(key, null)?.let { put(key, SyncSnapshot.canonical(JSONObject(it))) } }
        arrays.forEach { key -> prefs.getString(key, null)?.let { put(key, SyncSnapshot.canonical(JSONArray(it))) } }
        booleans.filter(prefs::contains).forEach { put(it, prefs.getBoolean(it, false)) }
        integers.filter(prefs::contains).forEach { put(it, prefs.getInt(it, 0)) }
        if (prefs.contains(LAST_PRACTICE)) put(LAST_PRACTICE, prefs.getLong(LAST_PRACTICE, 0))
    }

    fun decode(json: JSONObject, packs: Map<String, String>, practice: Set<String>): Map<String, Any> {
        require(json.keys().asSequence().all { it in keys }) { "Неизвестные данные профиля." }
        val state = buildMap<String, Any> {
            strings.filter(json::has).forEach { put(it, json.get(it) as String) }
            objects.filter(json::has).forEach { put(it, SyncSnapshot.canonical(JSONObject(json.get(it) as String))) }
            arrays.filter(json::has).forEach { put(it, SyncSnapshot.canonical(JSONArray(json.get(it) as String))) }
            booleans.filter(json::has).forEach { put(it, json.get(it) as Boolean) }
            integers.filter(json::has).forEach { put(it, json.get(it) as Int) }
            if (json.has(LAST_PRACTICE)) {
                val value = json.get(LAST_PRACTICE)
                require(value is Int || value is Long)
                put(LAST_PRACTICE, (value as Number).toLong())
            }
        }
        val active = state["activePack"] as? String
        require(active != null && active in packs && practice.isNotEmpty() &&
            practice.all { it in packs && !JSONObject(packs.getValue(it)).optBoolean("hidden") }) {
            "Некорректный выбор набора."
        }
        require(state["feedback"] == null || state["feedback"] in setOf(-1, 0, 1))
        require(state["readerTextSize"] == null || state["readerTextSize"] in TextLibrary.ReadingStyle.sizes)
        require(state["readerLineSpacing"] == null || state["readerLineSpacing"] in TextLibrary.ReadingStyle.spacings)
        DictionaryBookmarks.decode(state[DictionaryBookmarks.KEY] as? String ?: "[]")
        return state
    }

    fun stage(editor: SharedPreferences.Editor, state: Map<String, Any>) {
        keys.forEach { key ->
            when (val value = state[key]) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                null -> editor.remove(key)
            }
        }
    }
}
