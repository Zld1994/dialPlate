package com.dialplate.cgmbridge.ui

import android.content.Context
import android.view.View
import android.widget.Toast
import androidx.annotation.AttrRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.color.MaterialColors

/** Applies window bar (and optional IME) insets while preserving the view's initial padding. */
internal fun View.applyEdgeToEdgeInsets(
    applyLeft: Boolean = true,
    applyTop: Boolean = true,
    applyRight: Boolean = true,
    applyBottom: Boolean = true,
    includeIme: Boolean = false
) {
    val baseLeft = paddingLeft
    val baseTop = paddingTop
    val baseRight = paddingRight
    val baseBottom = paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val mask = if (includeIme) {
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
        } else {
            WindowInsetsCompat.Type.systemBars()
        }
        val bars = insets.getInsets(mask)
        view.setPadding(
            if (applyLeft) baseLeft + bars.left else baseLeft,
            if (applyTop) baseTop + bars.top else baseTop,
            if (applyRight) baseRight + bars.right else baseRight,
            if (applyBottom) baseBottom + bars.bottom else baseBottom
        )
        insets
    }
}

/** Expands a modal bottom sheet cleanly without forcing a half-collapsed state. */
internal fun BottomSheetDialogFragment.expandSheetOnStart() {
    (dialog as? BottomSheetDialog)?.behavior?.apply {
        state = BottomSheetBehavior.STATE_EXPANDED
        skipCollapsed = true
    }
}

/** Resolves a theme color attribute from the view's context theme. */
internal fun View.resolveThemeColor(@AttrRes attrResId: Int): Int =
    MaterialColors.getColor(this, attrResId)

/** Shows a short toast message. */
internal fun Context.showShortToast(message: String) {
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
