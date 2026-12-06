package com.example.fit

import android.content.Context
import android.graphics.Color
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONArray
import org.json.JSONObject

data class Workout(
    val name: String,
    val muscleGroup: String,
    val sets: Int,
    val reps: String,
    val level: String
)

class Routine(var name: String, val workouts: MutableList<Workout> = mutableListOf())

fun levelColor(level: String): Int = when (level) {
    "Beginner" -> Color.parseColor("#2196F3")
    "Amateur" -> Color.parseColor("#FF9800")
    "Pro" -> Color.parseColor("#E53935")
    else -> Color.WHITE
}

/** Built-in suggestions shown on the Suggested Workouts screen. */
object WorkoutCatalog {
    val all = listOf(
        Workout("Push-Ups", "Chest", 2, "10-12", "Beginner"),
        Workout("Dumbbell Bench Press", "Chest", 3, "10-12", "Beginner"),
        Workout("Barbell Bench Press", "Chest", 3, "6-8", "Amateur"),
        Workout("Incline Bench Press", "Chest", 3, "6-8", "Amateur"),
        Workout("Weighted Dips", "Chest", 3, "6-10", "Pro"),
        Workout("Lat Pulldown", "Back", 3, "10-12", "Beginner"),
        Workout("Pull Ups", "Back", 3, "6-8", "Amateur"),
        Workout("Barbell Row", "Back", 3, "6-8", "Amateur"),
        Workout("Weighted Pull Ups", "Back", 4, "4-6", "Pro"),
        Workout("Bodyweight Squats", "Legs", 3, "12-15", "Beginner"),
        Workout("Barbell Squat", "Legs", 4, "6-8", "Amateur"),
        Workout("Pistol Squats", "Legs", 3, "5-8", "Pro"),
        Workout("Dumbbell Shoulder Press", "Shoulders", 3, "10-12", "Beginner"),
        Workout("Overhead Press", "Shoulders", 3, "6-8", "Amateur"),
        Workout("Handstand Push-Ups", "Shoulders", 3, "4-6", "Pro"),
        Workout("Bicep Curls", "Arms", 3, "10-12", "Beginner"),
        Workout("Tricep Dips", "Arms", 3, "8-10", "Amateur"),
        Workout("Plank", "Core", 3, "30-45s", "Beginner"),
        Workout("Hanging Leg Raises", "Core", 3, "8-12", "Amateur"),
        Workout("Ab Wheel Rollout", "Core", 3, "6-10", "Pro")
    )

    const val ALL_GROUPS = "All Muscle Groups"
    const val ALL_LEVELS = "All Levels"

    val muscleGroups = listOf(ALL_GROUPS) + all.map { it.muscleGroup }.distinct()
    val levels = listOf(ALL_LEVELS, "Beginner", "Amateur", "Pro")
}

/**
 * Holds the routine being edited (shared by Workout Program and Suggested Workouts).
 * Only Save writes it to the phone; Cancel goes back to the last saved version.
 */
object RoutineStore {
    private var loadedFor: String? = null
    private var savedJson: String? = null

    var current: Routine? = null
        private set

    private fun uid() = FirebaseAuth.getInstance().currentUser?.uid ?: "guest"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("routine_store", Context.MODE_PRIVATE)

    fun load(context: Context) {
        val id = uid()
        if (loadedFor == id) return
        loadedFor = id
        savedJson = prefs(context).getString("routine_$id", null)
        current = savedJson?.let { fromJson(it) }
    }

    fun create(name: String) {
        current = Routine(name)
    }

    /** Returns false if there is no routine or the workout is already in it. */
    fun addWorkout(workout: Workout): Boolean {
        val routine = current ?: return false
        if (routine.workouts.any { it.name == workout.name }) return false
        routine.workouts.add(workout)
        return true
    }

    fun save(context: Context) {
        val routine = current ?: return
        val json = toJson(routine)
        savedJson = json
        prefs(context).edit().putString("routine_${uid()}", json).apply()
    }

    fun cancel() {
        current = savedJson?.let { fromJson(it) }
    }

    private fun toJson(routine: Routine): String {
        val arr = JSONArray()
        routine.workouts.forEach {
            arr.put(
                JSONObject()
                    .put("name", it.name)
                    .put("muscleGroup", it.muscleGroup)
                    .put("sets", it.sets)
                    .put("reps", it.reps)
                    .put("level", it.level)
            )
        }
        return JSONObject().put("name", routine.name).put("workouts", arr).toString()
    }

    private fun fromJson(json: String): Routine? = try {
        val obj = JSONObject(json)
        val routine = Routine(obj.getString("name"))
        val arr = obj.getJSONArray("workouts")
        for (i in 0 until arr.length()) {
            val w = arr.getJSONObject(i)
            routine.workouts.add(
                Workout(
                    w.getString("name"),
                    w.getString("muscleGroup"),
                    w.getInt("sets"),
                    w.getString("reps"),
                    w.getString("level")
                )
            )
        }
        routine
    } catch (e: Exception) {
        null
    }
}
