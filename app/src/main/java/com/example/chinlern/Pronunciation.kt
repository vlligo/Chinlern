package com.example.chinlern

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.Executor

class Pronunciation(private val activity: Activity, private val status: (String?) -> Unit,
    private val startExternal: (Intent) -> Unit = { activity.startActivity(it) }) {
    internal interface Playback {
        fun completed()
        fun interrupted(error: String?)
    }

    private data class Speech(val text: String, val slow: Boolean)

    private var tts: TextToSpeech? = null
    private var ready = false
    private var initialized = false
    private var pendingDevice: Speech? = null
    private var sentenceRequest: Any? = null
    private var utterance: String? = null
    private var nextId = 0L
    private var closed = false
    private val handler = Handler(Looper.getMainLooper())
    private var pendingHanping: Runnable? = null
    private var hanpingBusyUntil = 0L
    private var playback: Playback? = null
    private var externalPlaybackStarted = false

    init {
        tts = TextToSpeech(activity) { result ->
            handler.post {
                if (closed) return@post
                initialized = true
                if (result == TextToSpeech.SUCCESS) {
                    val available = tts?.setLanguage(Locale.SIMPLIFIED_CHINESE) ?: TextToSpeech.LANG_NOT_SUPPORTED
                    ready = available >= TextToSpeech.LANG_AVAILABLE
                    // Prefer a downloaded Chinese voice when the engine offers one.
                    tts?.voices?.firstOrNull {
                        it.locale.language == "zh" && !it.isNetworkConnectionRequired && it.locale.country == "CN"
                    }?.let { tts?.voice = it }
                }
                status(if (ready) null else "Китайский голос недоступен. Добавьте его в настройках озвучивания или выберите Hanping.")
                val waiting = pendingDevice
                pendingDevice = null
                if (waiting != null) speak(waiting)?.let(::reportError)
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = finishUtterance(utteranceId, ::complete)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = finishUtterance(utteranceId) {
                takePlayback()?.interrupted(null)
            }
            @Deprecated("Required by the Android callback interface")
            override fun onError(utteranceId: String?) = finishUtterance(utteranceId) {
                reportError("Голос не смог воспроизвести запись. Проверьте загрузку китайского голоса и попробуйте снова.")
            }

            private fun finishUtterance(id: String?, finished: () -> Unit) {
                handler.post {
                    if (closed || id == null || id != utterance) return@post
                    utterance = null
                    finished()
                }
            }
        })
    }

    fun play(word: Word, provider: String, slow: Boolean): String? {
        if (closed) return null
        stop()
        return if (provider == "hanping") requestHanping(word) else speak(Speech(word.hanzi, slow))
    }

    internal fun playSentence(
        text: String,
        slow: Boolean,
        worker: Executor,
        prepareHanping: (() -> Word?)?,
        onFallback: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (closed) return
        stop()
        if (prepareHanping == null) {
            speak(Speech(text, slow))?.let(onError)
            return
        }
        val request = Any()
        sentenceRequest = request
        worker.execute {
            val word = prepareHanping()
            handler.post {
                if (sentenceRequest !== request) return@post
                sentenceRequest = null
                val error = if (word != null) requestHanping(word) else {
                    onFallback()
                    speak(Speech(text, slow))
                }
                error?.let(onError)
            }
        }
    }

    internal fun playReader(text: String, hanping: Word?, slow: Boolean, listener: Playback) {
        if (closed) return
        stop()
        playback = listener
        (if (hanping == null) speak(Speech(text, slow)) else requestHanping(hanping))?.let(::reportError)
    }

    private fun speak(speech: Speech): String? {
        if (speech.text.length > TextToSpeech.getMaxSpeechInputLength()) {
            return "Этот фрагмент слишком длинный для озвучивания."
        }
        if (!initialized) {
            pendingDevice = speech
            status("Подготавливаем китайский голос…")
            return null
        }
        if (!ready) return "Китайский голос ещё не готов или не установлен. Откройте настройки озвучивания."
        tts?.setSpeechRate(if (speech.slow) 0.65f else 0.9f)
        val id = "chinlearn-device-${++nextId}"
        if (tts?.speak(speech.text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS) {
            utterance = id
            return null
        }
        return "Не удалось воспроизвести звук. Проверьте настройки голоса."
    }

    private fun requestHanping(word: Word): String? {
        val wait = (hanpingBusyUntil - SystemClock.elapsedRealtime()).coerceAtLeast(0)
        if (wait == 0L) return launchHanping(word)
        pendingHanping = Runnable {
            pendingHanping = null
            launchHanping(word)?.let(::reportError)
        }.also { handler.postDelayed(it, wait) }
        return null
    }

    private fun launchHanping(word: Word): String? {
        // Hanping supplies no completion callback. Allow time for the recording before advancing.
        val duration = 1200L + Answers.tones(word).size * 700L
        hanpingBusyUntil = SystemClock.elapsedRealtime() + duration
        return try {
            externalPlaybackStarted = playback != null
            startExternal(Intent("com.hanpingchinese.cmn.intent.action.PLAY")
                .setPackage("com.embermitre.hanping.app.pro")
                .addCategory(Intent.CATEGORY_BROWSABLE)
                // Hanping 10.5 requires both written-form fields even when they are identical.
                .putExtra("s", word.hanzi).putExtra("t", word.hanzi).putExtra("p", HanpingPinyin.encode(word.numbered))
                .putExtra("LANG", "cmn").putExtra("_SOURCE", "chinlearn"))
            if (externalPlaybackStarted) {
                pendingHanping = Runnable {
                    pendingHanping = null
                    complete()
                }.also { handler.postDelayed(it, duration) }
            }
            null
        } catch (_: ActivityNotFoundException) {
            "Hanping не найден. Установите его или выберите системный голос."
        } catch (_: SecurityException) {
            "Эта версия Hanping не разрешает внешний запуск звука. Выберите системный голос."
        }
    }

    private fun takePlayback(): Playback? = playback.also {
        playback = null
        externalPlaybackStarted = false
    }

    private fun complete() { takePlayback()?.completed() }

    private fun reportError(error: String) {
        takePlayback()?.interrupted(error) ?: status(error)
    }

    internal fun onActivityPause() {
        // The PLAY intent briefly pauses Chinlearn while Hanping accepts the request.
        if (!externalPlaybackStarted) stop()
    }

    fun stop() {
        sentenceRequest = null
        pendingDevice = null
        pendingHanping?.let(handler::removeCallbacks)
        pendingHanping = null
        if (utterance != null) {
            utterance = null
            tts?.stop()
        }
        takePlayback()?.interrupted(null)
    }

    fun close() {
        closed = true
        stop()
        tts?.shutdown()
    }
}
