package com.example.fit

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class Home : AppCompatActivity() {

    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val user = auth.currentUser
        if (user == null) {
            // Not signed in -> back to login
            goToLogin()
            return
        }

        setContentView(R.layout.activity_home)

        val tvName = findViewById<TextView>(R.id.tvName)
        val tvUsername = findViewById<TextView>(R.id.tvUsername)
        val tvCourse = findViewById<TextView>(R.id.tvCourse)
        val btnLogout = findViewById<Button>(R.id.btnLogout)

        // Email comes straight from Firebase Auth
        tvUsername.text = user.email ?: ""

        // Profile details were saved to Firestore during registration
        db.collection("users")
            .document(user.uid)
            .get()
            .addOnSuccessListener { doc ->
                if (doc.exists()) {
                    val first = doc.getString("firstName").orEmpty()
                    val last = doc.getString("lastName").orEmpty()
                    val contact = doc.getString("contact").orEmpty()
                    tvName.text = "$first $last".trim()
                    tvCourse.text = "Contact: $contact"
                } else {
                    tvName.text = "Profile not found"
                    tvCourse.text = ""
                }
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Could not load profile: ${e.message}", Toast.LENGTH_LONG).show()
            }

        btnLogout.setOnClickListener {
            auth.signOut()
            goToLogin()
        }
    }

    private fun goToLogin() {
        val intent = Intent(this, MainActivity::class.java)
        // Clear the back stack so Back can't return to Home after logout
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }
}
