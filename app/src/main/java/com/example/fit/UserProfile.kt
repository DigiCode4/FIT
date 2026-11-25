package com.example.fit

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class UserProfile : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_user_profile)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, userSettings::class.java))
        }
        findViewById<Button>(R.id.btnAddMeasurement).setOnClickListener {
            startActivity(Intent(this, addMeasure::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        FirebaseFirestore.getInstance().collection("users").document(uid).get()
            .addOnSuccessListener { doc ->
                val w = doc.getDouble("weight")
                val h = doc.getDouble("height")
                val b = doc.getDouble("bmi")
                if (w != null) findViewById<TextView>(R.id.tvWeight).text = "Weight: ${"%.1f".format(w)}"
                if (h != null) findViewById<TextView>(R.id.tvHeight).text = "Height: ${"%.1f".format(h)}"
                if (b != null) findViewById<TextView>(R.id.tvBmi).text = "BMI: ${"%.1f".format(b)}"
            }
    }
}