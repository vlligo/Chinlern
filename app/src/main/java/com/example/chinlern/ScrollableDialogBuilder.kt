package com.example.chinlern

import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.NestedScrollView
import androidx.core.view.WindowCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Adds the shared scrollbar to the dialog's built-in message or list panel. */
internal class ScrollableDialogBuilder(context: Context) : MaterialAlertDialogBuilder(context) {
    @Suppress("DEPRECATION") // Floating windows still use the framework's resize policy.
    override fun create(): AlertDialog = super.create().also { dialog ->
        dialog.window?.decorView?.post {
            if (!dialog.isShowing) return@post
            dialog.window?.apply {
                WindowCompat.setDecorFitsSystemWindows(this, true)
                setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                if (Build.VERSION.SDK_INT >= 30) {
                    attributes = attributes.apply { fitInsetsTypes = fitInsetsTypes or WindowInsets.Type.ime() }
                }
                val initialHeight = attributes.height
                var keyboardHeightLimited = false
                decorView.viewTreeObserver.addOnGlobalLayoutListener {
                    val imeVisible = ViewCompat.getRootWindowInsets(decorView)
                        ?.isVisible(WindowInsetsCompat.Type.ime()) == true
                    val visible = Rect().also(decorView::getWindowVisibleDisplayFrame)
                    if (imeVisible && visible.height() > 0 && decorView.height > visible.height()) {
                        // Edge-to-edge floating windows can keep their pre-keyboard height.
                        setLayout(attributes.width, visible.height())
                        keyboardHeightLimited = true
                    } else if (!imeVisible && keyboardHeightLimited) {
                        keyboardHeightLimited = false
                        setLayout(attributes.width, initialHeight)
                    }
                }
            }
            val scroll = dialog.listView ?: dialog.findViewById<NestedScrollView>(androidx.appcompat.R.id.scrollView)
            if (scroll == null || scroll.visibility != View.VISIBLE) return@post
            val parent = scroll.parent as? ViewGroup ?: return@post
            val focused = scroll.findFocus()
            val position = parent.indexOfChild(scroll)
            val params = scroll.layoutParams
            parent.removeViewAt(position)
            parent.addView(scroll.withDragScrollbar(), position, params)
            focused?.requestFocus()
        }
    }
}
