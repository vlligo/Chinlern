package com.example.chinlern

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.accessibility.AccessibilityNodeInfo
import android.webkit.WebView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.SeekBar
import androidx.core.view.doOnNextLayout
import androidx.core.view.isEmpty
import androidx.core.widget.NestedScrollView
import androidx.core.widget.doAfterTextChanged
import com.example.chinlern.WordCardUi.dp
import kotlin.math.roundToInt

private const val DEFAULT_SCROLLBAR_TOUCH_WIDTH_DP = 18

internal fun View.withDragScrollbar(
    target: View = this,
    bottomInset: () -> Int = { 0 },
    topInset: () -> Int = { 0 },
    touchWidthDp: Int = DEFAULT_SCROLLBAR_TOUCH_WIDTH_DP
): View = DragScrollbar(this, target, bottomInset, topInset, touchWidthDp)

internal class ScrollbarListView(context: Context) : ListView(context) {
    private var seekPosted = false
    private var requestedPosition = 0
    private var requestedTop = 0
    private val applyScrollbarPosition = Runnable {
        seekPosted = false
        setSelectionFromTop(requestedPosition, requestedTop)
        // The Words pane can remeasure without applying the pending ListView selection.
        // Lay out the visible rows here so the thumb and list move in the same frame.
        layoutChildren()
    }

    fun seekFromScrollbar(position: Int, top: Int) {
        requestedPosition = position
        requestedTop = top
        if (seekPosted) return
        seekPosted = true
        postOnAnimation(applyScrollbarPosition)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(applyScrollbarPosition)
        seekPosted = false
        super.onDetachedFromWindow()
    }
}

internal class ScrollbarWebView(context: Context) : WebView(context) {
    val verticalContentSize get() = computeVerticalScrollRange()
    val verticalViewportSize get() = computeVerticalScrollExtent()
    var onContentHeightChanged: (() -> Unit)? = null
    private var drawnContentHeight = 0

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val contentHeight = verticalContentSize
        if (contentHeight != drawnContentHeight) {
            drawnContentHeight = contentHeight
            onContentHeightChanged?.invoke()
        }
    }
}

