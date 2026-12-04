package com.example.fit

object PasswordRules {
    private val regex = Regex("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[!@#\$%^&*])\\S{8,}\$")

    fun isValid(p: String) = regex.matches(p)
}