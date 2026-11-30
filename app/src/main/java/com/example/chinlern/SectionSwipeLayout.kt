package com.example.chinlern

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.EditText
import android.widget.SeekBar
import androidx.viewpager.widget.ViewPager

/** A native pager keeps both live pages laid out throughout dragging and settling. */
internal class SectionSwipeLayout(context: Context) : ViewPager(context) {
    var pagingEnabled = true
    var preparePageForDrag: ((Int) -> Unit)? = null
    var touchInProgress = false
        private set
    var lastMotionAt = 0L
        private set
    private val scrollObserver = ViewTreeObserver.OnScrollChangedListener {
        lastMotionAt = SystemClock.uptimeMillis()
    }
    private var blocked = false
    private var captured = false
    private var preparedPosition = -1

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnScrollChangedListener(scrollObserver)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnScrollChangedListener(scrollObserver)
        touchInProgress = false
        super.onDetachedFromWindow()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        lastMotionAt = SystemClock.uptimeMillis()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> touchInProgress = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touchInProgress = false
        }
        return super.dispatchTouchEvent(event).also {
            if (!it && event.actionMasked == MotionEvent.ACTION_DOWN) touchInProgress = false
        }
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            blocked = !pagingEnabled || horizontalControlAt(this, event.x, event.y)
            captured = false
            preparedPosition = -1
        }
        // Leave held touches to text selection and library drag-and-drop.
        if (!captured && event.actionMasked == MotionEvent.ACTION_MOVE &&
            event.eventTime - event.downTime >= ViewConfiguration.getLongPressTimeout()) blocked = true
        if (blocked || !pagingEnabled) return false
        return super.onInterceptTouchEvent(event).also {
            if (it) {
                captured = true
                prepareDraggedPage(event)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (blocked || !pagingEnabled) return false
        val handled = super.onTouchEvent(event)
        if (handled) prepareDraggedPage(event)
        return handled
    }

    private fun prepareDraggedPage(event: MotionEvent) {
        if (event.actionMasked != MotionEvent.ACTION_MOVE || width == 0) return
        // Use the pager's actual displacement after touch slop and child interception.
        val offset = scrollX - currentItem * width
        if (offset == 0) return
        val position = currentItem + if (offset > 0) 1 else -1
        if (position == preparedPosition) return
        preparedPosition = position
        preparePageForDrag?.invoke(position)
    }

    private fun horizontalControlAt(view: View, x: Float, y: Float): Boolean {
        if (view !== this && (view is EditText || view is SeekBar ||
                view.canScrollHorizontally(-1) || view.canScrollHorizontally(1))) return true
        if (view is ViewGroup) for (index in view.childCount - 1 downTo 0) {
            val child = view.getChildAt(index)
            val childX = x + view.scrollX - child.left - child.translationX
            val childY = y + view.scrollY - child.top - child.translationY
            if (child.visibility == View.VISIBLE && childX >= 0 && childY >= 0 &&
                childX < child.width && childY < child.height && horizontalControlAt(child, childX, childY)) return true
        }
        return false
    }
}
