package com.example.fit

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.widget.*
import android.content.Intent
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

                if (
                    firstName.isEmpty() ||
                    lastName.isEmpty() ||
                    birthday.isEmpty() ||
                    contact.isEmpty() ||
                    email.isEmpty() ||
                    password.isEmpty()
                ) {
                    Toast.makeText(this, "Please fill in all fields", Toast.LENGTH_SHORT).show()

                }  else if (password.length < 6) {

                    Toast.makeText(this, "Password must be at least 6 characters", Toast.LENGTH_SHORT).show()

                } else {

                    // Create Firebase Authentication account
                    auth.createUserWithEmailAndPassword(email, password)
                        .addOnCompleteListener(this) { task ->

                            if (task.isSuccessful) {

                                // Get the newly created user's UID
                                val user = auth.currentUser
                                if (user != null) {

                                    val userData = hashMapOf(
                                        "firstName" to firstName,
                                        "lastName" to lastName,
                                        "birthday" to birthday,
                                        "contact" to contact
                                    )

                                    // Save user information to Firestore
                                    db.collection("users")
                                        .document(user.uid)
                                        .set(userData)
                                        .addOnSuccessListener {

                                            Toast.makeText(
                                                this,
                                                "Registration Successful!",
                                                Toast.LENGTH_SHORT
                                            ).show()

                                            startActivity(
                                                Intent(this, MainActivity::class.java)
                                            )
                                            finish()
                                        }
                                        .addOnFailureListener { exception ->

                                            Toast.makeText(
                                                this,
                                                "Account created, but profile saving failed: ${exception.message}",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    val intent = Intent(this, MainActivity::class.java)
                                    startActivity(intent)
                                    Toast.makeText(this, "Log in to your Account", Toast.LENGTH_SHORT).show()
                                }

                            } else {

                                Toast.makeText(
                                    this,
                                    task.exception?.message ?: "Registration failed",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                }
            }

        }
    }