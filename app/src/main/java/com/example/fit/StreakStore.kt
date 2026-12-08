package com.example.fit

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TreeSet

// Records which routines were completed on each day and computes workout streaks.
object StreakStore {
    // ---------- Constants ----------

    // SharedPreferences file that stores streak days.
    private const val PREFS_NAME = "streak_store"
    // Date format used in keys and cloud documents.
    private const val DATE_PATTERN = "yyyy-MM-dd"
    // Length of a formatted date, used to validate keys.
    private const val DATE_LENGTH = 10

    // ---------- Recording ----------

    // Marks a routine complete or incomplete for today and pushes the day to the cloud.
    fun setRoutineComplete(context: Context, routineId: String, complete: Boolean) {
        try {
            val owner = uid()
            val day = newFormat().format(todayNoon().time)
            val key = prefix(owner) + day
            val p = prefs(context)
            val updated = HashSet<String>(p.getStringSet(key, null) ?: emptySet())
            if (complete) updated.add(routineId) else updated.remove(routineId)
            val edit = p.edit()
            if (updated.isEmpty()) edit.remove(key) else edit.putStringSet(key, updated)
            edit.apply()

            CloudSync.pushStreakDay(owner, day, updated.toList())
        } catch (e: Exception) {
        }
    }

    // ---------- Streak queries ----------

    // True if at least one routine was completed today.
    fun isTodayDone(context: Context): Boolean = try {
        isStreakDay(context, prefix(uid()), newFormat(), todayNoon())
    } catch (e: Exception) {
        false
    }

    // Counts consecutive completed days ending today, or yesterday if today is not done yet.
    fun currentStreak(context: Context): Int = try {
        val prefix = prefix(uid())
        val fmt = newFormat()
        val cal = todayNoon()
        if (!isStreakDay(context, prefix, fmt, cal)) {
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        var count = 0
        while (isStreakDay(context, prefix, fmt, cal)) {
            count++
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        count
    } catch (e: Exception) {
        0
    }

    // True if the given day has at least one completed routine.
    private fun isStreakDay(
        context: Context,
        prefix: String,
        fmt: SimpleDateFormat,
        cal: Calendar
    ): Boolean {
        val set = prefs(context).getStringSet(prefix + fmt.format(cal.time), null)
        return set != null && set.isNotEmpty()
    }

    // Returns the longest run of consecutive completed days in the stored history.
    fun bestStreak(context: Context): Int = try {
        val prefix = prefix(uid())
        val fmt = newFormat()

        val days = TreeSet<String>()
        for ((key, value) in prefs(context).all) {
            if (!key.startsWith(prefix)) continue
            val rest = key.substring(prefix.length)
            if (rest.length != DATE_LENGTH) continue
            if (value !is Set<*> || value.isEmpty()) continue
            val date = parseDay(fmt, rest) ?: continue
            if (fmt.format(date) != rest) continue
            days.add(rest)
        }

        var best = 0
        var run = 0
        var previous: String? = null
        for (day in days) {
            run = if (previous != null && dayBefore(fmt, day) == previous) run + 1 else 1
            if (run > best) best = run
            previous = day
        }
        best
    } catch (e: Exception) {
        0
    }

    // Returns the date string for the day before the given one, or null if unparsable.
    private fun dayBefore(fmt: SimpleDateFormat, day: String): String? {
        val date = parseDay(fmt, day) ?: return null
        val cal = Calendar.getInstance().apply {
            time = date
            set(Calendar.HOUR_OF_DAY, 12)
            add(Calendar.DAY_OF_YEAR, -1)
        }
        return fmt.format(cal.time)
    }

    // ---------- Cloud sync ----------

    // Returns the current user's full streak history as day to sorted routine ids.
    fun exportAll(context: Context): Map<String, List<String>> = try {
        val prefix = prefix(uid())
        val fmt = newFormat()
        val result = LinkedHashMap<String, List<String>>()
        for ((key, value) in prefs(context).all) {
            if (!key.startsWith(prefix)) continue
            val day = key.substring(prefix.length)
            if (!isValidDay(fmt, day)) continue
            val ids = (value as? Set<*>)?.filterIsInstance<String>() ?: continue
            if (ids.isNotEmpty()) result[day] = ids.sorted()
        }
        result
    } catch (e: Exception) {
        emptyMap()
    }

    // Replaces the current user's local streak history with the cloud copy.
    fun applyCloud(context: Context, byDay: Map<String, List<String>>) {
        try {
            val fmt = newFormat()
            val prefix = prefix(uid())
            val p = prefs(context)
            val edit = p.edit()
            for (key in p.all.keys) {
                if (!key.startsWith(prefix)) continue
                if (isValidDay(fmt, key.substring(prefix.length))) edit.remove(key)
            }
            for ((day, ids) in byDay) {
                val clean = ids.filter { it.isNotBlank() }
                if (clean.isEmpty() || !isValidDay(fmt, day)) continue
                edit.putStringSet(prefix + day, HashSet(clean))
            }
            edit.apply()
        } catch (e: Exception) {
        }
    }

    // ---------- Storage helpers ----------

    // Returns the streak SharedPreferences file.
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // Returns the signed-in user's id, or "guest".
    private fun uid(): String = try {
        FirebaseAuth.getInstance().currentUser?.uid ?: "guest"
    } catch (e: Exception) {
        "guest"
    }

    // Key prefix shared by all of a user's streak days.
    private fun prefix(uid: String) = "streak_${uid}_"

    // Creates a strict date formatter; a new one each time since it is not thread-safe.
    private fun newFormat(): SimpleDateFormat =
        SimpleDateFormat(DATE_PATTERN, Locale.US).apply { isLenient = false }

    // Returns today at noon, which keeps day math safe across DST changes.
    private fun todayNoon(): Calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 12)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    // Parses a date string, returning null on failure.
    private fun parseDay(fmt: SimpleDateFormat, text: String): Date? = try {
        fmt.parse(text)
    } catch (e: Exception) {
        null
    }

    // True if the text is a real date in the exact expected format.
    private fun isValidDay(fmt: SimpleDateFormat, text: String): Boolean {
        if (text.length != DATE_LENGTH) return false
        val date = parseDay(fmt, text) ?: return false
        return fmt.format(date) == text
    }
}