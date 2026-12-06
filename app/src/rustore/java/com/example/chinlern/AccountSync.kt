package com.example.chinlern

import android.content.Context
import android.widget.LinearLayout
import org.json.JSONObject
import java.io.File

internal class AccountSync(private val activity: MainActivity) {
    val status = ""
    val privacy = "Слова, тексты, настройки и результаты хранятся на устройстве. В версии RuStore нет регистрации, рекламы и облачной синхронизации. При удалении приложения или очистке его данных локальные записи могут быть потеряны. Наборы и прогресс можно сохранить в файл через «Экспорт всех данных». Для текста можно отдельно скопировать оригинал.\n\nПри обращении к внешнему словарю или системному голосу выбранное слово или фраза передаётся соответствующему приложению. Сетевой голос может использовать интернет. При экспорте файла данные получает выбранный вами поставщик файлов."

    fun initialProfile(): String? {
        // Retain the active local library on an update from the Firebase build.
        // Read only the UID from Firebase Auth 24's cached default user.
        val directory = File(activity.applicationInfo.dataDir, "shared_prefs")
        val storePrefix = "com.google.firebase.auth.api.Store."
        return directory.listFiles().orEmpty().asSequence()
            .filter { it.name.startsWith(storePrefix) && it.extension == "xml" }
            .mapNotNull { file ->
                val preferences = activity.getSharedPreferences(file.nameWithoutExtension, Context.MODE_PRIVATE)
                val cached = preferences.getString("com.google.firebase.auth.FIREBASE_USER", null)
                if (cached == null) null else try {
                    val user = JSONObject(cached)
                    if (user.optString("applicationName") != "[DEFAULT]") null else {
                        val entries = user.getJSONArray("userInfos")
                        (0 until entries.length()).asSequence()
                            .map { JSONObject(entries.getString(it)) }
                            .firstOrNull { it.optString("providerId") == "firebase" }
                            ?.optString("userId")?.takeIf { it.isNotBlank() }
                    }
                } catch (_: org.json.JSONException) {
                    null
                }
            }.distinct().singleOrNull()
    }

    fun connect() = Unit
    fun start() = Unit
    fun resume() = Unit
    fun pause() = Unit
    fun close() = Unit
    fun addCard(@Suppress("UNUSED_PARAMETER") accountColumn: LinearLayout) = Unit
}
