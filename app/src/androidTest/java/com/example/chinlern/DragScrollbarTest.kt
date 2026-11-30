package com.example.chinlern

import android.app.Dialog
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ArrayAdapter
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.NestedScrollView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chinlern.WordCardUi.dp
import org.junit.Assert.*
import org.junit.Test
import org.hamcrest.Matchers.allOf

class DragScrollbarTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    private fun handle(root: View): View? {
        val views = ArrayList<View>()
        root.findViewsWithText(views, root.context.getString(R.string.scrollbar_accessibility_label),
            View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
        return views.singleOrNull { it.isShown }
    }

    private fun drag(handle: View, down: Boolean) {
        val host = handle.parent as View
        val x = handle.left + handle.width / 2f
        val edge = handle.context.dp(14).toFloat()
        val start = if (down) edge else handle.height - edge
        val end = if (down) handle.height.toFloat() else 0f
        val time = SystemClock.uptimeMillis()
        listOf(MotionEvent.ACTION_DOWN to start, MotionEvent.ACTION_MOVE to end, MotionEvent.ACTION_UP to end)
            .forEachIndexed { index, (action, y) ->
                val event = MotionEvent.obtain(time, time + 30L * index, action, x, y, 0)
                try {
                    assertTrue("The scrollbar must own the drag", host.dispatchTouchEvent(event))
                } finally {
                    event.recycle()
                }
            }
    }

    private fun await(scenario: ActivityScenario<MainActivity>, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 5_000
        do {
            instrumentation.waitForIdleSync()
            var met = false
            scenario.onActivity { met = condition() }
            if (met) return
            SystemClock.sleep(20)
        } while (SystemClock.uptimeMillis() < deadline)
        fail("The expected scrollbar layout or scroll position did not arrive")
    }

    @Test fun wordsScrollbarDragsTheVocabularyList() {
        val context = instrumentation.targetContext
        com.example.chinlern.data.ProfileStorage.open(context, "chinlearn_v1").edit().clear().commit()
        StudyStore(context).apply {
            val seed = words.first()
            words = MutableList(42) { index ->
                seed.copy(id = "scroll-$index", hanzi = "水$index", meanings = listOf("слово $index"))
            }
            onboardingDone = true
            route = "learn"
            save()
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(allOf(withText("Слова"), isDisplayed())).perform(click())
            lateinit var list: ListView
            lateinit var page: View
            scenario.onActivity { activity ->
                page = MainActivity::class.java.getDeclaredField("pageFrame").apply { isAccessible = true }
                    .get(activity) as View
                list = MainActivity::class.java.getDeclaredField("sectionList").apply { isAccessible = true }
                    .get(activity) as ListView
                val width = activity.resources.configuration.screenWidthDp
                when {
                    width < 600 -> assertEquals("Words must use one column on a phone", 43, list.count)
                    width >= 820 && activity.resources.configuration.fontScale <= 1.3f ->
                        assertEquals("Words must use two columns on a wide tablet", 22, list.count)
                }
            }
            await(scenario) {
                val pager = page.parent as SectionSwipeLayout
                pager.scrollX == pager.width * pager.currentItem && handle(page) != null && list.firstVisiblePosition == 0
            }
            var x = 0f
            var top = 0f
            var bottom = 0f
            scenario.onActivity {
                val rail = checkNotNull(handle(page))
                val coordinates = IntArray(2)
                rail.getLocationOnScreen(coordinates)
                x = coordinates[0] + rail.width - rail.context.dp(24).toFloat()
                top = (coordinates[1] + list.paddingTop + rail.context.dp(14)).toFloat()
                val dockClearance = list.paddingBottom - rail.context.dp(24)
                bottom = coordinates[1] + rail.height - dockClearance - rail.context.dp(8).toFloat()
            }
            dragOnScreen(
                x, top, bottom, inward = context.dp(30).toFloat(),
                afterDown = {
                    scenario.onActivity {
                        assertTrue("The Words thumb must capture the drag", checkNotNull(handle(page)).isPressed)
                    }
                },
                beforeRelease = { await(scenario) { list.firstVisiblePosition > 0 } }
            )
            await(scenario) { list.lastVisiblePosition == list.count - 1 && !list.canScrollList(1) }
            dragOnScreen(x + context.dp(15), bottom, top - context.dp(24), inward = context.dp(30).toFloat())
            await(scenario) { list.firstVisiblePosition == 0 && !list.canScrollList(-1) }
        }
    }

    private fun dragOnScreen(
        x: Float,
        startY: Float,
        endY: Float,
        inward: Float = 0f,
        afterDown: () -> Unit = {},
        beforeRelease: () -> Unit = {}
    ) {
        val time = SystemClock.uptimeMillis()
        fun send(action: Int, y: Float, x: Float) {
            val event = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try {
                instrumentation.sendPointerSync(event)
            } finally {
                event.recycle()
            }
        }
        send(MotionEvent.ACTION_DOWN, startY, x)
        afterDown()
        if (inward != 0f) send(MotionEvent.ACTION_MOVE, startY, x - inward)
        for (step in 1..8) send(MotionEvent.ACTION_MOVE, startY + (endY - startY) * step / 8, x - inward)
        beforeRelease()
        send(MotionEvent.ACTION_UP, endY, x - inward)
    }

