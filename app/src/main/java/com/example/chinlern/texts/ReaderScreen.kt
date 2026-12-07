package com.example.chinlern.texts

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.icu.text.BreakIterator
import android.os.Handler
import android.os.Looper
import android.text.Layout
import android.text.Selection
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.core.widget.NestedScrollView
import com.example.chinlern.Pronunciation
import com.example.chinlern.R
import com.example.chinlern.StudyStore
import com.example.chinlern.Word
import com.example.chinlern.StudyLayout
import com.example.chinlern.VocabularyLookup
import com.example.chinlern.WordDetailsSheet
import com.example.chinlern.WordCardUi
import com.example.chinlern.dictionary.OfflineDictionary
import com.example.chinlern.ScrollableDialogBuilder
import com.example.chinlern.withDragScrollbar
import java.util.Locale
import java.util.concurrent.Executors

internal class ReaderScreen(
    private val context: Context,
    private val library: TextLibrary,
    val document: TextLibrary.Document,
    private val dictionary: OfflineDictionary,
    private val vocabulary: () -> VocabularyLookup,
    private val details: ReaderWordSheet,
    store: StudyStore,
    voice: Pronunciation,
    private val memorize: (TextLibrary.Selection) -> Unit,
    private val practiceSentences: (ReaderScreen) -> Unit,
    private val track: (Dialog) -> Unit,
    private val closed: (ReaderScreen, Boolean) -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val dialog = Dialog(context, R.style.Theme_Chinlern)
    private val passage = PassageView(context)
    private var suppressCursorScroll = false
    private val scroll = object : ScrollView(context) {
        // TextView requests cursor visibility during pre-draw, which can move the reflow anchor.
        override fun requestChildRectangleOnScreen(child: View, rectangle: Rect, immediate: Boolean): Boolean =
            !suppressCursorScroll && super.requestChildRectangleOnScreen(child, rectangle, immediate)
    }
    private val passageFrame = FrameLayout(context)
    private val wordAnchor = View(context).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
    private var wordMenu: PopupMenu? = null
    private val sentences by lazy { ReaderSentences.spans(document.text) }
    val audio = ReaderAudio(context, store, voice, document.text, ::prepareHanping, track, ::followAudio)
    private val sentenceTranslations = document.sentenceTranslations
    private var translatedSentence: TextLibrary.SentenceTranslation? = null
    private val playTranslationSentence = ReadingUi.icon(context, R.drawable.ic_speaker, "Слушать предложение") {
        translatedSentence?.let { audio.playSelection(library.select(document, it.start, it.end)) }
    }
    private val translationText = ReadingUi.text(context, "", 17f).apply {
        setPadding(dp(14), dp(8), dp(18), dp(8))
        setTextIsSelectable(true)
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val translationRow = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = roundedSurface(R.color.chinlern_paper, R.color.chinlern_reading_gold_wash)
        visibility = View.GONE
        addView(object : NestedScrollView(context) {
            override fun onMeasure(width: Int, height: Int) {
                val limit = dp(112)
                val size = if (MeasureSpec.getMode(height) == MeasureSpec.UNSPECIFIED) limit
                    else minOf(limit, MeasureSpec.getSize(height))
                super.onMeasure(width, MeasureSpec.makeMeasureSpec(size, MeasureSpec.AT_MOST))
            }
        }.apply { addView(translationText, MATCH_PARENT, WRAP_CONTENT) }.withDragScrollbar(),
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(playTranslationSentence, dp(48), dp(48))
        addView(ReadingUi.icon(context, R.drawable.ic_close, "Скрыть перевод", ::hideSentenceTranslation), dp(48), dp(48))
    }
    private val boundaries = BreakIterator.getCharacterInstance().run {
        setText(document.text)
        generateSequence(first()) { next().takeUnless { it == BreakIterator.DONE } }.toList().toIntArray()
    }
    private var annotations: List<ReaderWords.Annotation>? = null
    private val suppliedNotes = document.wordNotes.associateBy(TextLibrary.WordNote::span)
    private val suppliedAnnotations by lazy {
        document.wordNotes.map { ReaderWords.Annotation(it.span, AnnotatedText.display(it.pinyin)) }
    }
    private var choices = library.pinyinChoices(document)
    private var inlinePinyin = library.inlinePinyin
    private var style = library.readingStyle
    private var lastSavedOffset = library.readingPosition(document)
    private val deferredSave = Runnable { savePosition() }
    private var finished = false
    private val positionLabel = if (document.text.length >= 300) TextView(context) else null
    private val progress = positionLabel?.let {
        ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.chinlern_gold))
            progressBackgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.chinlern_reading_gold_wash))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }
    private var rubyWidth = 0
    private var preservedOffset: Int? = null
    private var pendingBaseline: Int? = null
    private var restoringOffset = false
    private val passageBounds = Rect()
    private var wordRequest = 0
    private var pendingTap: Int? = null
    private var returnToLibrary = true

    fun show(actions: List<Pair<String, () -> Unit>>, initialOffset: Int?, selection: TextLibrary.Selection?) {
        val page = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(context, R.color.chinlern_paper))
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(context, R.color.chinlern_reading_surface))
        }
        val toolbar = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(2))
        }
        toolbar.addView(ReadingUi.icon(context, R.drawable.ic_stroke_back, "Назад", dialog::dismiss), dp(48), dp(48))
        toolbar.addView(ReadingUi.title(context, document.title, 22f).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
            marginStart = dp(8); marginEnd = dp(8)
        })
        toolbar.addView(ReadingUi.icon(context, R.drawable.ic_speaker, "Проигрыватель текста", audio::show), dp(48), dp(48))
        toolbar.addView(ReadingUi.icon(context, R.drawable.ic_text_size, "Настройки чтения", ::showTypography), dp(48), dp(48))
        toolbar.addView(ReadingUi.icon(context, R.drawable.ic_list_more, "Действия с текстом") {
            val menu = listOf(
                "Учить фрагмент" to ::pickFragment,
                context.getString(R.string.reader_sentence_practice) to { practiceSentences(this) }
            ) + actions
            track(ScrollableDialogBuilder(context).setTitle("Действия с текстом")
                .setItems(menu.map { it.first }.toTypedArray()) { _, index -> menu[index].second() }
                .show())
        }, dp(48), dp(48))
        header.addView(StudyLayout.centered(toolbar, 680), MATCH_PARENT, WRAP_CONTENT)

        val controls = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(4), dp(20), dp(12))
        }
        controls.addView(ReadingUi.button(context, "Пиньинь") {
            inlinePinyin = !inlinePinyin
            library.inlinePinyin = inlinePinyin
            renderPassage()
        }.apply {
            isCheckable = true
            isChecked = inlinePinyin
            textSize = 14f
            minHeight = dp(48)
        }, WRAP_CONTENT, WRAP_CONTENT)
        if (document.translation.isNotBlank()) {
            controls.addView(ReadingUi.button(context, "Перевод", action = ::showTranslation).apply {
                textSize = 14f
                minHeight = dp(48)
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(8) })
        }
        positionLabel?.let { label ->
            label.gravity = Gravity.END or Gravity.CENTER_VERTICAL
            label.textSize = 13f
            label.setSingleLine(true)
            label.setTextColor(WordCardUi.muted)
            label.visibility = View.INVISIBLE
            controls.addView(label, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        header.addView(StudyLayout.centered(controls, 680), MATCH_PARENT, WRAP_CONTENT)
        if (sentenceTranslations.isNotEmpty()) {
            val translationCard = FrameLayout(context).apply {
                addView(translationRow, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                    marginStart = dp(20)
                    marginEnd = dp(20)
                    bottomMargin = dp(10)
                })
            }
            header.addView(StudyLayout.centered(translationCard, 680), MATCH_PARENT, WRAP_CONTENT)
        }
        page.addView(header, MATCH_PARENT, WRAP_CONTENT)
        if (progress == null) page.addView(ReadingUi.rule(context), MATCH_PARENT, dp(1))
        else page.addView(progress, MATCH_PARENT, dp(3))

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(22), dp(24), dp(30))
        }
        if (document.source.isNotBlank()) content.addView(ReadingUi.text(context, document.source, 14f, muted = true).apply {
            setTextIsSelectable(true)
            setPadding(0, 0, 0, dp(16))
        })
        passage.setTextColor(ContextCompat.getColor(context, R.color.chinlern_ink))
        passage.highlightColor = ContextCompat.getColor(context, R.color.chinlern_pale_jade)
        passage.text = document.text
        applyStyle()
        WordDetailsSheet.enableWordLookup(passage, {}, ::select) { start, end -> memorize(selectionFor(start, end)) }
        passage.tap = { offset ->
            if (sentenceTranslations.isNotEmpty()) showSentenceTranslation(offset)
            else {
                val span = wordAt(offset)
                if (span == null) passage.highlight = null else {
                    select(span.start, span.end)
                    if (annotations == null && span !in suppliedNotes) pendingTap = offset
                }
            }
        }
        passage.longPress = ::showWordMenu
        if (sentenceTranslations.isNotEmpty()) {
            ViewCompat.addAccessibilityAction(passage, "Показать перевод предложения") { _, _ ->
                val point = offset()
                val sentence = sentenceTranslations.firstOrNull { it.end > point } ?: sentenceTranslations.last()
                showSentenceTranslation(maxOf(point.coerceAtMost(sentence.end - 1), sentence.start))
                true
            }
        }
        ViewCompat.addAccessibilityAction(passage, "Найти слово") { _, _ ->
            val first = annotations?.firstOrNull { it.span.end > offset() }?.span
                ?: wordAt(offset()) ?: ReaderWords.Span(0, boundaries[1])
            adjust(library.select(document, first.start, first.end), chosen = ::openSelection)
            true
        }
        passageFrame.addView(passage, MATCH_PARENT, WRAP_CONTENT)
        passageFrame.addView(wordAnchor, 1, 1)
        content.addView(passageFrame, MATCH_PARENT, WRAP_CONTENT)
        passage.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (inlinePinyin && right - left != oldRight - oldLeft &&
                right - left - passage.totalPaddingLeft - passage.totalPaddingRight != rubyWidth) {
                passage.post { if (dialog.isShowing) renderPassage() }
            }
        }
        scroll.clipToPadding = false
        scroll.addView(StudyLayout.centered(content, 680), MATCH_PARENT, WRAP_CONTENT)
        scroll.setOnScrollChangeListener { _, _, y, _, previous ->
            if (!restoringOffset && y != previous) {
                preservedOffset = null
                positionChanged()
            }
        }
        scroll.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateIndicator() }
        page.addView(scroll.withDragScrollbar(), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        page.addView(audio.view, MATCH_PARENT, WRAP_CONTENT)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(page)
        dialog.window?.let { window ->
            WindowCompat.setDecorFitsSystemWindows(window, false)
            ViewCompat.setOnApplyWindowInsetsListener(page) { view, insets ->
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        dialog.setOnDismissListener {
            finishReading()
            closed(this, returnToLibrary)
        }
        dialog.show()
        dialog.window?.setLayout(MATCH_PARENT, MATCH_PARENT)
        if (selection != null) jumpTo(selection)
        else (initialOffset ?: lastSavedOffset).takeIf { it > 0 }?.let(::restoreAfterLayout)
        refreshWords()
    }

    private fun showSentenceTranslation(offset: Int) {
        val index = sentenceTranslations.binarySearchBy(offset) { it.start }
        val sentence = sentenceTranslations.getOrNull(if (index < 0) -index - 2 else index)
            ?.takeIf { offset < it.end }
        translatedSentence = sentence
        playTranslationSentence.visibility = if (sentence == null) View.GONE else View.VISIBLE
        passage.sentenceHighlight = sentence?.let { ReaderWords.Span(it.start, it.end) }
        translationText.text = sentence?.translation ?: "Перевода для этого предложения нет."
        (translationText.parent as View).scrollTo(0, 0)
        translationRow.visibility = View.VISIBLE
    }

    private fun hideSentenceTranslation() {
        translatedSentence = null
        translationRow.visibility = View.GONE
        passage.sentenceHighlight = null
    }

    private fun showWordMenu(offset: Int, x: Float, y: Float): Boolean {
        if (offset !in document.text.indices) return false
        val fallback by lazy {
            val hit = boundaries.binarySearch(offset).let { if (it < 0) boundaries[-it - 2] else offset }
            BreakIterator.getWordInstance(Locale.SIMPLIFIED_CHINESE).run {
                setText(document.text)
                val start = if (isBoundary(hit)) hit else preceding(hit)
                selectionFor(start, following(start))
            }
        }
        fun selection(): TextLibrary.Selection {
            val word = wordAt(offset)
            return if (word != null && (annotations != null || word in suppliedNotes)) {
                library.select(document, word.start, word.end)
            } else fallback
        }
        wordAnchor.translationX = x
        wordAnchor.translationY = y
        val word = selection()
        passage.highlight = ReaderWords.Span(word.start, word.end)
        var openingDetails = false
        val themedContext = ContextThemeWrapper(context, R.style.ThemeOverlay_Chinlern_ReaderMenu)
        val menu = PopupMenu(themedContext, wordAnchor).apply {
            setForceShowIcon(true)
            menu.add("Выделить").setIcon(R.drawable.ic_reader_select).setOnMenuItemClickListener {
                adjust(selection(), title = "Выделить фрагмент", confirm = "Подробнее",
                    copyFragment = true, chosen = ::openSelection)
                true
            }
            menu.add("Копировать").setIcon(R.drawable.ic_reader_copy).setOnMenuItemClickListener {
                copy(selection())
                true
            }
            if (wordAt(offset) != null) {
                menu.add("Слушать слово").setIcon(R.drawable.ic_speaker).setOnMenuItemClickListener {
                    audio.playSelection(selection())
                    true
                }
            }
            sentenceAt(offset)?.let { sentence ->
                menu.add("Слушать предложение").setIcon(R.drawable.ic_speaker).setOnMenuItemClickListener {
                    audio.playSelection(sentence)
                    true
                }
            }
            menu.add("Подробнее").setIcon(R.drawable.ic_reader_info).setOnMenuItemClickListener {
                openingDetails = true
                val selected = selection()
                select(selected.start, selected.end)
                if (annotations == null && passage.highlight !in suppliedNotes) pendingTap = offset
                true
            }
        }
        menu.setOnDismissListener {
            wordMenu = null
            if (!openingDetails) passage.highlight = null
        }
        wordMenu = menu
        menu.show()
        return true
    }

    private fun sentenceAt(offset: Int): TextLibrary.Selection? {
        val index = sentences.binarySearchBy(offset) { it.start }
        val span = sentences.getOrNull(if (index < 0) -index - 2 else index)?.takeIf { offset < it.end }
        return span?.let { library.select(document, it.start, it.end) }
    }

    private fun prepareHanping(span: ReaderWords.Span, ready: (Word?) -> Unit) {
        val current = annotations
        val snapshot = vocabulary()
        val overrides = choices
        worker.execute {
            val readings = current ?: ReaderAnnotations.load(document, boundaries, snapshot, dictionary)
            val word = ReaderSpeech.hanping(document.text, span, readings) { annotation ->
                val selected = overrides[annotation.span] ?: annotation.ruby
                val automatic = annotation.numbered
                when {
                    selected.isNullOrBlank() || selected == "?" -> null
                    selected == annotation.ruby && !automatic.isNullOrBlank() -> automatic
                    else -> {
                        val form = document.text.substring(annotation.span.start, annotation.span.end)
                        AnnotatedText.numbered(selected).takeIf { it.isNotBlank() }
                            ?: snapshot.exact(form).firstOrNull { ReaderSpeech.matches(selected, it.word.numbered) }?.word?.numbered
                            ?: runCatching { dictionary.exact(form) }.getOrDefault(emptyList())
                                .firstOrNull { ReaderSpeech.matches(selected, it.pinyin) }?.pinyin
                    }
                }
            }
            handler.post { if (!finished) ready(word) }
        }
    }

    private fun followAudio(span: ReaderWords.Span?) {
        passage.audioHighlight = span
        if (span == null) return
        val layout = passage.layout ?: return
        val y = passageTextTop() + layout.getLineTop(layout.getLineForOffset(span.start))
        if (y < scroll.scrollY || y >= scroll.scrollY + scroll.height - dp(48)) {
            scroll.smoothScrollTo(0, y - dp(12))
        }
    }

    private fun copy(selection: TextLibrary.Selection) {
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(document.title, selection.quote))
    }

    private fun showTranslation() {
        val translated = ReadingUi.text(context, document.translation).apply {
            setPadding(dp(24), dp(12), dp(24), dp(16))
            setTextIsSelectable(true)
        }
        track(ScrollableDialogBuilder(context).setTitle("Перевод")
            .setView(NestedScrollView(context).apply { addView(translated, MATCH_PARENT, WRAP_CONTENT) }.withDragScrollbar())
            .setPositiveButton("Закрыть", null).show())
    }

    private fun showTypography() {
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        fun controls(label: String, values: List<Int>, names: List<String>, selected: Int,
            direction: Int, choose: (Int) -> Unit) {
            content.addView(ReadingUi.title(context, label, 16f).apply {
                setPadding(0, dp(8), 0, dp(4))
            })
            val group = RadioGroup(context).apply { orientation = direction }
            values.forEachIndexed { index, value ->
                group.addView(RadioButton(context).apply {
                    id = View.generateViewId()
                    text = names[index]
                    minHeight = dp(48)
                })
                if (value == selected) group.check(group.getChildAt(index).id)
            }
            group.setOnCheckedChangeListener { _, checked ->
                val selectedIndex = group.indexOfChild(group.findViewById(checked))
                values.getOrNull(selectedIndex)?.let(choose)
            }
            content.addView(group)
        }
        val sizes = TextLibrary.ReadingStyle.sizes
        val config = context.resources.configuration
        val sizeControls = if (config.screenWidthDp < 360 || config.fontScale > 1.2f) LinearLayout.VERTICAL
            else LinearLayout.HORIZONTAL
        controls("Размер текста", sizes, sizes.map(Int::toString), style.size, sizeControls) {
            changeStyle(style.copy(size = it))
        }
        controls("Межстрочный интервал", TextLibrary.ReadingStyle.spacings,
            listOf("Плотный", "Обычный", "Широкий"), style.spacing, LinearLayout.VERTICAL) {
            changeStyle(style.copy(spacing = it))
        }
        track(ScrollableDialogBuilder(context).setTitle("Настройки чтения")
            .setView(NestedScrollView(context).apply { addView(content) }.withDragScrollbar())
            .setPositiveButton("Готово", null).show())
    }

    private fun changeStyle(updated: TextLibrary.ReadingStyle) {
        if (style == updated) return
        val anchor = offset()
        style = updated
        library.readingStyle = updated
        applyStyle()
        restoreAfterLayout(anchor)
        if (inlinePinyin) renderPassage()
    }

    private fun applyStyle() {
        passage.textSize = style.size.toFloat()
        passage.setLineSpacing(sp(style.spacing.toFloat()), 1f)
    }

    fun jumpTo(selection: TextLibrary.Selection) {
        pendingTap = null
        hideSentenceTranslation()
        passage.highlight = ReaderWords.Span(selection.start, selection.end)
        if (!scroll.isLaidOut || scroll.isLayoutRequested || restoringOffset) restoreAfterLayout(selection.start)
        else {
            preservedOffset = selection.start
            placeAnchor()
        }
    }

    fun refreshWords() {
        if (!dialog.isShowing) return
        val snapshot = vocabulary()
        val request = ++wordRequest
        worker.execute {
            val proposed = ReaderAnnotations.load(document, boundaries, snapshot, dictionary)
            handler.post {
                if (dialog.isShowing && request == wordRequest) {
                    annotations = proposed
                    if (inlinePinyin) renderPassage()
                    pendingTap?.let { offset ->
                        pendingTap = null
                        val span = wordAt(offset) ?: return@let
                        if (details.selection != null) select(span.start, span.end)
                    }
                }
            }
        }
    }

    private fun wordAt(offset: Int): ReaderWords.Span? {
        if (offset !in document.text.indices) return null
        val proposed = annotations
        if (proposed != null) {
            val index = proposed.binarySearchBy(offset) { it.span.start }
            return proposed.getOrNull(if (index < 0) -index - 2 else index)?.span?.takeIf { offset < it.end }
        }
        val notes = document.wordNotes
        val supplied = notes.binarySearchBy(offset) { it.start }
        notes.getOrNull(if (supplied < 0) -supplied - 2 else supplied)?.let { note ->
            if (offset < note.end) return note.span
        }
        val index = boundaries.binarySearch(offset).let { if (it < 0) -it - 2 else it }
        val start = boundaries[index]
        return if (Character.UnicodeScript.of(document.text.codePointAt(start)) == Character.UnicodeScript.HAN)
            ReaderWords.Span(start, boundaries[index + 1]) else null
    }

    private fun selectionFor(start: Int, end: Int): TextLibrary.Selection {
        val left = boundaries.binarySearch(start).let { if (it < 0) boundaries[-it - 2] else start }
        val right = boundaries.binarySearch(end).let { if (it < 0) boundaries[-it - 1] else end }
        return library.select(document, left, right)
    }

    private fun select(start: Int, end: Int) {
        pendingTap = null
        openSelection(selectionFor(start, end))
    }

    private fun pickFragment() {
        val text = document.text
        val anchor = offset()
        val point = boundaries.firstOrNull { it >= anchor && it < text.length && Character.isLetterOrDigit(text.codePointAt(it)) }
            ?: boundaries.lastOrNull { it < anchor && Character.isLetterOrDigit(text.codePointAt(it)) }
        if (point == null) {
            android.widget.Toast.makeText(context, "Выберите фрагмент с буквами или цифрами.", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val sentence = TextLibrary.sentenceRange(text, point, point + Character.charCount(text.codePointAt(point)))
        chooseFragment(sentence, point)
    }

    fun memorizeSentence(selection: TextLibrary.Selection) {
        if (selection.end - selection.start <= TextRecall.MAX_LENGTH) {
            memorize(selection)
            return
        }
        val point = (selection.start until selection.end).first {
            Character.isLetterOrDigit(document.text.codePointAt(it))
        }
        chooseFragment(ReaderWords.Span(selection.start, selection.end), point)
    }

    private fun chooseFragment(sentence: ReaderWords.Span, point: Int) {
        val start = if (point - sentence.start >= TextRecall.MAX_LENGTH) point else sentence.start
        val selectionStart = boundaries.first { it >= start }
        val selectionEnd = boundaries.last { it <= minOf(sentence.end, selectionStart + TextRecall.MAX_LENGTH) }
        if (selectionEnd <= selectionStart) {
            android.widget.Toast.makeText(context, "Выберите более короткий фрагмент.", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        adjust(library.select(document, selectionStart, selectionEnd), "Фрагмент для запоминания",
            "Сохранить фрагмент", TextRecall.MAX_LENGTH, chosen = memorize)
    }

    private fun openSelection(selection: TextLibrary.Selection) {
        val span = ReaderWords.Span(selection.start, selection.end)
        passage.highlight = span
        val note = suppliedNotes[span]
        val reading = if (note != null || (annotations != null && wordAt(span.start) == span)) {
            ReaderWordSheet.OccurrenceReading({ choices[span] }) { override ->
                library.choosePinyin(selection, override)
                choices = library.pinyinChoices(document)
                if (inlinePinyin) renderPassage()
            }
        } else null
        val auto = annotations?.let { list ->
            list.getOrNull(list.binarySearchBy(span.start) { it.span.start })?.takeIf { it.span == span }?.numbered
        }
        val sentence = sentenceAt(selection.start)?.takeIf { it.quote != selection.quote }
        details.open(selection, reading, note, auto.orEmpty(), audio::playWord, sentence, audio::playSelection, { current ->
            pendingTap = null
            adjust(current) { changed -> openSelection(changed) }
        }) {
            pendingTap = null
            passage.highlight = null
        }
    }

    private fun adjust(
        selection: TextLibrary.Selection, title: String = "Изменить границы",
        confirm: String = "Найти слово", maximum: Int = Int.MAX_VALUE,
        copyFragment: Boolean = false, chosen: (TextLibrary.Selection) -> Unit
    ) {
        var start = boundaries.binarySearch(selection.start)
        var end = boundaries.binarySearch(selection.end)
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        val preview = ReadingUi.text(context, "", 23f).apply {
            background = roundedSurface(R.color.chinlern_reading_surface, R.color.chinlern_pale_jade)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            maxLines = if (maximum == Int.MAX_VALUE) 3 else 5
            ellipsize = TextUtils.TruncateAt.END
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        column.addView(preview)
        val selectionColor = ContextCompat.getColor(context, R.color.chinlern_pale_jade)
        fun allowed(left: Int, right: Int) = left >= 0 && right <= boundaries.lastIndex && left < right &&
            boundaries[right] - boundaries[left] <= maximum
        val boundariesChanged = mutableListOf<() -> Unit>()
        fun refresh() {
            val text = document.text
            val from = boundaries[start]
            val to = boundaries[end]
            val before = text.substring(boundaries[(start - 8).coerceAtLeast(0)], from).substringAfterLast('\n')
            val after = text.substring(to, boundaries[(end + 8).coerceAtMost(boundaries.lastIndex)]).substringBefore('\n')
            preview.text = SpannableStringBuilder().apply {
                if (before.isNotEmpty()) {
                    append(before, ForegroundColorSpan(WordCardUi.muted), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                append(text.substring(from, to), BackgroundColorSpan(selectionColor), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (after.isNotEmpty()) {
                    append(after, ForegroundColorSpan(WordCardUi.muted), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            boundariesChanged.forEach { it() }
        }
        fun boundaryRow(label: String, isStart: Boolean) {
            val row = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), 0, dp(4), 0)
            }
            row.addView(ReadingUi.text(context, label), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            listOf("влево" to R.drawable.ic_stroke_back, "вправо" to R.drawable.ic_reader_next)
                .forEachIndexed { index, (direction, icon) ->
                    val step = if (index == 0) -1 else 1
                    val left = if (isStart) step else 0
                    val right = if (isStart) 0 else step
                    val button = ReadingUi.icon(context, icon, "$label $direction") {
                        start += left
                        end += right
                        refresh()
                    }
                    row.addView(button, dp(48), dp(48))
                    boundariesChanged.add { button.isEnabled = allowed(start + left, end + right) }
                }
            column.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                if (isStart) topMargin = dp(8)
            })
        }
        boundaryRow("Начало", isStart = true)
        boundaryRow("Конец", isStart = false)
        fun selected() = library.select(document, boundaries[start], boundaries[end])
        lateinit var selectionDialog: Dialog
        if (copyFragment) {
            column.addView(ReadingUi.button(context, "Учить фрагмент") {
                selectionDialog.dismiss()
                memorize(selected())
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        }
        refresh()
        val builder = ScrollableDialogBuilder(context).setTitle(title)
            .setView(NestedScrollView(context).apply { addView(column) }.withDragScrollbar())
            .setNegativeButton("Отмена", null)
            .setPositiveButton(confirm) { _, _ -> chosen(selected()) }
        if (copyFragment) builder.setNeutralButton("Копировать") { _, _ -> copy(selected()) }
        selectionDialog = builder.show()
        track(selectionDialog)
    }

    private fun renderPassage() {
        val words = annotations ?: suppliedAnnotations
        val availableWidth = passage.width - passage.totalPaddingLeft - passage.totalPaddingRight
        if (inlinePinyin && (words.isEmpty() || availableWidth <= 0)) return
        val layout = passage.layout
        val viewportTop = if (layout == null) 0 else scroll.scrollY - passageTextTop()
        val firstLine = layout?.getLineForVertical(viewportTop)
        val anchor = if (restoringOffset || layout == null || firstLine == null) offset() else {
            preservedOffset?.takeIf { layout.getLineForOffset(it) == firstLine }
                ?: layout.getLineStart(firstLine)
        }
        val baseline = if (restoringOffset) pendingBaseline else if (scroll.scrollY > 0) {
            firstLine?.let { layout.getLineBaseline(it) - viewportTop }
        } else null
        restoreAfterLayout(anchor, baseline)
        if (inlinePinyin) {
            val readingSize = sp(style.size / 2f)
            rubyWidth = availableWidth
            passage.text = SpannableStringBuilder(document.text).apply {
                words.forEach { (span, automatic) ->
                    val reading = choices[span] ?: automatic
                    if (reading != null) setSpan(ReaderRubySpan(reading, readingSize, dp(2), availableWidth),
                        span.start, span.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        } else {
            rubyWidth = 0
            passage.text = document.text
        }
        // TextView otherwise resets its cursor to the start when replacing its text.
        Selection.setSelection(passage.text as Spannable, anchor)
    }

    private fun restoreAfterLayout(anchor: Int, baseline: Int? = null) {
        preservedOffset = anchor
        pendingBaseline = baseline
        if (restoringOffset) return
        restoringOffset = true
        suppressCursorScroll = true
        scroll.doOnPreDraw {
            placeAnchor()
            scroll.post { if (!restoringOffset) suppressCursorScroll = false }
        }
    }

    private fun placeAnchor() {
        restoringOffset = true
        val target = preservedOffset ?: 0
        val layout = passage.layout
        val baseline = pendingBaseline
        val y = if (layout == null || (target == 0 && baseline == null)) 0 else {
            val line = layout.getLineForOffset(target)
            val top = layout.getLineTop(line)
            val relativeTop = if (baseline == null) top else {
                (layout.getLineBaseline(line) - baseline).coerceIn(top, layout.getLineBottom(line) - 1)
            }
            passageTextTop() + relativeTop
        }
        scroll.scrollTo(0, y)
        pendingBaseline = null
        restoringOffset = false
        positionChanged()
    }

    private fun positionChanged() {
        updateIndicator()
        handler.removeCallbacks(deferredSave)
        if (!finished && offset() != lastSavedOffset) handler.postDelayed(deferredSave, 500L)
    }

    private fun updateIndicator() {
        val label = positionLabel ?: return
        val scrollable = scroll.canScrollVertically(1) || scroll.canScrollVertically(-1)
        label.visibility = if (scrollable) View.VISIBLE else View.INVISIBLE
        val value = when {
            !scroll.canScrollVertically(-1) -> 0
            !scroll.canScrollVertically(1) -> 100
            else -> (offset() * 100 / document.text.length).coerceIn(0, 99)
        }
        progress?.let {
            it.visibility = if (scrollable) View.VISIBLE else View.INVISIBLE
            it.progress = value
        }
        val display = "$value%"
        if (label.text.toString() != display) {
            label.text = display
            label.contentDescription = "Позиция в тексте $display"
        }
    }

    private fun passageTextTop(): Int {
        passage.getDrawingRect(passageBounds)
        scroll.offsetDescendantRectToMyCoords(passage, passageBounds)
        return passageBounds.top + passage.totalPaddingTop
    }

    fun offset(): Int = preservedOffset ?: passage.layout?.let { layout ->
        val top = scroll.scrollY - passageTextTop()
        layout.getLineStart(layout.getLineForVertical(top))
    } ?: 0

    fun close() {
        returnToLibrary = false
        finishReading()
        dialog.dismiss()
    }

    fun savePosition() {
        handler.removeCallbacks(deferredSave)
        if (finished || (preservedOffset == null && passage.layout == null)) return
        val current = offset()
        if (current == lastSavedOffset) return
        library.saveReadingPosition(document, current)
        lastSavedOffset = current
    }

    private fun finishReading() {
        if (finished) return
        savePosition()
        finished = true
        audio.stop()
        wordMenu?.dismiss()
        details.close()
        worker.shutdownNow()
    }
    private fun roundedSurface(fill: Int, border: Int) = GradientDrawable().apply {
        setColor(ContextCompat.getColor(context, fill))
        setStroke(dp(1), ContextCompat.getColor(context, border))
        cornerRadius = dp(14).toFloat()
    }

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()
    private fun sp(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, context.resources.displayMetrics)

    private class PassageView(context: Context) : androidx.appcompat.widget.AppCompatTextView(context) {
        init {
            setSpannableFactory(object : Spannable.Factory() {
                override fun newSpannable(source: CharSequence): Spannable =
                    source as? SpannableStringBuilder ?: super.newSpannable(source)
            })
        }

        var tap: (Int) -> Unit = {}
        var longPress: (Int, Float, Float) -> Boolean = { _, _, _ -> false }
        var sentenceHighlight: ReaderWords.Span? = null
            set(value) { field = value; invalidate() }
        var audioHighlight: ReaderWords.Span? = null
            set(value) { field = value; invalidate() }
        var highlight: ReaderWords.Span? = null
            set(value) { field = value; invalidate() }
        private val highlightPath = Path()
        private val lineBounds = Path()
        private val visibleBounds = Rect()
        private val sentenceColor = ContextCompat.getColor(context, R.color.chinlern_reading_gold_wash)
        private val wordColor = ContextCompat.getColor(context, R.color.chinlern_pale_jade)
        private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            pathEffect = CornerPathEffect(5 * resources.displayMetrics.density)
        }
        private var hadSelection = false
        private var pressedX = 0f
        private var pressedY = 0f
        private var pressHandled = false
        private val detector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(event: MotionEvent) = true

            override fun onSingleTapUp(event: MotionEvent): Boolean {
                if (hadSelection || pressHandled) return false
                val offset = offsetAt(event.x, event.y) ?: return false
                tap(offset)
                return true
            }
        }).apply {
            // Consecutive taps can target different sentences.
            setOnDoubleTapListener(null)
        }

        init {
            setOnLongClickListener {
                val offset = offsetAt(pressedX, pressedY)
                pressHandled = offset != null && longPress(offset, pressedX, pressedY)
                pressHandled
            }
        }

        private fun offsetAt(viewX: Float, viewY: Float): Int? {
            val layout = layout ?: return null
            val x = viewX - totalPaddingLeft
            val y = viewY - totalPaddingTop
            if (y < 0 || y >= layout.height) return null
            val line = layout.getLineForVertical(y.toInt())
            if (x < layout.getLineLeft(line) || x >= layout.getLineRight(line)) return null
            val caret = layout.getOffsetForHorizontal(line, x)
            val annotated = text as? Spanned
            annotated?.getSpans(caret, caret, ReaderRubySpan::class.java)?.forEach { ruby ->
                val start = annotated.getSpanStart(ruby)
                val end = annotated.getSpanEnd(ruby)
                if (layout.getLineForOffset(start) == line) {
                    val left = layout.getPrimaryHorizontal(start)
                    if (x >= left && x < left + ruby.getSize(paint, annotated, start, end, null)) return start
                }
            }
            val start = layout.getLineStart(line)
            val leftHalf = x < layout.getPrimaryHorizontal(caret)
            val rtl = caret < text.length && layout.isRtlCharAt(caret)
            return if (caret > start && (caret == text.length || leftHalf != rtl)) caret - 1 else caret
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                hadSelection = hasSelection()
                pressedX = event.x
                pressedY = event.y
                pressHandled = false
            }
            val handled = super.onTouchEvent(event)
            detector.onTouchEvent(event)
            return handled
        }

        private fun drawHighlight(canvas: Canvas, layout: Layout, span: ReaderWords.Span, color: Int) {
            if (!canvas.getClipBounds(visibleBounds)) return
            val first = layout.getLineForOffset(span.start)
            val last = layout.getLineForOffset(span.end - 1)
            val topLine = layout.getLineForVertical(visibleBounds.top)
            val bottomLine = layout.getLineForVertical(visibleBounds.bottom)
            highlightPaint.color = color
            for (line in maxOf(first, topLine)..minOf(last, bottomLine)) {
                val start = maxOf(span.start, layout.getLineStart(line))
                val end = minOf(span.end, layout.getLineVisibleEnd(line))
                if (start >= end) continue
                highlightPath.reset()
                layout.getSelectionPath(start, end, highlightPath)
                lineBounds.reset()
                val bottom = layout.getLineBottom(line) -
                    if (line < layout.lineCount - 1) lineSpacingExtra / 2 else 0f
                lineBounds.addRect(layout.getLineLeft(line), layout.getLineTop(line).toFloat(),
                    layout.getLineRight(line), bottom, Path.Direction.CW)
                highlightPath.op(lineBounds, Path.Op.INTERSECT)
                canvas.drawPath(highlightPath, highlightPaint)
            }
        }

        override fun onDraw(canvas: Canvas) {
            val layout = layout
            if (layout != null && (sentenceHighlight != null || audioHighlight != null || highlight != null)) {
                canvas.save()
                canvas.translate(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat())
                sentenceHighlight?.let { drawHighlight(canvas, layout, it, sentenceColor) }
                audioHighlight?.let { drawHighlight(canvas, layout, it, wordColor) }
                highlight?.let { drawHighlight(canvas, layout, it, wordColor) }
                canvas.restore()
            }
            super.onDraw(canvas)
        }
    }
}
