package com.example.chinlern.texts

import android.app.Dialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.widget.TooltipCompat
import com.example.chinlern.Pronunciation
import com.example.chinlern.R
import com.example.chinlern.ScrollableDialogBuilder
import com.example.chinlern.StudyLayout
import com.example.chinlern.StudyStore
import com.example.chinlern.Word
import com.example.chinlern.WordCardUi.append
import com.example.chinlern.WordCardUi.dp

internal class ReaderAudio(
    private val context: Context,
    private val store: StudyStore,
    private val voice: Pronunciation,
    private val text: String,
    private val prepareHanping: (ReaderWords.Span, (Word?) -> Unit) -> Unit,
    private val track: (Dialog) -> Unit,
    private val follow: (ReaderWords.Span?) -> Unit
) {
    private val spans by lazy { ReaderSentences.spans(text) }
    private var index = 0
    private var playing = false
    private var generation = 0
    private var preparing = false
    private var notifiedFallback = false

    private val position = ReadingUi.text(context, "", 14f, muted = true).apply {
        gravity = Gravity.CENTER
    }
    private val voicePicker = ReadingUi.button(context, "", action = ::chooseVoice)
    private val previous = ReadingUi.icon(context, R.drawable.ic_stroke_back, "Предыдущее предложение") { move(-1) }
    private val next = ReadingUi.icon(context, R.drawable.ic_reader_next, "Следующее предложение") { move(1) }
    private val toggle = ReadingUi.icon(context, R.drawable.ic_reader_play, "Слушать весь текст") {
        if (playing) stop() else start()
    }
    private val reset = ReadingUi.icon(context, R.drawable.ic_reader_stop, "Остановить") {
        stop()
        index = 0
        render()
    }
    val view = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(context.getColor(R.color.chinlern_reading_surface))
        visibility = View.GONE
        addView(ReadingUi.rule(context), MATCH_PARENT, context.dp(1))
        val status = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(12), context.dp(4), context.dp(12), 0)
            voicePicker.minimumHeight = context.dp(48)
            addView(voicePicker)
            addView(position, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(ReadingUi.icon(context, R.drawable.ic_close, "Скрыть проигрыватель", ::hide),
                context.dp(48), context.dp(48))
        }
        val controls = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            listOf(previous, toggle, reset, next).forEach { addView(it, context.dp(48), context.dp(48)) }
        }
        addView(StudyLayout.centered(status, 680), MATCH_PARENT, WRAP_CONTENT)
        addView(controls, MATCH_PARENT, WRAP_CONTENT)
    }

    fun show() {
        if (spans.isEmpty()) {
            toast("В тексте нет предложений для озвучивания.")
            return
        }
        view.visibility = View.VISIBLE
        render()
    }

    private fun hide() {
        stop()
        view.visibility = View.GONE
    }

    private fun start() {
        stop()
        playing = true
        render()
        playCurrent(generation)
    }

    private fun playCurrent(token: Int) {
        playParts(spans[index], token, followPlayback = true) {
            if (index < spans.lastIndex) {
                index++
                render()
                playCurrent(token)
            } else {
                index = 0
                stop()
            }
        }
    }

    private fun move(delta: Int) {
        val resume = playing
        stop()
        index = (index + delta).coerceIn(spans.indices)
        if (resume) start() else {
            follow(spans[index])
            render()
        }
    }

    fun playSelection(selection: TextLibrary.Selection) {
        stop()
        playParts(ReaderWords.Span(selection.start, selection.end), generation, followPlayback = false) {}
    }

    private fun playParts(span: ReaderWords.Span, token: Int, followPlayback: Boolean, complete: () -> Unit) {
        val parts = ReaderSentences.playbackParts(text, span)
        fun playPart(index: Int) {
            val part = parts.getOrNull(index)
            if (part == null) complete() else {
                if (followPlayback) follow(part)
                speak(part, token) { playPart(index + 1) }
            }
        }
        playPart(0)
    }

    fun playWord(word: Word) {
        stop()
        val hanping = if (store.audioProvider == "hanping") ReaderSpeech.hanpingWord(word.hanzi, word.numbered) else null
        play(word.hanzi, hanping, generation) {}
    }

    private fun speak(span: ReaderWords.Span, token: Int, advance: () -> Unit) {
        val quote = text.substring(span.start, span.end)
        if (store.audioProvider != "hanping") {
            play(quote, null, token, advance)
            return
        }
        preparing = true
        prepareHanping(span) { word ->
            if (token == generation) {
                preparing = false
                play(quote, word, token, advance)
            }
        }
    }

    private fun play(quote: String, hanping: Word?, token: Int, advance: () -> Unit) {
        if (store.audioProvider == "hanping" && hanping == null && !notifiedFallback) {
            notifiedFallback = true
            toast("Для этого фрагмента нет полного пиньиня. Используется системный голос.")
        }
        voice.playReader(quote, hanping, store.slowAudio, object : Pronunciation.Playback {
            override fun completed() {
                if (token == generation) advance()
            }

            override fun interrupted(error: String?) {
                if (token != generation) return
                stop()
                error?.let(::toast)
            }
        })
    }

    fun pausePreparation() {
        if (preparing) stop()
    }

    fun stop() {
        generation++
        preparing = false
        playing = false
        notifiedFallback = false
        voice.stop()
        follow(null)
        render()
    }

    private fun render() {
        if (view.visibility != View.VISIBLE) return
        position.text = context.getString(R.string.reader_sentence_position, index + 1, spans.size)
        val label = when {
            playing -> "Пауза"
            index > 0 -> "Продолжить"
            else -> "Слушать весь текст"
        }
        toggle.contentDescription = label
        TooltipCompat.setTooltipText(toggle, label)
        toggle.setImageResource(if (playing) R.drawable.ic_reader_pause else R.drawable.ic_reader_play)
        previous.isEnabled = index > 0
        next.isEnabled = index < spans.lastIndex
        voicePicker.text = if (store.audioProvider == "hanping") "Hanping" else "Системный голос"
    }

    private fun chooseVoice() {
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(20), 0, context.dp(20), 0)
        }
        val slow = android.widget.CheckBox(context).apply {
            text = "Медленнее (системный голос)"
            minHeight = context.dp(48)
            isChecked = store.slowAudio
        }
        content.append(slow)
        var provider = store.audioProvider
        track(ScrollableDialogBuilder(context).setTitle("Озвучивание")
            .setSingleChoiceItems(arrayOf("Системный голос", "Hanping"), if (provider == "hanping") 1 else 0) { _, choice ->
                provider = if (choice == 1) "hanping" else "system"
            }.setView(content)
            .setPositiveButton("Применить") { _, _ ->
                if (provider != store.audioProvider || slow.isChecked != store.slowAudio) {
                    stop()
                    store.audioProvider = provider
                    store.slowAudio = slow.isChecked
                    store.save()
                    render()
                }
            }.setNegativeButton("Отмена", null).show())
    }

    private fun toast(value: String) = Toast.makeText(context, value, Toast.LENGTH_SHORT).show()
}
