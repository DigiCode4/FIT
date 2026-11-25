package com.example.fit

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

class addMeasure : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add_measure)
        window.setBackgroundDrawableResource(android.R.color.transparent)

        val etWeight = findViewById<EditText>(R.id.etWeight)
        val etHeight = findViewById<EditText>(R.id.etHeight)
        val btnSave = findViewById<Button>(R.id.btnSave)

        findViewById<Button>(R.id.btnCancel).setOnClickListener { finish() }

        btnSave.setOnClickListener {
            val weight = etWeight.text.toString().toDoubleOrNull()
            val height = etHeight.text.toString().toDoubleOrNull()
            if (weight == null || height == null || weight <= 0 || height <= 0) {
                Toast.makeText(this, "Enter a valid weight and height", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val uid = FirebaseAuth.getInstance().currentUser?.uid
            if (uid == null) { finish(); return@setOnClickListener }

            val meters = height / 100.0
            val bmi = weight / (meters * meters)
            val data = hashMapOf<String, Any>("weight" to weight, "height" to height, "bmi" to bmi)

            btnSave.isEnabled = false
            FirebaseFirestore.getInstance().collection("users").document(uid)
                .set(data, SetOptions.merge())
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
}