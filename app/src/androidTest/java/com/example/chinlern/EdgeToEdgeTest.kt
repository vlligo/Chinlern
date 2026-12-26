package com.example.chinlern

import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.ViewInteraction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isCompletelyDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withHint
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chinlern.data.ProfileStorage
import org.junit.Assert.assertTrue
import org.junit.Test

/** Run on a disposable phone-sized emulator in gesture and three-button modes. */
class EdgeToEdgeTest {
    @Test fun wordEditorKeepsSaveAboveTheKeyboard() = onWordsPage {
        onView(withText("＋ Слово")).perform(scrollToLibraryControl(), click())
        val input = waitForSearch(onView(withHint("Иероглифы")).inFocusedWindow()).perform(click())
        input.checkAboveKeyboard()
        onView(withText("Сохранить")).inFocusedWindow().checkAboveKeyboard()
    }

    @Test fun textEditorKeepsSaveAboveTheKeyboard() = onWordsPage {
        onView(withText("Мои тексты")).perform(scrollToLibraryControl(), click())
        onView(withText("Добавить текст")).check(matches(isCompletelyDisplayed())).perform(click())
        val input = waitForSearch(onView(withHint("Название текста")).inFocusedWindow()).perform(click())
        input.checkAboveKeyboard()
        onView(withText("Сохранить")).inFocusedWindow().checkAboveKeyboard()
    }

    @Test fun dictionarySearchAndCloseStayAboveTheKeyboard() = onWordsPage {
        filterLibraryCards("shui3")
        openLibraryResult("水")
        waitForSearchText("Карточка · Мои слова").perform(scrollToLibraryControl(), click())
        onView(withText("Найти слово из примера")).perform(scrollToLibraryControl(), click())
        val input = onView(withHint("Слово или перевод")).perform(click())
        input.checkAboveKeyboard()
        onView(withContentDescription("Назад")).inFocusedWindow().checkAboveKeyboard()
    }

    @Test fun accountDialogKeepsSignInAboveTheKeyboard() = onPage("settings") {
        onView(withText("Войти / создать аккаунт")).perform(scrollToLibraryControl(), object : ViewAction {
            override fun getDescription() = "open the account dialog"
            override fun getConstraints() = isDisplayed()
            override fun perform(controller: UiController, view: View) {
                assertTrue(view.performClick())
                controller.loopMainThreadUntilIdle()
            }
        })
        val input = waitForSearch(onView(withHint("Электронная почта")).inFocusedWindow()).perform(click())
        input.checkAboveKeyboard()
        onView(withText("Войти")).inFocusedWindow().checkAboveKeyboard()
    }

    private fun onWordsPage(test: () -> Unit) = onPage("words", test)

    private fun onPage(route: String, test: () -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ProfileStorage.open(context, "chinlearn_v1").edit().clear().commit()
        StudyStore(context).apply { this.route = route; onboardingDone = true; save() }
        ActivityScenario.launch(MainActivity::class.java).use { test() }
    }

    private fun ViewInteraction.checkAboveKeyboard() {
        perform(waitForKeyboardLayout)
        check(matches(isCompletelyDisplayed()))
        check { view, failure ->
            failure?.let { throw it }
            assertTrue("This check requires the software keyboard", keyboardVisible(view))
            val frame = Rect().also(view::getWindowVisibleDisplayFrame)
            val position = IntArray(2).also(view::getLocationOnScreen)
            assertTrue("Control at ${position.toList()}, size ${view.width}×${view.height}, must fit in $frame", fitsVisibleFrame(view))
        }
    }

    private fun keyboardVisible(view: View) =
        ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true

    private fun fitsVisibleFrame(view: View): Boolean {
        val visibleFrame = Rect().also(view::getWindowVisibleDisplayFrame)
        val (x, y) = IntArray(2).also(view::getLocationOnScreen)
        return visibleFrame.contains(x, y, x + view.width, y + view.height)
    }

    private val waitForKeyboardLayout = object : ViewAction {
        override fun getDescription() = "wait for the software keyboard and dialog layout"
        override fun getConstraints() = isDisplayed()
        override fun perform(controller: UiController, view: View) {
            val deadline = SystemClock.uptimeMillis() + 3_000
            var visibleFrames = 0
            while (visibleFrames < 4 && SystemClock.uptimeMillis() < deadline) {
                controller.loopMainThreadForAtLeast(50)
                // Insets can report the keyboard before its layout animation finishes.
                visibleFrames = if (keyboardVisible(view) && fitsVisibleFrame(view)) visibleFrames + 1 else 0
            }
        }
    }
}
