package com.example.fit

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException

// Dialog-style screen for changing the account password.
class changePass : AppCompatActivity() {

    // ---------- Lifecycle ----------

    // Wires the form; validates, re-authenticates, and only then changes the password.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_change_pass)
        window.setBackgroundDrawableResource(android.R.color.transparent)

        val etCurrent = findViewById<EditText>(R.id.etCurrentPassword)
        val etNew = findViewById<EditText>(R.id.etNewPassword)
        val etConfirm = findViewById<EditText>(R.id.etConfirmPassword)
        val btnSave = findViewById<Button>(R.id.btnSave)

        PasswordToggle.attach(etCurrent, findViewById<ImageButton>(R.id.btnToggleCurrent))
        PasswordToggle.attach(etNew, findViewById<ImageButton>(R.id.btnToggleNew))
        PasswordToggle.attach(etConfirm, findViewById<ImageButton>(R.id.btnToggleConfirm))

        findViewById<Button>(R.id.btnCancel).setOnClickListener { finish() }

        btnSave.setOnClickListener {
            val current = etCurrent.text.toString()
            val newPass = etNew.text.toString()
            val confirm = etConfirm.text.toString()

            etCurrent.error = null

            val problem = when {
                current.isEmpty() -> "Enter your current password"
                !PasswordRules.isValid(newPass) -> "Password doesn't meet the listed rules"
                newPass != confirm -> "Passwords don't match"
                newPass == current -> "New password must be different from the current one"
                else -> null
            }
            if (problem != null) {
                if (current.isEmpty()) etCurrent.error = problem
                toast(problem)
                return@setOnClickListener
            }

            val user = FirebaseAuth.getInstance().currentUser
            if (user == null) { finish(); return@setOnClickListener }
            val email = user.email
            if (email.isNullOrEmpty()) { finish(); return@setOnClickListener }

            btnSave.isEnabled = false

            user.reauthenticate(EmailAuthProvider.getCredential(email, current))
                .addOnCompleteListener { reauth ->
                    if (!reauth.isSuccessful) {
                        btnSave.isEnabled = true
                        val e = reauth.exception
                        if (e is FirebaseAuthInvalidCredentialsException) {
                            etCurrent.error = "Wrong password"
                            etCurrent.requestFocus()
                        }
                        toast(reauthMessage(e))
                        return@addOnCompleteListener
                    }

                    user.updatePassword(newPass).addOnCompleteListener { update ->
                        if (!update.isSuccessful) {
                            btnSave.isEnabled = true
                            toast(updateMessage(update.exception))
                            return@addOnCompleteListener
                        }
                        etCurrent.text.clear()
                        etNew.text.clear()
                        etConfirm.text.clear()
                        toast("Password updated")
                        finish()
                    }
                }
        }
    }

    // ---------- UI helpers ----------

    // Shows a long toast message.
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    // ---------- Data helpers ----------

    // Returns a message for network or rate-limit errors, else null.
    private fun commonMessage(e: Exception?): String? = when (e) {
        is FirebaseNetworkException -> "No internet connection. Check your network and try again."
        is FirebaseTooManyRequestsException -> "Too many attempts. Please try again later."
        else -> null
    }

    // Turns a re-authentication failure into a message.
    private fun reauthMessage(e: Exception?): String =
        commonMessage(e) ?: when (e) {
            is FirebaseAuthInvalidCredentialsException -> "Your current password is incorrect."
            else -> "Couldn't verify your password. Please try again."
        }

    // Turns a password update failure into a message.
    private fun updateMessage(e: Exception?): String =
        commonMessage(e) ?: when (e) {
            is FirebaseAuthRecentLoginRequiredException ->
                "For security, please log out and log in again, then change your password."
            is FirebaseAuthWeakPasswordException -> "That password is too weak."
            else -> "Couldn't update your password. Please try again."
        }
}