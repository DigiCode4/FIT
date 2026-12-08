package com.example.fit

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.Selection
import android.text.TextWatcher
import android.util.Log
import android.util.Patterns
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Locale

// Sign-up screen that validates input, creates the account and saves the profile.
class Registration : AppCompatActivity() {

    // ---------- Properties ----------

    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()

    // ---------- Lifecycle ----------

    // Wires the form; creates the account and deletes it if the profile save fails.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_registration)

        val etFirstName = findViewById<EditText>(R.id.etFirstName)
        val etLastName = findViewById<EditText>(R.id.etLastName)
        val etBirthday = findViewById<EditText>(R.id.etBirthday)
        val etPassword = findViewById<EditText>(R.id.etPassw)
        val etConfirmPassword = findViewById<EditText>(R.id.etConfirmPassw)
        val etEmail = findViewById<EditText>(R.id.etEmail)
        val etContact = findViewById<EditText>(R.id.etContact)
        val btnRegister = findViewById<Button>(R.id.btnReg)

        PasswordToggle.attach(etPassword, findViewById<ImageButton>(R.id.btnTogglePassw))
        PasswordToggle.attach(etConfirmPassword, findViewById<ImageButton>(R.id.btnToggleConfirmPassw))

        attachBirthdayFormatter(etBirthday)

        btnRegister.setOnClickListener {
            val firstName = etFirstName.text.toString().trim()
            val lastName = etLastName.text.toString().trim()
            val birthday = etBirthday.text.toString().trim()
            val rawContact = etContact.text.toString().trim()
            val email = etEmail.text.toString().trim().lowercase(Locale.ROOT)
            val password = etPassword.text.toString()
            val confirmPassword = etConfirmPassword.text.toString()

            if (firstName.isEmpty() || lastName.isEmpty() ||
                birthday.isEmpty() || rawContact.isEmpty() ||
                email.isEmpty() || password.isEmpty() || confirmPassword.isEmpty()
            ) {
                toast("Please fill in all fields")
                return@setOnClickListener
            }

            if (!ProfileValidation.isValidName(firstName)) {
                toast("Enter a valid first name")
                return@setOnClickListener
            }

            if (!ProfileValidation.isValidName(lastName)) {
                toast("Enter a valid last name")
                return@setOnClickListener
            }

            val birthdayError = ProfileValidation.birthdayError(birthday)
            val normalizedBirthday = ProfileValidation.normalizeBirthday(birthday)
            if (birthdayError != null || normalizedBirthday == null) {
                toast(birthdayError ?: "Enter a valid birthday (MM/DD/YYYY)")
                return@setOnClickListener
            }

            val contact = ProfileValidation.formatContactNumber(rawContact)

            if (contact == null) {
                toast("Enter a valid Philippine mobile number")
                return@setOnClickListener
            }

            if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                toast("Enter a valid email address")
                return@setOnClickListener
            }

            if (!PasswordRules.isValid(password)) {
                toast("Password needs 8+ characters with uppercase, lowercase, number and symbol")
                return@setOnClickListener
            }

            if (password != confirmPassword) {
                toast("Passwords don't match")
                return@setOnClickListener
            }

            btnRegister.isEnabled = false

