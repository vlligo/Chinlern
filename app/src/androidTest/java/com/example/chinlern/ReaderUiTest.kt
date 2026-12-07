package com.example.chinlern

import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isPlatformPopup
import androidx.test.espresso.matcher.RootMatchers.withDecorView
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chinlern.data.ProfileStorage
import org.junit.Assert.*
import org.junit.Test

class ReaderUiTest {
    @Test fun audioPlayerNavigatesAndRemembersTheVoiceChoice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ProfileStorage.open(context, "chinlearn_v1").edit().clear().commit()
        val store = StudyStore(context)
        store.route = "words"
        store.audioProvider = "system"
        store.save()
        val document = store.textLibrary.save("Audio player fixture", "你好！水。")
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withText("Мои тексты")).perform(scrollToLibraryControl(), click())
            onView(withText(document.title)).perform(click())
            onView(withContentDescription("Проигрыватель текста")).perform(click())
            onView(withText("Предложение 1 из 2")).check(matches(isDisplayed()))
            onView(withContentDescription("Следующее предложение")).perform(click())
            onView(withText("Предложение 2 из 2")).check(matches(isDisplayed()))
            onView(withContentDescription("Остановить")).perform(click())
            onView(withText("Предложение 1 из 2")).check(matches(isDisplayed()))
            onView(withText("Системный голос")).perform(click())
            onView(withText("Hanping")).perform(click())
            onView(withText("Применить")).perform(click())
            onView(withText("Hanping")).check(matches(isDisplayed()))
            onView(withContentDescription("Скрыть проигрыватель")).perform(click())
            onView(withContentDescription("Проигрыватель текста")).perform(click())
            onView(withText("Hanping")).check(matches(isDisplayed()))
        }
        assertEquals("hanping", StudyStore(context).audioProvider)
    }

    @Test fun pastedTextPersistsAndReadingDoesNotChangeLearning() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ProfileStorage.open(context, "chinlearn_v1").edit().clear().commit()
        val store = StudyStore(context)
        store.route = "words"; store.save()
        val before = store.syncSnapshot()
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withText("Мои тексты")).perform(scrollToLibraryControl(), click())
            onView(withText("Добавить текст")).perform(click())
            onView(withHint("Название текста")).perform(replaceText("Reader fixture"))
            onView(withHint("Вставьте китайский текст")).perform(replaceText("水"), closeSoftKeyboard())
            onView(withText("Сохранить")).perform(click())
            onView(withText("水")).check(matches(isDisplayed()))
            onView(withText("水")).perform(tapCharacter(0, long = true))
            onView(withText("Подробнее")).inRoot(isPlatformPopup()).perform(click())
            waitForText("Мои слова")
            waitForSearchText("Сохранить контекст").perform(scrollToLibraryControl(), click())
            pressBack()

            onView(withContentDescription("Действия с текстом")).perform(click())
            onView(withText("Сохранённые контексты")).perform(click())
            onView(withText("水 — 水")).check(matches(isDisplayed()))
            pressBack()
            onView(withText("水")).perform(tapCharacter(0, long = true))
            onView(withText("Выделить")).inRoot(isPlatformPopup()).perform(click())
            onView(withText("Учить фрагмент")).perform(click())
            waitForText("Скрыть текст")
            pressBack()
        }
        val restored = StudyStore(context)
        assertEquals("水", restored.textLibrary.documents().single().text)
        assertEquals("水", restored.textRecall.queue().due.single().quote)
        assertEquals(before, restored.syncSnapshot())
    }

    @Test fun importsModelResponseAndSeparatesSentenceTapsFromWordActions() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ProfileStorage.open(context, "chinlearn_v1").edit().clear().commit()
        val store = StudyStore(context)
        store.route = "words"
        store.save()
        val before = store.syncSnapshot()
        val original = "你好！\n水。"
        val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            onView(withText("Мои тексты")).perform(scrollToLibraryControl(), click())
            onView(withText("Импорт текста с переводом")).perform(click())
            onView(withText("Правила для модели")).perform(click())
            onView(withText("Скопировать правила")).perform(click())
            activity.onActivity {
                assertEquals(com.example.chinlern.texts.TextImport.prompt,
                    clipboard.primaryClip?.getItemAt(0)?.text?.toString())
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Fixture", """
                    {"title":"Bilingual fixture","text":"你好！\n水。","sentences":[
                        {"text":"你好！","translation":"Привет!"},
                        {"text":"水。","translation":"Вода."}
                    ]}
                """.trimIndent()))
            }
            onView(withText("Вставить ответ модели")).perform(click())
            onView(withText("Вставить из буфера")).perform(click())
            onView(withText("Проверить")).perform(click())
            onView(withText("Проверьте текст")).check(matches(isDisplayed()))
            assertTrue(StudyStore(context).textLibrary.documents().isEmpty())
            onView(withText("Сохранить")).perform(click())

            onView(withText(original)).perform(tapCharacter(0))
            onView(withText("Привет!")).check(matches(isDisplayed()))
            onView(withText(original)).perform(tapCharacter(4))
            onView(withText("Вода.")).check(matches(isDisplayed()))
            onView(withText(original)).perform(tapCharacter(4, long = true))
            onView(withText("Копировать")).inRoot(isPlatformPopup()).perform(click())
            activity.onActivity { assertEquals("水", clipboard.primaryClip?.getItemAt(0)?.text?.toString()) }

            onView(withText(original)).perform(tapCharacter(4, long = true))
            onView(withText("Выделить")).inRoot(isPlatformPopup()).perform(click())
            onView(withContentDescription("Конец вправо")).perform(click())
            onView(withText("Копировать")).perform(click())
            activity.onActivity { assertEquals("水。", clipboard.primaryClip?.getItemAt(0)?.text?.toString()) }

            onView(withText(original)).perform(tapCharacter(4, long = true))
            onView(withText("Подробнее")).inRoot(isPlatformPopup()).perform(click())
            waitForText("Мои слова")
            pressBack()
            onView(withContentDescription("Скрыть перевод")).perform(click())
            onView(withText("Вода.")).check(matches(withEffectiveVisibility(Visibility.GONE)))
        }
        val restored = StudyStore(context)
        assertEquals(original, restored.textLibrary.documents().single().text)
        assertEquals(before, restored.syncSnapshot())
    }

    @Test fun tapShowsWholeDictionaryWordAndSavesToChosenPack() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ProfileStorage.open(context, "chinlearn_v1").edit().clear().commit()
        val store = StudyStore(context)
        val originalPack = store.activePackId
        store.importPack("Reader target", listOf(store.words.first()))
        val targetPack = store.activePackId
        store.editPack(originalPack)
        store.route = "words"
        store.save()
        val text = "我今天去图书馆。"
        val document = store.textLibrary.save("Dictionary fixture", text)

        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withText("Мои тексты")).perform(scrollToLibraryControl(), click())
            onView(withText(document.title)).perform(click())
            onView(withText(text)).perform(tapCharacter(text.indexOf('书')))
            waitForText("túshūguǎn")
            onView(withText("图书馆")).check(matches(isDisplayed()))
            onView(withText("Викисловарь · Русский · CC BY-SA 4.0")).perform(scrollToLibraryControl()).check(matches(isDisplayed()))
            onView(withText("библиотека")).perform(scrollToLibraryControl()).check(matches(isDisplayed()))
            onView(withContentDescription("Порядок черт · 图书馆")).perform(scrollToLibraryControl(), click())
            waitForSearch(onView(withContentDescription("Закрыть порядок черт"))).perform(click())
            val lookupSheet = withDecorView(hasDescendant(withText("Изменить границы")))
            waitForSearch(onView(withText("túshūguǎn")).inRoot(lookupSheet))
                .perform(scrollToLibraryControl()).check(matches(isDisplayed()))
            onView(withText("Изменить границы")).inRoot(lookupSheet).perform(scrollToLibraryControl(), click())
            onView(withContentDescription("Конец вправо")).perform(click())
            onView(withText("Найти слово")).perform(click())
            waitForText("图书馆。")
            waitForText("Совпадений нет.")
            pressBack()

            onView(withText(text)).perform(tapCharacter(text.indexOf('馆')))
            waitForText("túshūguǎn")
            onView(withText("Добавить в набор")).perform(scrollToLibraryControl(), click())
            onView(withText("túshūguǎn · library")).perform(click())
            onView(withText("Reader target")).perform(click())
            onView(withHint("Иероглифы")).check(matches(withText("图书馆")))
            onView(withHint("Пиньинь с диакритикой")).check(matches(withText("túshūguǎn")))
            onView(withHint("Переводы / синонимы · через ;")).check(matches(withText("library")))
            onView(withHint("Пример на китайском (необязательно)")).check(matches(withText(text)))
            onView(withHint("Похожие неверные знаки · через ;")).perform(scrollTo(), replaceText("大;小;水"))
            onView(withHint("Пиньинь примера")).perform(scrollTo(), replaceText("Wǒ jīntiān qù túshūguǎn."))
            onView(withHint("Перевод примера на русский")).perform(scrollTo(), replaceText("Сегодня я иду в библиотеку."), closeSoftKeyboard())
            onView(withText("Сохранить")).perform(click())
            waitForText(text)
            onView(withContentDescription("Действия с текстом")).perform(click())
            onView(withText("Сохранённые контексты")).perform(click())
            onView(withText("图书馆 — $text")).check(matches(isDisplayed()))
        }
        val saved = StudyStore(context)
        val word = saved.packWords(targetPack).single { it.hanzi == "图书馆" }
        assertEquals(listOf("library"), word.meanings)
        assertEquals(originalPack, saved.activePackId)
        assertEquals(listOf("图书馆 — $text"), saved.textLibrary.savedContexts(document))
        saved.editPack(targetPack)
        assertTrue(word.id in saved.selected)
    }

    @Test fun customCardCanBeCancelledAndARepeatedSaveOffersTheExistingCard() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ProfileStorage.open(context, "chinlearn_v1").edit().clear().commit()
        val store = StudyStore(context)
        store.route = "words"
        val before = store.syncSnapshot()
        val text = "𠮷。"
        val document = store.textLibrary.save("Custom fixture", text)
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withText("Мои тексты")).perform(scrollToLibraryControl(), click())
            onView(withText(document.title)).perform(click())
            onView(withText(text)).perform(tapCharacter(0))
            waitForText("Совпадений нет.")

            fun choosePack() = onView(withText(store.packName)).perform(click())
            fun fillExample() {
                onView(withHint("Похожие неверные знаки · через ;")).perform(scrollTo(), replaceText("大;小;水"))
                onView(withHint("Пиньинь примера")).perform(scrollTo(), replaceText("Jí."))
                onView(withHint("Перевод примера на русский")).perform(scrollTo(), replaceText("Удача."), closeSoftKeyboard())
            }
            onView(withText("Добавить в набор")).perform(scrollToLibraryControl(), click())
            choosePack()
            onView(withHint("Иероглифы")).check(matches(withText("𠮷")))
            onView(withText("Отмена")).perform(click())
            assertEquals(before, StudyStore(context).syncSnapshot())

            onView(withText("Добавить в набор")).perform(scrollToLibraryControl(), click())
            choosePack()
            onView(withHint("Пиньинь с диакритикой")).perform(replaceText("jí"))
            onView(withHint("Пиньинь с цифрами · ni3 hao3")).perform(replaceText("ji2"))
            onView(withHint("Переводы / синонимы · через ;")).perform(replaceText("удача"))
            fillExample()
            onView(withText("Сохранить")).perform(click())
            waitForText(text)

            onView(withText(text)).perform(tapCharacter(0))
            waitForText("Мои слова")
            onView(withText("Добавить в набор")).perform(scrollToLibraryControl(), click())
            onView(withText("jí · удача")).perform(click())
            choosePack()
            fillExample()
            onView(withText("Сохранить")).perform(click())
            onView(withText("Карточка уже есть в наборе")).check(matches(isDisplayed()))
            waitForSearchText("Сохранить контекст").perform(scrollToLibraryControl(), click())
            waitForText(text)
        }
        val saved = StudyStore(context)
        assertEquals(1, saved.words.count { it.hanzi == "𠮷" })
        assertEquals(listOf("𠮷 — 𠮷。"), saved.textLibrary.savedContexts(document))
    }

    private fun tapCharacter(offset: Int, long: Boolean = false) = androidx.test.espresso.action.GeneralClickAction(
        if (long) androidx.test.espresso.action.Tap.LONG else androidx.test.espresso.action.Tap.SINGLE,
        { view ->
            val text = view as android.widget.TextView
            val layout = text.layout
            val line = layout.getLineForOffset(offset)
            val location = IntArray(2).also { view.getLocationOnScreen(it) }
            val end = offset + Character.charCount(Character.codePointAt(text.text, offset))
            val x = (layout.getPrimaryHorizontal(offset) + layout.getPrimaryHorizontal(end)) / 2
            floatArrayOf(location[0] + text.totalPaddingLeft + x,
                location[1] + text.totalPaddingTop + (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f)
        }, androidx.test.espresso.action.Press.FINGER)

    private fun waitForText(text: String) {
        waitForSearchText(text).perform(scrollToLibraryControl()).check(matches(isDisplayed()))
    }
}