// Created around a live view in code. The rail stays on the physical right edge.
@SuppressLint("ViewConstructor", "RtlHardcoded")
private class DragScrollbar(
    content: View,
    private val target: View,
    private val bottomInset: () -> Int,
    private val topInset: () -> Int,
    touchWidthDp: Int
) : FrameLayout(content.context) {
    private val thumb = Thumb()
    private val scrollObserver = ViewTreeObserver.OnScrollChangedListener(::refresh)
    private val layoutObserver = ViewTreeObserver.OnGlobalLayoutListener(::refresh)
    private val targetBounds = Rect()
    private val railWidth = context.dp(touchWidthDp)
    private val gap = context.dp(4)
    private val minimumThumb = context.dp(48)
    private var range = 0f
    private var extent = 0f
    private var offset = 0f
    private var seekVersion = 0

    init {
        target.isVerticalScrollBarEnabled = false
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(thumb, LayoutParams(railWidth, 0, Gravity.RIGHT or Gravity.TOP))
        if (target is EditText) target.doAfterTextChanged { postOnAnimation(::refresh) }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnScrollChangedListener(scrollObserver)
        viewTreeObserver.addOnGlobalLayoutListener(layoutObserver)
        if (target is ScrollbarWebView) target.onContentHeightChanged = { postOnAnimation(::refresh) }
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnScrollChangedListener(scrollObserver)
        viewTreeObserver.removeOnGlobalLayoutListener(layoutObserver)
        if (target is ScrollbarWebView) target.onContentHeightChanged = null
        thumb.finishDrag()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        // The rail overlays its viewport and contributes no height to wrap-content dialogs.
        thumb.measure(MeasureSpec.makeMeasureSpec(railWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        refresh()
    }

    private fun refresh() {
        if (!target.isShown) return
        if (target is ListView) readListPosition(target)
        else readPixelPosition()
        val maximum = range - extent
        if (extent <= 0f || maximum <= 0f) {
            thumb.visibility = INVISIBLE
            return
        }
        targetBounds.set(target.scrollX, target.scrollY, target.scrollX + target.width, target.scrollY + target.height)
        offsetDescendantRectToMyCoords(target, targetBounds)
        val top = (targetBounds.top + topInset() + gap).coerceAtLeast(0)
        val bottom = (targetBounds.bottom - bottomInset() - gap).coerceAtMost(height)
        if (bottom - top < 2) {
            thumb.visibility = INVISIBLE
            return
        }
        thumb.visibility = VISIBLE
        thumb.update(top.toFloat(), bottom.toFloat(), extent / range, (offset / maximum).coerceIn(0f, 1f))
    }

    private fun readPixelPosition() {
        offset = target.scrollY.toFloat()
        when (target) {
            is ScrollView, is NestedScrollView -> {
                val child = (target as ViewGroup).getChildAt(0)
                val margins = child?.layoutParams as? MarginLayoutParams
                extent = (target.height - target.paddingTop - target.paddingBottom).toFloat()
                range = (child?.height ?: 0).toFloat() + (margins?.topMargin ?: 0) + (margins?.bottomMargin ?: 0)
            }
            is EditText -> {
                extent = (target.height - target.totalPaddingTop - target.totalPaddingBottom).toFloat()
                range = (target.layout?.height ?: 0).toFloat()
            }
            is ScrollbarWebView -> {
                extent = target.verticalViewportSize.toFloat()
                range = target.verticalContentSize.toFloat()
            }
        }
    }

    private fun readListPosition(list: ListView) {
        range = list.count.toFloat()
        extent = 0f
        offset = 0f
        if (list.isEmpty()) return
        val top = list.paddingTop
        val bottom = list.height - list.paddingBottom
        if (bottom <= top) return
        var first = 0
        var last = list.childCount - 1
        while (first < last && list.getChildAt(first).bottom <= top) first++
        while (last > first && list.getChildAt(last).top >= bottom) last--
        val start = list.getChildAt(first)
        val end = list.getChildAt(last)
        val hiddenStart = ((top - start.top).toFloat() / start.height.coerceAtLeast(1)).coerceIn(0f, 1f)
        val hiddenEnd = ((end.bottom - bottom).toFloat() / end.height.coerceAtLeast(1)).coerceIn(0f, 1f)
        extent = last - first + 1f - hiddenStart - hiddenEnd
        if (list.canScrollList(-1) || list.canScrollList(1)) {
            offset = list.firstVisiblePosition + first + hiddenStart
        } else extent = range
    }

    private fun seek(fraction: Float, visible: Float) {
        val version = ++seekVersion
        if (target is ListView) {
            val count = target.count
            if (count == 0) return
            if (fraction >= 1f) {
                val last = target.getChildAt(target.childCount - 1)
                val viewport = target.height - target.paddingTop - target.paddingBottom
                if (target.lastVisiblePosition == count - 1 && last != null) {
                    scrollListTo(target, count - 1, viewport - last.height)
                } else {
                    scrollListTo(target, count - 1, -target.height)
                    target.doOnNextLayout {
                        target.post {
                            if (seekVersion == version && target.lastVisiblePosition == target.count - 1 &&
                                target.canScrollList(1)) seek(1f, visible)
                        }
                    }
                }
                return
            }
            val row = fraction * (count - visible).coerceAtLeast(0f)
            val index = row.toInt().coerceAtMost(count - 1)
            val height = target.getChildAt(index - target.firstVisiblePosition)?.height
                ?: ((target.height - target.paddingTop - target.paddingBottom) / visible.coerceAtLeast(1f)).roundToInt()
            scrollListTo(target, index, -((row - index) * height).roundToInt())
        } else {
            target.scrollTo(target.scrollX, (fraction * (range - extent).coerceAtLeast(0f)).roundToInt())
        }
    }

    private fun scrollListTo(list: ListView, index: Int, top: Int) {
        if (!list.isInTouchMode && list.adapter?.isEnabled(index) == false) {
            list.smoothScrollToPositionFromTop(index, top, 1)
        } else if (list is ScrollbarListView) {
            list.seekFromScrollbar(index, top)
        } else {
            list.setSelectionFromTop(index, top)
        }
    }

    private inner class Thumb : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val mutedInk = context.getColor(R.color.chinlern_muted)
        private val barHalf = context.dp(3).toFloat()
        private val trackHalf = context.dp(1).toFloat()
        private val railCenterInset = context.dp(DEFAULT_SCROLLBAR_TOUCH_WIDTH_DP) / 2f
        private var trackTop = 0f
        private var trackBottom = 0f
        private var thumbHeight = 0f
        private var progress = 0f
        private var pointer = MotionEvent.INVALID_POINTER_ID
        private var grabOffset = 0f
        private var dragExtent = 0f

        init {
            visibility = INVISIBLE
            isFocusable = true
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            contentDescription = context.getString(R.string.scrollbar_accessibility_label)
        }

        fun update(top: Float, bottom: Float, proportion: Float, fraction: Float) {
            val maxSize = bottom - top - 1f
            val size = if (pointer == MotionEvent.INVALID_POINTER_ID)
                (proportion * (bottom - top)).coerceIn(minOf(minimumThumb.toFloat(), maxSize), maxSize)
                else thumbHeight.coerceAtMost(maxSize)
            val shown = if (pointer == MotionEvent.INVALID_POINTER_ID) fraction else progress
            if (top == trackTop && bottom == trackBottom && size == thumbHeight && shown == progress) return
            trackTop = top
            trackBottom = bottom
            thumbHeight = size
            progress = shown
            invalidate()
        }

        private val travel get() = trackBottom - trackTop - thumbHeight
        private val thumbTop get() = trackTop + progress * travel

        override fun onDraw(canvas: Canvas) {
            val center = width - railCenterInset
            paint.color = mutedInk
            paint.alpha = 28
            canvas.drawRoundRect(center - trackHalf, trackTop, center + trackHalf, trackBottom, trackHalf, trackHalf, paint)
            paint.alpha = if (isPressed || hasFocus()) 255 else 194
            canvas.drawRoundRect(center - barHalf, thumbTop, center + barHalf, thumbTop + thumbHeight, barHalf, barHalf, paint)
        }

        @SuppressLint("ClickableViewAccessibility") // A drag control exposes range actions instead of a click.
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                val y = event.y
                if (y < thumbTop || y > thumbTop + thumbHeight || travel <= 0f) return false
                pointer = event.getPointerId(0)
                grabOffset = y - thumbTop
                dragExtent = extent
                isPressed = true
                when (target) {
                    is ScrollView, is NestedScrollView -> {
                        // A native touch stops any running fling without starting a new animation.
                        val stop = MotionEvent.obtain(event)
                        target.onTouchEvent(stop)
                        stop.action = MotionEvent.ACTION_CANCEL
                        target.onTouchEvent(stop)
                        stop.recycle()
                        target.stopNestedScroll()
                    }
                    is ListView -> target.smoothScrollBy(0, 0)
                }
                parent.requestDisallowInterceptTouchEvent(true)
                invalidate()
                return true
            }
            if (pointer == MotionEvent.INVALID_POINTER_ID) return false
            val index = event.findPointerIndex(pointer)
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                    if (index >= 0 && travel > 0f) {
                        val fraction = ((event.getY(index) - grabOffset - trackTop) / travel).coerceIn(0f, 1f)
                        if (progress != fraction) {
                            progress = fraction
                            seek(fraction, dragExtent)
                            invalidate()
                        }
                    }
                    if (event.actionMasked == MotionEvent.ACTION_UP) finishDrag()
                }
                MotionEvent.ACTION_POINTER_UP -> if (event.getPointerId(event.actionIndex) == pointer) finishDrag()
                MotionEvent.ACTION_CANCEL -> finishDrag()
            }
            return true
        }

        fun finishDrag() {
            if (pointer == MotionEvent.INVALID_POINTER_ID) return
            pointer = MotionEvent.INVALID_POINTER_ID
            isPressed = false
            parent?.requestDisallowInterceptTouchEvent(false)
            postOnAnimation { if (isAttachedToWindow) refresh() }
            invalidate()
        }

        @Suppress("DEPRECATION") // RangeInfo's constructor requires API 33.
        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.className = SeekBar::class.java.name
            info.isScrollable = true
            info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT, 0f, 1f, progress)
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS)
            if (progress > 0f) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
            if (progress < 1f) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        }

        override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
            val requested = when (action) {
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id ->
                    arguments?.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE)
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> progress + .1f
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> progress - .1f
                else -> null
            } ?: return super.performAccessibilityAction(action, arguments)
            if (!requested.isFinite()) return false
            seek(requested.coerceIn(0f, 1f), extent)
            return true
        }

        override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
            val step = when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_PAGE_UP -> -.1f
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> .1f
                else -> return super.onKeyDown(keyCode, event)
            }
            seek((progress + step).coerceIn(0f, 1f), extent)
            return true
        }
    }
}
