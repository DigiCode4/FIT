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
class MainActivity : AppCompatActivity() {
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

            val etEmail = findViewById<EditText>(R.id.etEmail)
            val etPassword = findViewById<EditText>(R.id.etPassword)
            val btnLogin = findViewById<Button>(R.id.btnLogin)
            val btnReg = findViewById<Button>(R.id.btnReg)

            btnLogin.setOnClickListener {

                val email = etEmail.text.toString().trim()
                val password = etPassword.text.toString()
                val test = "test"

                // Check if fields are empty
                if (email.isEmpty() || password.isEmpty()) {

                    Toast.makeText(
                        this,
                        "Please enter email and password",
                        Toast.LENGTH_SHORT
                    ).show()

                } else {

                    // Authenticate user through Firebase
                    auth.signInWithEmailAndPassword(email, password)
                        .addOnCompleteListener(this) { task ->

                            if (task.isSuccessful) {

                                Toast.makeText(
                                    this,
                                    "Login Successful!",
                                    Toast.LENGTH_SHORT
                                ).show()

                                startActivity(
                                    Intent(this, Dashboard::class.java)
                                )

                                finish()

                            } else {

                                Toast.makeText(
                                    this,
                                    task.exception?.message ?: "Login failed",
                                    Toast.LENGTH_LONG
                                ).show()

                            }
                        }
                }
            }


            btnReg.setOnClickListener {
                val intent = Intent(this, Registration::class.java)
                startActivity(intent)
                Toast.makeText(this, "Begin Registration", Toast.LENGTH_SHORT).show()
            }


    }
}