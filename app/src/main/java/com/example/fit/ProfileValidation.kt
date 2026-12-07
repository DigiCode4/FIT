package com.example.fit

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object ProfileValidation {
    const val MIN_AGE = 13
    const val MAX_AGE = 120

    private const val FORMAT_DISPLAY = "MM/dd/yyyy"
    private const val FORMAT_LEGACY = "MMddyyyy"
    private const val MSG_INVALID = "Enter a valid birthday (MM/DD/YYYY)"

    private val NAME_REGEX = Regex("^[\\p{L}]+([ '-][\\p{L}]+)*$")
    private val SEPARATORS = Regex("[\\s-]")
    private val PH_LOCAL = Regex("^09\\d{9}$")
    private val PH_INTL = Regex("^\\+639\\d{9}$")
    private val PH_NO_PLUS = Regex("^639\\d{9}$")
    private val DISPLAY_SHAPE = Regex("^\\d{2}/\\d{2}/\\d{4}$")
    private val LEGACY_SHAPE = Regex("^\\d{8}$")

    fun isValidName(name: String): Boolean = try {
        NAME_REGEX.matches(name)
    } catch (e: Exception) {
        false
    }

    fun formatContactNumber(contact: String): String? = try {
        val number = contact.replace(SEPARATORS, "")
        when {
            PH_LOCAL.matches(number) -> "+63" + number.substring(1)
            PH_INTL.matches(number) -> number
            PH_NO_PLUS.matches(number) -> "+$number"
            else -> null
        }
    } catch (e: Exception) {
        null
    }

    fun parseBirthday(text: String): Date? = try {
        val pattern = when {
            DISPLAY_SHAPE.matches(text) -> FORMAT_DISPLAY
            LEGACY_SHAPE.matches(text) -> FORMAT_LEGACY
            else -> null
        }
        if (pattern == null) {
            null
        } else {
            val fmt = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
            val date = fmt.parse(text)
            if (date != null && fmt.format(date) == text) date else null
        }
    } catch (e: Exception) {
        null
    }

    fun birthdayError(text: String): String? {
        return try {
            val date = parseBirthday(text) ?: return MSG_INVALID
            val birth = Calendar.getInstance().apply { time = date }
            val today = startOfToday()

            if (birth.after(today)) return "Birthday can't be in the future"

            val age = ageOn(birth, today)
            when {
                age < MIN_AGE -> "You must be at least $MIN_AGE years old to register"
                age > MAX_AGE -> "Enter a valid birthday (age can't be over $MAX_AGE)"
                else -> null
            }
        } catch (e: Exception) {
            MSG_INVALID
        }
    }

    fun normalizeBirthday(text: String): String? = try {
        if (birthdayError(text) != null) {
            null
        } else {
            parseBirthday(text)?.let { SimpleDateFormat(FORMAT_DISPLAY, Locale.US).format(it) }
        }
    } catch (e: Exception) {
        null
    }

    // Age as of today from a MM/dd/yyyy birthday; null if unparseable or in the future.
    fun ageFromBirthday(text: String): Int? = try {
        val date = parseBirthday(text.trim())
        if (date == null) {
            null
        } else {
            val birth = Calendar.getInstance().apply { time = date }
            val today = startOfToday()
            if (birth.after(today)) null else ageOn(birth, today)
        }
    } catch (e: Exception) {
        null
    }

    private fun startOfToday(): Calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private fun ageOn(birth: Calendar, today: Calendar): Int {
        var age = today.get(Calendar.YEAR) - birth.get(Calendar.YEAR)
        val monthDiff = today.get(Calendar.MONTH) - birth.get(Calendar.MONTH)
        if (monthDiff < 0 ||
            (monthDiff == 0 && today.get(Calendar.DAY_OF_MONTH) < birth.get(Calendar.DAY_OF_MONTH))
        ) {
            age--
        }
        return age
    }
}