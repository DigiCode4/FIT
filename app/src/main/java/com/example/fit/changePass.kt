package com.example.fit

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth

class changePass : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_change_pass)
        window.setBackgroundDrawableResource(android.R.color.transparent)

        val etNew = findViewById<EditText>(R.id.etNewPassword)
        val etConfirm = findViewById<EditText>(R.id.etConfirmPassword)
        val btnSave = findViewById<Button>(R.id.btnSave)

        findViewById<Button>(R.id.btnCancel).setOnClickListener { finish() }

        btnSave.setOnClickListener {
            val newPass = etNew.text.toString()
            val confirm = etConfirm.text.toString()
            when {
                !PasswordRules.isValid(newPass) -> toast("Password doesn't meet the listed rules")
                newPass != confirm -> toast("Passwords don't match")
                else -> {
                    val user = FirebaseAuth.getInstance().currentUser
                    if (user == null) { finish(); return@setOnClickListener }
                    btnSave.isEnabled = false
                    user.updatePassword(newPass).addOnCompleteListener { task ->
                        btnSave.isEnabled = true
                        if (task.isSuccessful) {
                            toast("Password updated")
                            finish()
                        } else {
                            // Firebase may require a recent login before changing the password
                            toast(task.exception?.message ?: "Couldn't update password")
                        }
                    }
                }
            }
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
