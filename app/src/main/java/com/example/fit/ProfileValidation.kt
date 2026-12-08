package com.example.fit

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// Validates and formats names, Philippine mobile numbers and birthdays.
object ProfileValidation {

    // ---------- Constants ----------

    // Youngest age accepted.
    const val MIN_AGE = 13
    // Oldest age accepted.
    const val MAX_AGE = 120
    // Date pattern for displayed and stored birthdays.
    private const val FORMAT_DISPLAY = "MM/dd/yyyy"
    // Older birthday pattern without slashes, still accepted.
    private const val FORMAT_LEGACY = "MMddyyyy"
    // Error shown for an unreadable birthday.
    private const val MSG_INVALID = "Enter a valid birthday (MM/DD/YYYY)"

    // ---------- Patterns ----------

    // Letter groups joined by single spaces, apostrophes or hyphens.
    private val NAME_REGEX = Regex("^[\\p{L}]+([ '-][\\p{L}]+)*$")
    // Spaces and hyphens stripped from phone numbers.
    private val SEPARATORS = Regex("[\\s-]")
    // Mobile number written as 09XXXXXXXXX.
    private val PH_LOCAL = Regex("^09\\d{9}$")
    // Mobile number written as +639XXXXXXXXX.
    private val PH_INTL = Regex("^\\+639\\d{9}$")
    // Mobile number written as 639XXXXXXXXX.
    private val PH_NO_PLUS = Regex("^639\\d{9}$")
    // Shape of an MM/DD/YYYY birthday.
    private val DISPLAY_SHAPE = Regex("^\\d{2}/\\d{2}/\\d{4}$")
    // Shape of an eight-digit MMDDYYYY birthday.
    private val LEGACY_SHAPE = Regex("^\\d{8}$")

    // ---------- Name and contact ----------

    // Checks a name against the allowed characters.
    fun isValidName(name: String): Boolean = try {
        NAME_REGEX.matches(name)
    } catch (e: Exception) {
        false
    }

    // Normalizes a mobile number to +639 form, or returns null if invalid.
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

    // ---------- Birthday ----------

    // Strictly parses a birthday in either accepted shape, or returns null.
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

    // Returns why a birthday is unacceptable, or null if it is fine.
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

    // Returns a valid birthday in MM/DD/YYYY form, or null.
    fun normalizeBirthday(text: String): String? = try {
        if (birthdayError(text) != null) {
            null
        } else {
            parseBirthday(text)?.let { SimpleDateFormat(FORMAT_DISPLAY, Locale.US).format(it) }
        }
    } catch (e: Exception) {
        null
    }

    // Calculates age in years, or null if unparseable or in the future.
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

    // ---------- Shared helpers ----------

    // Returns today at midnight.
    private fun startOfToday(): Calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    // Counts full years from the birth date to the given day.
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