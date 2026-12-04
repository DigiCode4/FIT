package com.example.fit

/** One shared password rule for Registration and changePass. */
object PasswordRules {
    private val RULES = Regex("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[!@#\$%^&*])\\S{8,}\$")

    fun isValid(password: String): Boolean = RULES.matches(password)
}
