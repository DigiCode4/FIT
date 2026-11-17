package com.example.fit

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class Registration : AppCompatActivity() {

    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_registration)

        val etFirstName = findViewById<EditText>(R.id.etFirstName)
        val etLastName = findViewById<EditText>(R.id.etLastName)
        val etBirthday = findViewById<EditText>(R.id.etBirthday)
        val etPassword = findViewById<EditText>(R.id.etPassw)
        val etEmail = findViewById<EditText>(R.id.etEmail)
        val etContact = findViewById<EditText>(R.id.etContact)
        val btnRegister = findViewById<Button>(R.id.btnReg)

        btnRegister.setOnClickListener {
            val firstName = etFirstName.text.toString().trim()
            val lastName = etLastName.text.toString().trim()
            val birthday = etBirthday.text.toString().trim()
            val contact = etContact.text.toString().trim()
            val email = etEmail.text.toString().trim()
            val password = etPassword.text.toString()

            if (firstName.isEmpty() || lastName.isEmpty() || birthday.isEmpty() ||
                contact.isEmpty() || email.isEmpty() || password.isEmpty()
            ) {
                Toast.makeText(this, "Please fill in all fields", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (password.length < 6) {
                Toast.makeText(this, "Password must be at least 6 characters", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            btnRegister.isEnabled = false

            auth.createUserWithEmailAndPassword(email, password)
                .addOnCompleteListener(this) { task ->
                    if (!task.isSuccessful) {
                        btnRegister.isEnabled = true
                        Toast.makeText(
                            this,
                            task.exception?.message ?: "Registration failed",
                            Toast.LENGTH_LONG
                        ).show()
                        return@addOnCompleteListener
                    }

                    val user = auth.currentUser
                    if (user == null) {
                        btnRegister.isEnabled = true
                        return@addOnCompleteListener
                    }

                    val userData = hashMapOf(
                        "firstName" to firstName,
                        "lastName" to lastName,
                        "birthday" to birthday,
                        "contact" to contact,
                        "email" to email
                    )

                    db.collection("users")
                        .document(user.uid)
                        .set(userData)
                        .addOnSuccessListener {
                            Toast.makeText(this, "Registration Successful! Please log in.", Toast.LENGTH_SHORT).show()
                            // Firebase signs the new user in automatically; sign out so they log in on purpose.
                            auth.signOut()
                            goToLogin()
                        }
                        .addOnFailureListener { exception ->
                            btnRegister.isEnabled = true
                            Toast.makeText(
                                this,
                                "Account created, but profile saving failed: ${exception.message}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                }
        }
    }

    private fun goToLogin() {
        val intent = Intent(this, MainActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        startActivity(intent)
        finish()
    }
}