package com.example.chinlern

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.ScrollView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.hamcrest.Matchers.startsWith
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Destructive fixtures: emulator or a separate test application only. */
@RunWith(AndroidJUnit4::class)
class ExtraStudyTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    @Before fun reset() { com.example.chinlern.data.ProfileStorage.open(context, "chinlearn_v1").edit().clear().commit() }

    @Test fun familiarExtrasCoverWordsAcrossReloadsAndMoreSessions() {
        val now = System.currentTimeMillis()
        for (writing in listOf(false, true)) {
            var store = StudyStore(context, clock = { now })
            store.selectedStudyWords.forEach { store.introduce(it) }
            val focus = store.extraStudyTasks(false, writing)
            focus.forEach { store.studyEngine.state(it).apply { attempts = 1; due = now + Fsrs.DAY } }
            val expected = focus.map { it.wordId }.toSet()
            assertTrue(expected.size > 10)
            val seen = mutableSetOf<String>()
            assertTrue(store.beginExtraStudy(false, writing))
            repeat(expected.size) {
                if (store.sessionFinished) assertTrue(store.beginExtraStudy(false, writing))
                store.nextQuestion()
                val task = store.current!!
                assertTrue("Repeated ${task.wordId} after $seen", seen.add(task.wordId))
                store.recordAnswer(true)
                store = StudyStore(context, clock = { now })
            }
            assertEquals(expected, seen)
            store.endSession()
        }
    }

    @Test fun familiarExtrasRemainAvailableInBothModesAcrossReloads() {
        val now = System.currentTimeMillis()
        for (writing in listOf(false, true)) {
            var store = StudyStore(context, clock = { now })
            store.selectedStudyWords.forEach { store.introduce(it) }
            val focus = store.extraStudyTasks(newWords = false, writing = writing)
            focus.forEach { store.studyEngine.state(it).apply { attempts = 3; due = now + Fsrs.DAY } }
            repeat(2) {
                assertTrue(store.beginExtraStudy(newWords = false, writing = writing))
                val before = focus.associateWith { store.studyEngine.peek(it).copy() }
                store.nextQuestion()
                assertNotNull(store.current)
                assertEquals(writing, store.current!!.skill == Skill.WRITING)
                assertEquals(before, focus.associateWith { store.studyEngine.peek(it).copy() })
                store.recordAnswer(true)
                store = StudyStore(context, clock = { now })
                assertFalse(store.sessionUsesSchedule)
                assertEquals(1, store.sessionCount)
                store.nextQuestion()
                assertNotNull(store.current)
                store.endSession()
            }
        }
    }

    @Test fun newExtrasRespectNormalSiblingSpacingAcrossReloads() {
        val now = System.currentTimeMillis()
        var store = StudyStore(context, clock = { now })
        store.dailyNewWords = 0
        val selectedCount = store.selectedStudyWords.size
        assertTrue(store.beginExtraStudy(newWords = true))
        val ids = store.tasks().map { it.wordId }.toSet()
        assertEquals(5, ids.size)
        assertEquals(selectedCount, store.selectedStudyWords.size)
        val asked = mutableSetOf<String>()
        repeat(5) {
            store.nextQuestion()
            val task = store.current!!
            store.introduce(store.studyWords.first { it.id == task.wordId })
            assertTrue(asked.add(task.wordId))
            store.recordAnswer(true)
            store = StudyStore(context, clock = { now })
        }
        assertEquals(ids, asked)
        assertNull(store.studyEngine.next(store.tasks(), now = now))
        store.nextQuestion()
        assertNull(store.current)
        assertTrue(store.sessionFinished)
        assertEquals(5, store.sessionCount)
        assertEquals(0, store.dailyNewWords)
    }

    @Test fun newWordsSkipDueReviewsAndCountEquivalentCardsAcrossPacksOnce() {
        var now = System.currentTimeMillis()
        var store = StudyStore(context, clock = { now })
        store.dailyNewWords = 0
        val originalPack = store.activePackId
        val (first, second, fresh) = store.selectedStudyWords
        store.introduce(first)
        store.introduce(second)
        store.engine.state(Task(first.id, Skill.WRITING)).apply { attempts = 1; due = now }
        store.engine.state(Task(second.id, Skill.WRITING)).apply { attempts = 1; due = now + 1_000 }
        store.selected.retainAll(setOf(first.id, second.id, fresh.id))
        store.importPack("Equivalent cards", listOf(
            first.copy(id = "familiar-copy", meanings = first.meanings + "водичка"),
            fresh.copy(id = "fresh-copy", meanings = fresh.meanings + "другое толкование")
        ))
        store.choosePracticePacks(setOf(originalPack, store.activePackId))
        val options = store.extraStudyOptions(writing = true)
        assertTrue(options.hasDue)
        val chosen = options.fresh.single()
        assertEquals(fresh.hanzi, store.studyWords.single { it.id == chosen.wordId }.hanzi)
        assertTrue(store.beginExtraStudy(newWords = true, writing = true))
        store.nextQuestion()
        assertEquals(chosen, store.current)
        store.recordAnswer(true)

        now += 1_000
        store = StudyStore(context, clock = { now })
        store.nextQuestion()
        assertNull(store.current)
        assertTrue(store.sessionFinished)
        assertEquals(0, store.dailyNewWords)
        store.leaveSession()
        assertTrue(store.extraStudyTasks(newWords = true, writing = true).isEmpty())
        val reviewForms = store.studyEngine.dueSchedule(store.tasks()).filterValues { it <= now }.keys
            .map { task -> store.studyWords.single { it.id == task.wordId }.hanzi }.toSet()
        assertEquals(setOf(first.hanzi, second.hanzi), reviewForms)
    }

    @Test fun familiarPracticeRepeatsAnEarlierMistakeWhenItsPlanReviewBecomesDue() {
        var now = System.currentTimeMillis()
        val store = StudyStore(context, clock = { now })
        store.introduce(store.selectedStudyWords.first())
        val task = store.extraStudyTasks(newWords = false, writing = true).single()
        store.studyEngine.state(task).apply { attempts = 3; due = now + Fsrs.DAY }
        assertTrue(store.beginExtraStudy(newWords = false, writing = true))
        store.nextQuestion()
        assertEquals(task, store.current)
        store.recordAnswer(false)
        now = store.studyEngine.peek(task).due
        store.nextQuestion()
        assertEquals(task, store.current)
    }

    @Test fun refreshedExtraSessionKeepsNormalScheduling() {
        var now = System.currentTimeMillis()
        var store = StudyStore(context, clock = { now })
        store.beginExtraStudy(newWords = true)
        store.nextQuestion(); store.introduce(store.studyWords.first { it.id == store.current!!.wordId })
        val failed = store.current!!
        store.recordAnswer(false)
        now += 4 * 60 * 60 * 1000L
        store = StudyStore(context, clock = { now })
        assertTrue(store.sessionUsesSchedule)
        assertEquals(failed, store.studyEngine.next(store.tasks(), now = now))
        store.nextQuestion()
        assertEquals(failed, store.current)
    }

    @Test fun olderBalancedSessionsResumeWithNormalScheduling() {
        val now = System.currentTimeMillis()
        var store = StudyStore(context, clock = { now })
        store.beginExtraStudy(newWords = true)
        store.session.remove("scheduled")
        store.session.put("balanced", true)
        store.tasks().forEach { store.studyEngine.state(it).due = now + Fsrs.DAY }
        store.save()
        store = StudyStore(context, clock = { now })
        store.nextQuestion()
        assertNull(store.current)
        assertTrue(store.sessionFinished)
    }

    private fun scrollToPracticeControl() = object : ViewAction {
        override fun getDescription() = "scroll above the floating navigation dock"
        override fun getConstraints() = scrollTo().constraints
        override fun perform(uiController: UiController, view: View) {
            scrollTo().perform(uiController, view)
            var ancestor = view.parent
            while (ancestor is View && ancestor !is ScrollView) ancestor = ancestor.parent
            val scroll = ancestor as? ScrollView ?: return
            val location = IntArray(2); view.getLocationOnScreen(location)
            val viewport = IntArray(2); scroll.getLocationOnScreen(viewport)
            val bottom = viewport[1] + scroll.height - scroll.paddingBottom
            if (location[1] + view.height > bottom) scroll.scrollBy(0, location[1] + view.height - bottom)
            uiController.loopMainThreadUntilIdle()
        }
    }

    private fun screenshot(activity: MainActivity, name: String) {
        val view = activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        java.io.File(activity.cacheDir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun extraWordsBypassZeroBudgetAndPersistWithoutChangingDailyPace() {
        var store = StudyStore(context)
        store.dailyNewWords = 0
        assertTrue(store.tasks().isEmpty())
        val focus = store.extraStudyTasks(newWords = true)
        val ids = focus.map { it.wordId }.toSet()
        assertEquals(5, ids.size)
        store.beginExtraStudy(newWords = true)
        store.nextQuestion()
        assertNotNull(store.current)
        val word = store.studyWords.first { it.id == store.current!!.wordId }
        assertTrue(store.needsPreview(word))
        store.introduce(word)
        store.recordAnswer(true)
        val task = store.current!!
        val saved = store.studyEngine.peek(task).copy()
        store = StudyStore(context)
        assertEquals(0, store.dailyNewWords)
        assertFalse(store.needsPreview(store.studyWords.first { it.id == word.id }))
        assertEquals(saved, store.studyEngine.peek(task))
        assertEquals(ids, store.tasks().map { it.wordId }.toSet())
        store.leaveSession()
        val next = store.extraStudyTasks(newWords = true).map { it.wordId }.toSet()
        assertFalse(word.id in next)
        assertEquals(5, next.size)
    }

    @Test fun familiarExtrasAllowEarlyReviewsWithoutResettingMemory() {
        val now = System.currentTimeMillis()
        val store = StudyStore(context, clock = { now })
        store.dailyNewWords = 0
        store.introduce(store.studyWords.first())
        val focus = store.extraStudyTasks(newWords = false)
        focus.forEach { store.studyEngine.state(it).apply { attempts = 3; mastered = true; due = now + Fsrs.DAY } }
        val before = focus.associateWith { store.studyEngine.peek(it).copy() }
        repeat(2) {
            assertTrue(store.beginExtraStudy(newWords = false))
            store.nextQuestion()
            assertNotNull(store.current)
            assertFalse(store.sessionFinished)
            assertEquals(before, focus.associateWith { store.studyEngine.peek(it).copy() })
        }
    }

    @Test fun oneSelectedWordCanRepeatAfterHardReviewAndWritingDrills() {
        val now = System.currentTimeMillis()
        var store = StudyStore(context, clock = { now })
        val word = store.words.first()
        store.selected.retainAll(setOf(word.id))
        store.introduce(word)
        val task = Task(word.id, Skill.WRITING)
        store.beginSession(focus = listOf(task), packReview = true)
        repeat(3) {
            store.nextQuestion()
            assertEquals(task, store.current)
            store.recordAnswer(true)
            store.nextQuestion()
            assertTrue(store.sessionFinished)
            store = StudyStore(context, clock = { now })
            assertTrue(store.beginExtraStudy(newWords = false, writing = true))
            assertFalse(store.packReview)
        }
        assertEquals(3, store.engine.peek(task).attempts)
    }

    @Test fun extraWordsRespectSelectionWritingAndExhaustion() {
        val store = StudyStore(context)
        val word = store.studyWords.last()
        store.selected.clear(); store.selected.add(word.id)
        val focus = store.extraStudyTasks(newWords = true, writing = true)
        assertEquals(listOf(Task(word.id, Skill.WRITING)), focus)
        store.introduce(word)
        assertTrue(store.extraStudyTasks(newWords = true).isEmpty())
        assertEquals(focus, store.extraStudyTasks(newWords = false, writing = true))
        store.selected.clear()
        assertTrue(store.extraStudyTasks(newWords = false).isEmpty())
    }

    @Test fun mixedPackIntroductionsAreSharedAfterReload() {
        var store = StudyStore(context)
        store.dailyNewWords = 0
        val firstPack = store.activePackId
        val firstWord = store.words.first()
        store.selected.clear(); store.selected.add(firstWord.id)
        store.importPack("Extra study", listOf(firstWord))
        store.choosePracticePacks(setOf(firstPack, store.activePackId))
        val focus = store.extraStudyTasks(newWords = true, writing = true)
        assertEquals(1, focus.size)
        store.beginExtraStudy(newWords = true, writing = true)
        store.nextQuestion()
        val word = store.studyWords.first { it.id == store.current!!.wordId }
        store.introduce(word); store.recordAnswer(true)
        store = StudyStore(context)
        assertTrue(store.extraStudyTasks(newWords = true, writing = true).isEmpty())
        assertEquals(1, store.extraStudyTasks(newWords = false, writing = true).size)
        assertEquals(1, store.studyEngine.peek(store.current!!).attempts)
        store.endSession()
        assertFalse(store.beginExtraStudy(newWords = true, writing = true))
        store.choosePracticePacks(setOf(firstPack))
        assertFalse(store.needsPreview(store.studyWords.single()))
    }

    @Test fun learnMoreFromDashboardPreviewAndResults() {
        val store = StudyStore(context)
        store.dailyNewWords = 0; store.onboardingDone = true; store.route = "learn"; store.save()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withText("Хочу заниматься ещё")).check(doesNotExist())
            onView(withText("Учить ещё: 5 новых слов")).perform(scrollToPracticeControl())
            scenario.onActivity { screenshot(it, "extra-study-dashboard.png") }
            onView(withText("Учить ещё: 5 новых слов")).perform(click())
            onView(withText("Новое слово")).check(matches(isDisplayed()))
            scenario.onActivity { screenshot(it, "extra-study-preview.png") }
            onView(withText("Запомнил — к вопросам")).perform(click())
            val introducedWordId = StudyStore(context).current!!.wordId
            onView(withText("Завершить занятие")).perform(scrollToPracticeControl(), click())
            onView(withText("Занятие завершено")).check(matches(isDisplayed()))
            scenario.onActivity { screenshot(it, "extra-study-results.png") }
            onView(withText("Учить ещё: 5 новых слов")).perform(scrollToPracticeControl(), click())
            onView(withText("Новое слово")).check(matches(isDisplayed()))
            val reopened = StudyStore(context)
            assertNotEquals(introducedWordId, reopened.current?.wordId)
            assertEquals(0, reopened.dailyNewWords)
        }
    }

    @Test fun dashboardHidesNewWordsWhenAllSelectedWordsWereIntroduced() {
        val store = StudyStore(context)
        store.onboardingDone = true
        store.selectedStudyWords.forEach(store::introduce)
        store.save()
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withText("Учить новые слова")).check(doesNotExist())
            onView(withText(startsWith("Учить ещё:"))).check(doesNotExist())
            onView(withText("Практиковать знакомые слова")).check(doesNotExist())
        }
    }

    @Test fun exhaustedDailyQueueStillOffersNewWords() {
        val store = StudyStore(context)
        store.dailyNewWords = 0; store.onboardingDone = true; store.route = "quiz"; store.save()
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withText("Учить ещё: 5 новых слов")).perform(scrollToPracticeControl(), click())
            onView(withText("Новое слово")).check(matches(isDisplayed()))
        }
    }

    @Test fun continueAfterExhaustedScheduledSessionStartsAnswerablePractice() {
        val store = StudyStore(context)
        store.onboardingDone = true
        store.selectedStudyWords.forEach(store::introduce)
        store.tasks().forEach { store.studyEngine.state(it).apply { attempts = 1; due = Long.MAX_VALUE } }
        store.beginSession()
        store.route = "quiz"
        store.nextQuestion()
        assertTrue(store.sessionFinished)
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withText("Ещё 10 вопросов")).perform(scrollToPracticeControl(), click())
            val reopened = StudyStore(context)
            assertNotNull(reopened.current)
            assertFalse(reopened.sessionFinished)
        }
    }

    @Test fun noDueReviewsStillAllowExtraPracticeAndContinuation() {
        val store = StudyStore(context)
        store.dailyNewWords = 0; store.onboardingDone = true
        store.studyWords.forEach { store.introduce(it) }
        val future = System.currentTimeMillis() + 86_400_000L
        store.tasks().forEach { store.studyEngine.state(it).apply { attempts = 1; due = future } }
        store.route = "quiz"; store.save()
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withText("Сейчас повторений нет")).check(matches(isDisplayed()))
            onView(withText("Практиковать знакомые слова")).perform(scrollToPracticeControl(), click())
            assertNotNull(StudyStore(context).current)
            onView(withText("Завершить занятие")).perform(scrollToPracticeControl(), click())
            onView(withText("Ещё 10 вопросов")).perform(scrollToPracticeControl(), click())
            assertNotNull(StudyStore(context).current)
            assertFalse(StudyStore(context).sessionUsesSchedule)
        }
    }
}
