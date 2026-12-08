package com.example.fit

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// Tracks which exercises are checked off today, per user and routine.
object ProgressStore {
    // ---------- Constants ----------

    // SharedPreferences file that stores progress.
    private const val PREFS_NAME = "progress_store"
    // Date format used in keys and cloud documents.
    private const val DATE_PATTERN = "yyyy-MM-dd"
    // Length of a formatted date, used to split keys.
    private const val DATE_LENGTH = 10
    // Days of local history kept before old entries are pruned.
    private const val KEEP_DAYS = 7

    // ---------- Today's progress ----------

    // Returns today's date as a key string.
    fun todayKey(): String = newFormat().format(Date())

    // True if the exercise is checked off today in the routine.
    fun isDone(context: Context, routineId: String, exerciseName: String): Boolean = try {
        exerciseName in doneSet(context, routineId)
    } catch (e: Exception) {
        false
    }

    // Returns today's checked exercise names for a routine.
    private fun doneSet(context: Context, routineId: String): Set<String> =
        prefs(context).getStringSet(key(uid(), routineId, todayKey()), null) ?: emptySet()

    // Checks or unchecks an exercise for today and pushes the routine's list to the cloud.
    fun setDone(context: Context, routineId: String, exerciseName: String, done: Boolean) {
        try {
            val owner = uid()
            val date = todayKey()
            val k = key(owner, routineId, date)
            val p = prefs(context)
            val updated = HashSet<String>(p.getStringSet(k, null) ?: emptySet())
            if (done) updated.add(exerciseName) else updated.remove(exerciseName)
            val edit = p.edit()
            if (updated.isEmpty()) edit.remove(k) else edit.putStringSet(k, updated)
            edit.apply()

            CloudSync.pushChecked(owner, date, routineId, updated.toList())
        } catch (e: Exception) {
        }
    }

    // Counts the routine's workouts that are checked off today.
    fun doneCount(context: Context, routine: Routine): Int = try {
        val done = doneSet(context, routine.id)
        routine.workouts.count { it.name in done }
    } catch (e: Exception) {
        0
    }

    // ---------- Cloud sync ----------

    // Returns today's checked exercises for every routine of the current user.
    fun exportToday(context: Context): Map<String, List<String>> = try {
        val prefix = prefix(uid())
        val today = todayKey()
        val fmt = newFormat()
        val result = LinkedHashMap<String, List<String>>()
        for ((k, v) in prefs(context).all) {
            val (routineId, date) = parseKey(k, prefix, fmt) ?: continue
            if (date != today) continue
            val names = (v as? Set<*>)?.filterIsInstance<String>() ?: continue
            if (names.isNotEmpty()) result[routineId] = names
        }
        result
    } catch (e: Exception) {
        emptyMap()
    }

    // Replaces the day's checks with cloud data and prunes entries older than KEEP_DAYS.
    fun applyCloudToday(context: Context, date: String, checked: Map<String, List<String>>) {
        try {
            val fmt = newFormat()
            if (!isValidDate(fmt, date)) return

            val owner = uid()
            val prefix = prefix(owner)
            val cutoff = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 12)
                add(Calendar.DAY_OF_YEAR, -KEEP_DAYS)
            }.let { fmt.format(it.time) }

            val p = prefs(context)
            val edit = p.edit()
            for (k in p.all.keys) {
                val (_, keyDate) = parseKey(k, prefix, fmt) ?: continue
                if (keyDate == date || keyDate < cutoff) edit.remove(k)
            }
            for ((routineId, names) in checked) {
                val clean = names.filter { it.isNotBlank() }
                if (routineId.isBlank() || clean.isEmpty()) continue
                edit.putStringSet(key(owner, routineId, date), HashSet(clean))
            }
            edit.apply()
        } catch (e: Exception) {
        }
    }

    // ---------- Storage helpers ----------

    // Returns the progress SharedPreferences file.
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // Returns the signed-in user's id, or "guest".
    private fun uid(): String = try {
        FirebaseAuth.getInstance().currentUser?.uid ?: "guest"
    } catch (e: Exception) {
        "guest"
    }

    // Creates a strict date formatter; a new one each time since it is not thread-safe.
    private fun newFormat(): SimpleDateFormat =
        SimpleDateFormat(DATE_PATTERN, Locale.US).apply { isLenient = false }

    // Key prefix shared by all of a user's progress entries.
    private fun prefix(uid: String) = "progress_${uid}_"

    // Builds the prefs key for one routine on one date.
    private fun key(uid: String, routineId: String, date: String) = "${prefix(uid)}${routineId}_$date"

    // True if the text is a real date in the exact expected format.
    private fun isValidDate(fmt: SimpleDateFormat, text: String): Boolean = try {
        val date = fmt.parse(text)
        date != null && fmt.format(date) == text
    } catch (e: Exception) {
        false
    }

    // Splits a progress key into routine id and date, or returns null if it does not match.
    private fun parseKey(key: String, prefix: String, fmt: SimpleDateFormat): Pair<String, String>? {
        if (!key.startsWith(prefix)) return null
        val rest = key.substring(prefix.length)
        if (rest.length < DATE_LENGTH + 2) return null
        val sep = rest.length - DATE_LENGTH - 1
        if (rest[sep] != '_') return null
        val routineId = rest.substring(0, sep)
        val date = rest.substring(sep + 1)
        if (routineId.isEmpty() || !isValidDate(fmt, date)) return null
        return Pair(routineId, date)
    }
}