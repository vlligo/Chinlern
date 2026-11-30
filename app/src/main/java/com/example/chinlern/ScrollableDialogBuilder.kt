package com.example.chinlern

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.NestedScrollView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Adds the shared scrollbar to the dialog's built-in message or list panel. */
internal class ScrollableDialogBuilder(context: Context) : MaterialAlertDialogBuilder(context) {
    override fun create(): AlertDialog = super.create().also { dialog ->
        dialog.window?.decorView?.post {
            if (!dialog.isShowing) return@post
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
