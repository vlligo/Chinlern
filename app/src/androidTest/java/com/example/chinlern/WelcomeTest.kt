package com.example.chinlern

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Rect
import android.view.View
import android.widget.ScrollView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chinlern.data.ProfileStorage
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.containsString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

/** Reset the local profile only on the emulator, as enforced by SafeTestRunner. */
class WelcomeTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Before fun resetProfile() {
        assertTrue(ProfileStorage.open(context, "chinlearn_v1").edit().clear().commit())
    }

    private val scrollAboveNavigation = object : ViewAction {
        override fun getDescription() = "center the welcome control above the floating navigation bar"
        override fun getConstraints() = isDescendantOfA(isAssignableFrom(ScrollView::class.java))
        override fun perform(controller: UiController, view: View) {
            val scroll = generateSequence(view.parent) { it.parent }.filterIsInstance<ScrollView>().first()
            val bounds = Rect().also(view::getDrawingRect)
            scroll.offsetDescendantRectToMyCoords(view, bounds)
            scroll.scrollTo(0, bounds.centerY() - scroll.height / 2)
            controller.loopMainThreadUntilIdle()
        }
    }

    @Test fun freshLaunchExplainsTheAppAndOpensTheAudioSourcePicker() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withText(R.string.welcome_title)).check(matches(isDisplayed()))
            onView(withText(containsString("тренируйте произношение и письмо"))).check(matches(isDisplayed()))
            onView(withText(allOf(containsString("«Настройки» → «Аудирование»"),
                containsString("установите отдельно словарь Hanping Chinese Dictionary"))))
                .check(matches(isDisplayed()))

            onView(withText(R.string.welcome_audio_settings)).perform(scrollAboveNavigation, click())
            onView(withText(R.string.audio_source_heading)).check(matches(isDisplayed()))
            onView(withText("Hanping (нужно установить)")).check(matches(isDisplayed()))
            scenario.onActivity {
                assertEquals("settings", it.store.route)
                assertEquals("system", it.store.audioProvider)
                assertFalse(it.store.onboardingDone)
            }
            pressBack()
            onView(withText(R.string.welcome_title)).perform(scrollAboveNavigation).check(matches(isDisplayed()))
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 26)
    fun hanpingButtonOpensTheSupportedDictionaryListing() {
        val launched = AtomicReference<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_VIEW) return null
                launched.set(intent)
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                onView(withText(R.string.welcome_hanping_install)).perform(scrollAboveNavigation, click())
                assertEquals("https://play.google.com/store/apps/details?id=com.embermitre.hanping.app.pro",
                    launched.get()?.dataString)
                scenario.onActivity { assertFalse(it.store.onboardingDone) }
            }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    @Test fun skippingPersistsAcrossRelaunchWithoutStartingAnExercise() {
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withText(R.string.welcome_skip)).perform(scrollAboveNavigation, click())
            onView(withText(R.string.welcome_title)).check(doesNotExist())
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withText(R.string.welcome_title)).check(doesNotExist())
            scenario.onActivity {
                assertTrue(it.store.onboardingDone)
                assertEquals("learn", it.store.route)
                assertFalse(it.store.shortSession)
                assertTrue(it.store.audioEnabled)
            }
        }
    }

    @Test fun startingWithoutListeningStillCompletesTheIntroduction() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withText("Пока без заданий на слух")).perform(scrollAboveNavigation, click())
            scenario.onActivity {
                assertTrue(it.store.onboardingDone)
                assertFalse(it.store.audioEnabled)
                assertTrue(it.store.shortSession)
                assertEquals("quiz", it.store.route)
            }
        }
    }
}