    @Test fun scrollViewDragReachesBothEndsAndHidesWhenContentFits() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var dialog: Dialog
            lateinit var scroll: ScrollView
            lateinit var content: View
            lateinit var frame: View
            scenario.onActivity { activity ->
                content = View(activity).apply { minimumHeight = activity.dp(3000) }
                scroll = ScrollView(activity).apply {
                    addView(content, ViewGroup.LayoutParams(-1, -2))
                }
                frame = scroll.withDragScrollbar()
                dialog = Dialog(activity).apply {
                    setContentView(frame)
                    show()
                    window!!.setLayout(activity.dp(300), activity.dp(360))
                }
            }
            await(scenario) { handle(frame) != null }
            scenario.onActivity { drag(checkNotNull(handle(frame)), down = true) }
            await(scenario) { !scroll.canScrollVertically(1) }
            scenario.onActivity {
                assertTrue(scroll.scrollY > 0)
                drag(checkNotNull(handle(frame)), down = false)
            }
            await(scenario) { scroll.scrollY == 0 }
            scenario.onActivity {
                content.minimumHeight = dialog.context.dp(120)
            }
            await(scenario) { handle(frame) == null }
            scenario.onActivity { dialog.dismiss() }
        }
    }

    @Test fun builtInDialogListKeepsItsRowsClickableAndCanJumpToTheEnd() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var dialog: AlertDialog
            lateinit var list: ListView
            lateinit var root: View
            var selected = -1
            scenario.onActivity { activity ->
                val items = Array(120) { "Строка ${it + 1}" }
                dialog = ScrollableDialogBuilder(activity).setTitle("Длинный список")
                    .setItems(items) { _, index -> selected = index }.show()
                list = dialog.listView
                root = dialog.window!!.decorView
            }
            await(scenario) { handle(root) != null }
            scenario.onActivity { drag(checkNotNull(handle(root)), down = true) }
            await(scenario) { list.lastVisiblePosition == 119 && !list.canScrollVertically(1) }
            scenario.onActivity {
                drag(checkNotNull(handle(root)), down = false)
            }
            await(scenario) { list.firstVisiblePosition == 0 && !list.canScrollVertically(-1) }
            scenario.onActivity {
                val args = Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, 1f) }
                assertTrue(checkNotNull(handle(root)).performAccessibilityAction(
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id, args))
            }
            await(scenario) { list.lastVisiblePosition == 119 && !list.canScrollVertically(1) }
            scenario.onActivity {
                assertTrue(list.performItemClick(list.getChildAt(list.childCount - 1), 119, list.getItemIdAtPosition(119)))
                assertEquals(119, selected)
            }
        }
    }

    @Test fun listCanReachTheBottomOfAnOffscreenTallFooter() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var dialog: Dialog
            lateinit var list: ListView
            lateinit var frame: View
            scenario.onActivity { activity ->
                list = ListView(activity).apply {
                    addFooterView(View(activity).apply { minimumHeight = activity.dp(1500) }, null, false)
                    adapter = ArrayAdapter(activity, android.R.layout.simple_list_item_1,
                        (1..30).map { "Строка $it" })
                }
                frame = list.withDragScrollbar()
                dialog = Dialog(activity).apply {
                    setContentView(frame)
                    show()
                    window!!.setLayout(activity.dp(300), activity.dp(360))
                }
            }
            await(scenario) { handle(frame) != null && list.childCount > 0 }
            var x = 0f
            var y = 0f
            var bottom = 0f
            scenario.onActivity {
                val thumb = checkNotNull(handle(frame))
                val location = IntArray(2)
                thumb.getLocationOnScreen(location)
                x = location[0] + thumb.width / 2f
                y = location[1] + thumb.context.dp(14).toFloat()
                bottom = (location[1] + thumb.height).toFloat()
            }
            // Inject a touchscreen gesture at the window so ListView enters touch mode naturally.
            val time = SystemClock.uptimeMillis()
            for ((action, position) in listOf(MotionEvent.ACTION_DOWN to y, MotionEvent.ACTION_MOVE to bottom,
                MotionEvent.ACTION_UP to bottom)) {
                val event = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, x, position, 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                try {
                    instrumentation.sendPointerSync(event)
                } finally {
                    event.recycle()
                }
            }
            await(scenario) { list.lastVisiblePosition == 30 && !list.canScrollList(1) }
            scenario.onActivity { dialog.dismiss() }
        }
    }

    @Test fun messageDialogHasADraggableScrollbar() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var dialog: AlertDialog
            lateinit var root: View
            lateinit var scroll: NestedScrollView
            scenario.onActivity { activity ->
                dialog = ScrollableDialogBuilder(activity).setTitle("Длинное сообщение")
                    .setMessage((1..200).joinToString("\n") { "Строка $it" })
                    .setPositiveButton("Закрыть", null).show()
                root = dialog.window!!.decorView
                scroll = checkNotNull(dialog.findViewById(androidx.appcompat.R.id.scrollView))
                assertNotNull(dialog.findViewById<TextView>(android.R.id.message))
            }
            await(scenario) { handle(root) != null }
            scenario.onActivity { drag(checkNotNull(handle(root)), down = true) }
            await(scenario) { scroll.scrollY > 0 && !scroll.canScrollVertically(1) }
            scenario.onActivity { dialog.dismiss() }
        }
    }
}
