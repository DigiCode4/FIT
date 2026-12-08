package com.example.fit

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object ProgressStore {

    private const val PREFS_NAME = "progress_store"
    private const val DATE_PATTERN = "yyyy-MM-dd"
    private const val DATE_LENGTH = 10
    private const val KEEP_DAYS = 7


    fun todayKey(): String = newFormat().format(Date())

    fun isDone(context: Context, routineId: String, exerciseName: String): Boolean = try {
        exerciseName in doneSet(context, routineId)
    } catch (e: Exception) {
        false
    }

    private fun doneSet(context: Context, routineId: String): Set<String> =
        prefs(context).getStringSet(key(uid(), routineId, todayKey()), null) ?: emptySet()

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

    fun doneCount(context: Context, routine: Routine): Int = try {
        val done = doneSet(context, routine.id)
        routine.workouts.count { it.name in done }
    } catch (e: Exception) {
        0
    }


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

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun uid(): String = try {
        FirebaseAuth.getInstance().currentUser?.uid ?: "guest"
    } catch (e: Exception) {
        "guest"
    }

    private fun newFormat(): SimpleDateFormat =
        SimpleDateFormat(DATE_PATTERN, Locale.US).apply { isLenient = false }

    private fun prefix(uid: String) = "progress_${uid}_"

    private fun key(uid: String, routineId: String, date: String) =
        "${prefix(uid)}${routineId}_$date"

    private fun isValidDate(fmt: SimpleDateFormat, text: String): Boolean = try {
        val date = fmt.parse(text)
        date != null && fmt.format(date) == text
    } catch (e: Exception) {
        false
    }

    private fun parseKey(
        key: String,
        prefix: String,
        fmt: SimpleDateFormat
    ): Pair<String, String>? {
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