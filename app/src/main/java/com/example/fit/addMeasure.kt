package com.example.fit

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.math.BigDecimal

// Dialog-style screen for entering and saving weight and height.
class addMeasure : AppCompatActivity() {

    // ---------- Lifecycle ----------

    // Wires the buttons, prefills current values, then validates and saves input.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add_measure)
        window.setBackgroundDrawableResource(android.R.color.transparent)

        val etWeight = findViewById<EditText>(R.id.etWeight)
        val etHeight = findViewById<EditText>(R.id.etHeight)
        val btnSave = findViewById<Button>(R.id.btnSave)

        findViewById<Button>(R.id.btnCancel).setOnClickListener { finish() }

        prefillFromProfile(etWeight, etHeight)

        btnSave.setOnClickListener {
            val weight = etWeight.text.toString().toDoubleOrNull()
            val height = etHeight.text.toString().toDoubleOrNull()
            if (weight == null || height == null || weight <= 0 || height <= 0) {
                Toast.makeText(this, "Enter a valid weight and height", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            btnSave.isEnabled = false
            FitRepo.saveMeasurement(weight, height)
                .addOnSuccessListener {
                    Toast.makeText(this, "Measurement saved", Toast.LENGTH_SHORT).show()
                    finish()
                }
                .addOnFailureListener { e ->
                    btnSave.isEnabled = true
                    Toast.makeText(this, e.message ?: "Couldn't save", Toast.LENGTH_LONG).show()
                }
        }
    }

    // ---------- UI helpers ----------

    // Fills empty fields from the profile; on failure they stay empty.
    private fun prefillFromProfile(etWeight: EditText, etHeight: EditText) {
        FitRepo.loadProfile()
            .addOnSuccessListener { doc ->
                if (isFinishing || isDestroyed) return@addOnSuccessListener
                prefill(etWeight, doc.getDouble("weight"))
                prefill(etHeight, doc.getDouble("height"))
            }
            .addOnFailureListener { }
    }

    // Writes only into an empty field, never overwriting what the user typed.
    private fun prefill(field: EditText, value: Double?) {
        if (value == null || !field.text.isNullOrEmpty()) return
        field.setText(plain(value))
        field.setSelection(field.text.length)
    }

    // ---------- Data helpers ----------

    // Formats a number without trailing zeros (70.0 -> "70", 70.5 -> "70.5").
    private fun plain(v: Double): String = BigDecimal.valueOf(v).stripTrailingZeros().toPlainString()
}