package com.example.fit

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.util.Patterns
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Date
import java.util.Calendar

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
            val rawContact = etContact.text.toString().trim()
            val email = etEmail.text.toString().trim().lowercase(Locale.ROOT)
            val password = etPassword.text.toString()

            if (firstName.isEmpty() || lastName.isEmpty() ||
                birthday.isEmpty() || rawContact.isEmpty() ||
                email.isEmpty() || password.isEmpty()
            ) {
                toast("Please fill in all fields")
                return@setOnClickListener
            }

            if (!isValidName(firstName)) {
                toast("Enter a valid first name")
                return@setOnClickListener
            }

            if (!isValidName(lastName)) {
                toast("Enter a valid last name")
                return@setOnClickListener
            }

            if (!isValidBirthday(birthday)) {
                toast("Enter a valid birthday (DD/MM/YYYY)")
                return@setOnClickListener
            }

            val contact = formatContactNumber(rawContact)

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
                        "birthday" to birthday,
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
                            user.delete() // roll back so the person can retry with the same email
                            btnRegister.isEnabled = true
                            toast("Registration failed: ${e.message}")
                        }
                }
        }
    }

    private fun isValidBirthday(birthday: String): Boolean {
        return try {
            val format = SimpleDateFormat("MMddyyyy", Locale.US)
            format.isLenient = false

            val date = format.parse(birthday) ?: return false

            val today = Calendar.getInstance()
            val birthDate = Calendar.getInstance().apply {
                time = date
            }

            birthDate.before(today.apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            })
        } catch (e: Exception) {
            false
        }
    }

    private fun isValidName(name: String): Boolean {
        val regex = Regex("^[\\p{L}]+([ '-][\\p{L}]+)*$")
        return regex.matches(name)
    }

    private fun formatContactNumber(contact: String): String? {
        val number = contact.replace(Regex("[\\s-]"), "")

        return when {
            Regex("^09\\d{9}$").matches(number) ->
                "+63" + number.substring(1)

            Regex("^\\+639\\d{9}$").matches(number) ->
                number

            Regex("^639\\d{9}$").matches(number) ->
                "+$number"

            else -> null
        }
    }

    private fun registerErrorMessage(e: Exception?): String = when (e) {
        is FirebaseAuthUserCollisionException -> "That email is already registered. Try logging in."
        is FirebaseAuthWeakPasswordException -> "That password is too weak."
        is FirebaseAuthInvalidCredentialsException -> "That email address isn't valid."
        is FirebaseNetworkException -> "No internet connection. Check your network and try again."
        else -> e?.message ?: "Registration failed"
    }

    private fun goToLogin() {
        val intent = Intent(this, MainActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        startActivity(intent)
        finish()
    }

    private fun goToDashboard() {
        val intent = Intent(this, Dashboard::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    companion object {
        private const val TAG = "Register"
        private const val AUTO_LOGIN = false
    }
}