            auth.createUserWithEmailAndPassword(email, password)
                .addOnCompleteListener(this) { task ->
                    if (!task.isSuccessful) {
                        Log.w(TAG, "createUser failed", task.exception)
                        btnRegister.isEnabled = true
                        toast(registerErrorMessage(task.exception))
                        return@addOnCompleteListener
                    }

                    val user = auth.currentUser
                    if (user == null) {
                        btnRegister.isEnabled = true
                        toast("Registration failed. Please try again.")
                        return@addOnCompleteListener
                    }

                    val userData = hashMapOf(
                        "firstName" to firstName,
                        "lastName" to lastName,
                        "birthday" to normalizedBirthday,
                        "contact" to contact,
                        "email" to email
                    )

                    db.collection("users")
                        .document(user.uid)
                        .set(userData)
                        .addOnSuccessListener {
                            if (AUTO_LOGIN) {
                                toast("Welcome, $firstName!")
                                goToDashboard()
                            } else {
                                toast("Registration successful! Please log in.")
                                auth.signOut()
                                goToLogin()
                            }
                        }
                        .addOnFailureListener { e ->
                            Log.w(TAG, "profile save failed", e)
                            user.delete()
                            btnRegister.isEnabled = true
                            toast("Registration failed: ${e.message}")
                        }
                }
        }
    }

    // ---------- Navigation ----------

    // Returns to the login screen.
    private fun goToLogin() {
        val intent = Intent(this, MainActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        startActivity(intent)
        finish()
    }

    // Opens the dashboard and clears the back stack.
    private fun goToDashboard() {
        val intent = Intent(this, Dashboard::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }

    // ---------- UI helpers ----------

    // Auto-inserts MM/DD/YYYY slashes while typing and keeps the cursor in place.
    private fun attachBirthdayFormatter(et: EditText) {
        et.addTextChangedListener(object : TextWatcher {
            // True while the formatter edits the text, to prevent recursion.
            private var busy = false
            // True when the current change removes characters.
            private var deleting = false
            // Digit to drop when the user deletes a slash; -1 if none.
            private var digitToRemove = -1

            // Notes deletions, including a backspace over a slash.
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
                if (busy) return
                deleting = after < count
                digitToRemove = -1
                if (count == 1 && after == 0 && start < s.length && s[start] == '/') {
                    digitToRemove = s.subSequence(0, start).count { it.isDigit() } - 1
                }
            }

            // Does nothing; required by the interface.
            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {}

            // Reformats the digits with slashes and repositions the cursor.
            override fun afterTextChanged(s: Editable) {
                if (busy) return
                busy = true
                try {
                    val text = s.toString()
                    val cursor = Selection.getSelectionStart(s).coerceIn(0, text.length)
                    var digitsBeforeCursor = text.substring(0, cursor).count { it.isDigit() }

                    val digits = StringBuilder(text.filter { it.isDigit() })
                    if (digitToRemove in 0 until digits.length) {
                        digits.deleteCharAt(digitToRemove)
                        if (digitToRemove < digitsBeforeCursor) digitsBeforeCursor--
                    }
                    digitToRemove = -1
                    if (digits.length > 8) digits.setLength(8)
                    digitsBeforeCursor = digitsBeforeCursor.coerceIn(0, digits.length)

                    val formatted = StringBuilder()
                    for (i in digits.indices) {
                        if (i == 2 || i == 4) formatted.append('/')
                        formatted.append(digits[i])
                    }
                    if (!deleting && (digits.length == 2 || digits.length == 4)) formatted.append('/')

                    val result = formatted.toString()
                    if (result != text) s.replace(0, s.length, result)

                    var pos = 0
                    var seen = 0
                    while (pos < result.length && seen < digitsBeforeCursor) {
                        if (result[pos].isDigit()) seen++
                        pos++
                    }
                    if (!deleting && pos < result.length && result[pos] == '/') pos++
                    Selection.setSelection(s, pos.coerceIn(0, result.length))
                } finally {
                    busy = false
                }
            }
        })
    }

    // Shows a long toast message.
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    // ---------- Data helpers ----------

    // Turns an account creation exception into a message for the user.
    private fun registerErrorMessage(e: Exception?): String = when (e) {
        is FirebaseAuthUserCollisionException -> "That email is already registered. Try logging in."
        is FirebaseAuthWeakPasswordException -> "That password is too weak."
        is FirebaseAuthInvalidCredentialsException -> "That email address isn't valid."
        is FirebaseNetworkException -> "No internet connection. Check your network and try again."
        else -> e?.message ?: "Registration failed"
    }

    // ---------- Constants ----------

    // Holds the log tag and sign-up behavior switch.
    companion object {
        // Log tag for this screen.
        private const val TAG = "Register"
        // If false, a new user is signed out and sent to the login screen.
        private const val AUTO_LOGIN = false
    }
}