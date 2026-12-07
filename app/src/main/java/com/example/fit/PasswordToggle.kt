package com.example.fit

import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.widget.EditText
import android.widget.ImageView

/** Show/hide toggle for a password EditText. Keeps the text, focus and cursor position. */
object PasswordToggle {

    fun attach(editText: EditText, toggle: ImageView) {
        apply(editText, toggle, visible = false) // default: hidden
        toggle.setOnClickListener {
            val currentlyHidden = editText.transformationMethod is PasswordTransformationMethod
            apply(editText, toggle, visible = currentlyHidden)
        }
    }

    private fun apply(editText: EditText, toggle: ImageView, visible: Boolean) {
        val end = editText.selectionEnd
        editText.transformationMethod =
            if (visible) HideReturnsTransformationMethod.getInstance()
            else PasswordTransformationMethod.getInstance()
        // Changing the transformation method resets the cursor: put it back.
        if (end >= 0) editText.setSelection(end.coerceAtMost(editText.length()))

        toggle.setImageResource(if (visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility)
        toggle.contentDescription = if (visible) "Hide password" else "Show password"
    }
}