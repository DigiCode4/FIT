package com.example.fit

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.EditText

/**
 * Custom dialog that asks for the routine name.
 * Usage: CreateRoutine(this) { name -> ... }.show()
 */
class CreateRoutine(
    context: Context,
    private val onSave: (String) -> Unit
) : Dialog(context) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(R.layout.activity_create_routine)

        window?.setBackgroundDrawableResource(android.R.color.transparent)
        window?.setLayout(
            (context.resources.displayMetrics.widthPixels * 0.85).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )

        val etName = findViewById<EditText>(R.id.etRoutineName)

        findViewById<Button>(R.id.btnSaveRoutine).setOnClickListener {
            val name = etName.text.toString().trim()
            if (name.isEmpty()) {
                etName.error = "Enter a routine name"
                return@setOnClickListener
            }
            onSave(name)
            dismiss()
        }

        findViewById<Button>(R.id.btnCancelRoutine).setOnClickListener {
            dismiss()
        }
    }
}
