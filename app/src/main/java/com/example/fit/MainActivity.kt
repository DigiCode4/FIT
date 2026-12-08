package com.example.fit

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.util.Patterns
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException

// Login screen that skips to the dashboard when already signed in.
class MainActivity : AppCompatActivity() {

    // ---------- Properties ----------

    private val auth = FirebaseAuth.getInstance()

    // ---------- Lifecycle ----------

    // Skips ahead if signed in; else wires the login and register buttons.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (auth.currentUser != null) {
            goToDashboard()
            return
        }

        setContentView(R.layout.activity_main)

        val etEmail = findViewById<EditText>(R.id.etEmail)
        val etPassword = findViewById<EditText>(R.id.etPassword)
        val btnLogin = findViewById<Button>(R.id.btnLogin)
        val btnReg = findViewById<Button>(R.id.btnReg)

        PasswordToggle.attach(etPassword, findViewById<ImageButton>(R.id.btnTogglePassword))

        btnLogin.setOnClickListener {
            val email = etEmail.text.toString().trim()
            val password = etPassword.text.toString()
            if (email.isEmpty() || password.isEmpty()) {
                Toast.makeText(this, "Please enter email and password", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                Toast.makeText(this, "Enter a valid email address", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            btnLogin.isEnabled = false
            auth.signInWithEmailAndPassword(email, password)
                .addOnCompleteListener(this) { task ->
                    btnLogin.isEnabled = true
                    if (task.isSuccessful) {
                        Toast.makeText(this, "Login Successful!", Toast.LENGTH_SHORT).show()
                        goToDashboard()
                    } else {
                        Log.w(TAG, "signInWithEmailAndPassword failed", task.exception)
                        etPassword.text.clear()
                        Toast.makeText(this, loginErrorMessage(task.exception), Toast.LENGTH_LONG).show()
                    }
                }
        }

        btnReg.setOnClickListener {
            startActivity(Intent(this, Registration::class.java))
        }
    }

    // ---------- Navigation ----------

    // Opens the dashboard and closes the login screen.
    private fun goToDashboard() {
        startActivity(Intent(this, Dashboard::class.java))
        finish()
    }

    // ---------- Data helpers ----------

    // Turns a sign-in exception into a message for the user.
    private fun loginErrorMessage(e: Exception?): String = when {
        e is FirebaseNetworkException ->
            "No internet connection. Check your network and try again."
        e is FirebaseTooManyRequestsException ->
            "Too many attempts. Please wait a while and try again."
        e is FirebaseAuthInvalidCredentialsException ->
            "Incorrect email or password."
        e is FirebaseAuthException && e.errorCode == "ERROR_USER_DISABLED" ->
            "This account has been disabled."
        e is FirebaseAuthException && e.errorCode == "ERROR_USER_NOT_FOUND" ->
            "Incorrect email or password."
        else -> e?.message ?: "Login failed"
    }

    // ---------- Constants ----------

    // Holds the log tag.
    companion object {
        // Log tag for this screen.
        private const val TAG = "Login"
    }
}