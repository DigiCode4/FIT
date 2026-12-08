package com.example.fit

import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.widget.EditText
import android.widget.ImageView

// Show/hide toggle for a password field; keeps the text, focus and cursor position.
object PasswordToggle {

    // ---------- Setup ----------

    // Starts the field hidden and flips visibility on each tap of the toggle.
    fun attach(editText: EditText, toggle: ImageView) {
        apply(editText, toggle, visible = false)
        toggle.setOnClickListener {
            val currentlyHidden = editText.transformationMethod is PasswordTransformationMethod
            apply(editText, toggle, visible = currentlyHidden)
        }
    }

    // ---------- Helpers ----------

    // Sets visibility and icon, restoring the cursor that the change resets.
    private fun apply(editText: EditText, toggle: ImageView, visible: Boolean) {
        val end = editText.selectionEnd
        editText.transformationMethod =
            if (visible) HideReturnsTransformationMethod.getInstance()
            else PasswordTransformationMethod.getInstance()
        if (end >= 0) editText.setSelection(end.coerceAtMost(editText.length()))

        toggle.setImageResource(if (visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility)
        toggle.contentDescription = if (visible) "Hide password" else "Show password"
    }
}