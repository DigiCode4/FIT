package com.example.fit

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

// One exercise entry with its target sets, reps and difficulty level.
data class Workout(
    val name: String,
    val muscleGroup: String,
    val sets: Int,
    val reps: String,
    val level: String
)

// A named list of workouts with a stable unique id.
class Routine(
    var name: String,
    val workouts: MutableList<Workout> = mutableListOf(),
    val id: String = UUID.randomUUID().toString()
)

// Returns the display color for a difficulty level.
fun levelColor(level: String): Int = when (level) {
    "Beginner" -> Color.parseColor("#2196F3")
    "Amateur" -> Color.parseColor("#FF9800")
    "Pro" -> Color.parseColor("#E53935")
    else -> Color.WHITE
}

// Returns a sort rank for a difficulty level, unknown levels last.
fun levelRank(level: String): Int = when (level) {
    "Beginner" -> 0
    "Amateur" -> 1
    "Pro" -> 2
    else -> 3
}

// Built-in offline workout catalog plus its filter options.
object WorkoutCatalog {
    // ---------- Constants ----------

    // Filter label meaning "no muscle group filter".
    const val ALL_GROUPS = "All Muscle Groups"
    // Filter label meaning "no level filter".
    const val ALL_LEVELS = "All Levels"

    // ---------- Catalog ----------

    // Every built-in workout; must stay above the lists derived from it.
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

    // Muscle group filter options, derived from the catalog.
    val muscleGroups = listOf(ALL_GROUPS) + all.map { it.muscleGroup }.distinct()
    // Level filter options in difficulty order.
    val levels = listOf(ALL_LEVELS, "Beginner", "Amateur", "Pro")
}

// Holds the user's routines in memory, persists them locally and syncs them to the cloud.
object RoutineStore {
    // ---------- State ----------

    // SharedPreferences file that stores routines.
    private const val PREFS_NAME = "routine_store"

    // User id whose routines are currently loaded.
    private var loadedFor: String? = null
    // Prefs instance captured at load time for writes without a Context.
    private var prefsRef: SharedPreferences? = null

    // Last saved routines as JSON; the baseline for dirty checks and cancel.
    private var savedJson: String? = null

    // In-memory routines, including unsaved edits.
    private val routineList = mutableListOf<Routine>()
    // Id of the routine shown on the dashboard.
    private var activeId: String? = null

    // When true, active-routine changes are not pushed to the cloud.
    private var suppressCloudPush = false

    // Snapshot copy of all routines in display order.
    val routines: List<Routine>
        get() = routineList.toList()

    // The active routine, or the first one if the active id is missing.
    val current: Routine?
        get() = routineList.firstOrNull { it.id == activeId } ?: routineList.firstOrNull()

    // ---------- Loading ----------

    // Loads local routines for the signed-in user, then starts a cloud pull.
    fun load(context: Context) {
        loadLocal(context)
        CloudSync.pullIfNeeded(context)
    }

    // Reads routines and the active id from prefs once per user, migrating legacy data.
    private fun loadLocal(context: Context) {
        val owner = uid()
        if (loadedFor == owner) return

        val p = prefs(context)
        loadedFor = owner
        prefsRef = p
        routineList.clear()
        savedJson = null
        activeId = null

        var json = p.getString(routinesKey(owner), null)
        if (json == null) {
            val migrated = p.getString(legacyKey(owner), null)?.let { migrateLegacy(it) }
            if (migrated != null) {
                p.edit().putString(routinesKey(owner), migrated).apply()
                json = migrated
            }
        }

        savedJson = json
        routineList.addAll(parseRoutines(json))
        activeId = p.getString(activeKey(owner), null)
        withoutCloudPush { normalizeActive() }
    }

    // Converts the old single-routine JSON into the multi-routine format.
    private fun migrateLegacy(legacyJson: String): String? {
        val routine = try {
            parseRoutine(JSONObject(legacyJson))
        } catch (e: Exception) {
            null
        }
        return routine?.let { toJson(listOf(it)) }
    }

    // ---------- Editing ----------

    // Adds a new empty routine and makes it active.
    fun create(name: String) {
        val routine = Routine(name)
        routineList.add(routine)
        activeId = routine.id
        persistActive()
    }

    // Makes an existing routine active.
    fun setActive(id: String) {
        if (routineList.none { it.id == id }) return
        activeId = id
        persistActive()
    }

    // Falls back to the first routine when the active id no longer exists.
    private fun normalizeActive() {
        if (routineList.any { it.id == activeId }) return
        val fallback = routineList.firstOrNull()?.id
        if (fallback != activeId) {
            activeId = fallback
            persistActive()
        }
    }

    // Stores the active id locally and pushes it to the cloud unless suppressed.
    private fun persistActive() {
        val owner = loadedFor ?: return
        val p = prefsRef ?: return
        val edit = p.edit()
        val id = activeId
        if (id == null) edit.remove(activeKey(owner)) else edit.putString(activeKey(owner), id)
        edit.apply()
        if (!suppressCloudPush) CloudSync.pushActive(owner, id)
    }

    // Adds a workout to the active routine unless one with that name exists.
    fun addWorkout(workout: Workout): Boolean {
        val routine = current ?: return false
        if (routine.workouts.any { it.name == workout.name }) return false
        routine.workouts.add(workout)
        return true
    }

    // Removes a workout by name from the active routine.
    fun removeWorkout(name: String): Boolean {
        val id = current?.id ?: return false
        return removeWorkout(id, name)
    }

    // Removes a workout by name from the given routine.
    fun removeWorkout(routineId: String, name: String): Boolean {
        val routine = routineList.firstOrNull { it.id == routineId } ?: return false
        return routine.workouts.removeAll { it.name == name }
    }

    // Changes sets and reps of a workout in the active routine.
    fun updateWorkout(name: String, sets: Int, reps: String): Boolean {
        val id = current?.id ?: return false
        return updateWorkout(id, name, sets, reps)
    }

    // Changes sets and reps of a workout in the given routine; sets must be at least 1.
    fun updateWorkout(routineId: String, name: String, sets: Int, reps: String): Boolean {
        if (sets < 1) return false
        val routine = routineList.firstOrNull { it.id == routineId } ?: return false
        val index = routine.workouts.indexOfFirst { it.name == name }
        if (index == -1) return false
        routine.workouts[index] = routine.workouts[index].copy(sets = sets, reps = reps)
        return true
    }

    // Deletes a routine permanently and commits at once, since there is no global Save.
    fun deleteRoutine(id: String): Boolean {
        val removed = routineList.removeAll { it.id == id }
        if (!removed) return false
        normalizeActive()
        commitDelete(id)
        return true
    }

    // Removes a saved routine from prefs and cloud; re-pushes only routines that moved.
    private fun commitDelete(id: String) {
        val owner = loadedFor ?: return
        val oldSaved = parseRoutines(savedJson)
        if (oldSaved.none { it.id == id }) return

        val newSaved = oldSaved.filter { it.id != id }
        val oldIndex = oldSaved.withIndex().associate { it.value.id to it.index }
        val shifted = newSaved.withIndex()
            .filter { (i, r) -> oldIndex[r.id] != i }
            .map { it.value.id }
            .toSet()

        val json = toJson(newSaved)
        savedJson = json
        prefsRef?.edit()?.putString(routinesKey(owner), json)?.apply()

        CloudSync.pushRoutines(owner, newSaved, listOf(id), activeId, onlyIds = shifted)
    }

    // ---------- Save and cancel ----------

    // True if the routine is new or differs from its saved version.
    fun isDirty(id: String): Boolean {
        val local = routineList.firstOrNull { it.id == id } ?: return false
        val saved = parseRoutines(savedJson).firstOrNull { it.id == id } ?: return true
        return routineToJson(local).toString() != routineToJson(saved).toString()
    }

    // Saves only this routine, pushing it plus reordered ones; others' edits stay unsaved.
    fun saveRoutine(context: Context, id: String): Boolean {
        val owner = loadedFor ?: return false
        val local = routineList.firstOrNull { it.id == id } ?: return false
        if (local.workouts.isEmpty()) return false

        val oldSaved = parseRoutines(savedJson)
        val savedById = oldSaved.associateBy { it.id }
        val snapshot = Routine(local.name, local.workouts.toMutableList(), local.id)

        val newSaved = mutableListOf<Routine>()
        routineList.forEach { r ->
            if (r.id == id) newSaved.add(snapshot)
            else savedById[r.id]?.let { newSaved.add(it) }
        }
        oldSaved.forEach { r -> if (newSaved.none { it.id == r.id }) newSaved.add(r) }

        val oldIndex = oldSaved.withIndex().associate { it.value.id to it.index }
        val changed = newSaved.withIndex()
            .filter { (i, r) -> r.id == id || oldIndex[r.id] != i }
            .map { it.value.id }
            .toSet()

        val json = toJson(newSaved)
        savedJson = json
        prefs(context).edit().putString(routinesKey(owner), json).apply()

        CloudSync.pushRoutines(owner, newSaved, emptyList(), activeId, onlyIds = changed)
        return true
    }

    // Removes a new routine or reverts an existing one to its saved version.
    fun cancelRoutine(id: String) {
        val index = routineList.indexOfFirst { it.id == id }
        if (index == -1) return
        val saved = parseRoutines(savedJson).firstOrNull { it.id == id }
        if (saved == null) {
            routineList.removeAt(index)
            normalizeActive()
        } else {
            routineList[index] = saved
        }
    }

    // Saves all routines locally and pushes them, deleting ones removed since the last save.
    fun save(context: Context) {
        val owner = loadedFor ?: return

        val previousIds = parseRoutines(savedJson).map { it.id }
        val currentIds = routineList.map { it.id }.toSet()

        val json = toJson(routineList)
        savedJson = json
        prefs(context).edit().putString(routinesKey(owner), json).apply()

        CloudSync.pushRoutines(
            owner,
            routineList.toList(),
            previousIds.filter { it !in currentIds },
            activeId
        )
    }

    // Discards all unsaved edits by reloading the saved routines.
    fun cancel() {
        routineList.clear()
        routineList.addAll(parseRoutines(savedJson))
        normalizeActive()
    }

    // ---------- Cloud sync ----------

    // Returns the saved routines and a valid active id for the first cloud upload.
    fun savedForCloud(): Pair<List<Routine>, String?> {
        val owner = loadedFor ?: return Pair(emptyList(), null)
        val saved = parseRoutines(savedJson)
        val stored = prefsRef?.getString(activeKey(owner), null)
        return Pair(saved, stored?.takeIf { id -> saved.any { it.id == id } })
    }

    // Applies cloud routines but keeps dirty local ones; dirty ids are read before overwrite.
    fun applyCloud(json: String?, activeId: String?) {
        val owner = loadedFor ?: return
        if (owner != FirebaseAuth.getInstance().currentUser?.uid) return
        val p = prefsRef ?: return

        val cloudJson = json ?: toJson(emptyList())

        val dirtyIds = routineList.filter { isDirty(it.id) }.map { it.id }.toSet()

        val edit = p.edit().putString(routinesKey(owner), cloudJson)
        if (activeId == null) edit.remove(activeKey(owner)) else edit.putString(activeKey(owner), activeId)
        edit.apply()
        savedJson = cloudJson

        if (dirtyIds.isEmpty()) {
            routineList.clear()
            routineList.addAll(parseRoutines(cloudJson))
            this.activeId = activeId
            withoutCloudPush { normalizeActive() }
        } else {
            val localById = routineList.associateBy { it.id }
            val merged = mutableListOf<Routine>()
            parseRoutines(cloudJson).forEach { c ->
                merged.add(if (c.id in dirtyIds) localById.getValue(c.id) else c)
            }
            routineList
                .filter { it.id in dirtyIds && merged.none { m -> m.id == it.id } }
                .forEach { merged.add(it) }
            routineList.clear()
            routineList.addAll(merged)
            withoutCloudPush { normalizeActive() }
        }
    }

    // Runs the block with cloud pushes of the active id turned off.
    private inline fun withoutCloudPush(block: () -> Unit) {
        suppressCloudPush = true
        try {
            block()
        } finally {
            suppressCloudPush = false
        }
    }

    // ---------- Storage helpers ----------

    // Returns the signed-in user's id, or "guest".
    private fun uid() = FirebaseAuth.getInstance().currentUser?.uid ?: "guest"

    // Returns the routine SharedPreferences file.
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // Prefs key for a user's routines JSON.
    private fun routinesKey(uid: String) = "routines_$uid"
    // Prefs key for a user's old single-routine JSON.
    private fun legacyKey(uid: String) = "routine_$uid"
    // Prefs key for a user's active routine id.
    private fun activeKey(uid: String) = "active_routine_$uid"

    // Serializes one routine and its workouts to a JSON object.
    private fun routineToJson(r: Routine): JSONObject {
        val workoutArr = JSONArray()
        r.workouts.forEach {
            workoutArr.put(
                JSONObject()
                    .put("name", it.name)
                    .put("muscleGroup", it.muscleGroup)
                    .put("sets", it.sets)
                    .put("reps", it.reps)
                    .put("level", it.level)
            )
        }
        return JSONObject()
            .put("id", r.id)
            .put("name", r.name)
            .put("workouts", workoutArr)
    }

    // Serializes a routine list to the stored JSON string.
    private fun toJson(routines: List<Routine>): String {
        val routineArr = JSONArray()
        routines.forEach { routineArr.put(routineToJson(it)) }
        return JSONObject().put("routines", routineArr).toString()
    }

    // Parses stored JSON into routines, giving duplicate ids a fresh id.
    private fun parseRoutines(json: String?): List<Routine> {
        if (json == null) return emptyList()
        val arr: JSONArray? = try {
            JSONObject(json).optJSONArray("routines")
        } catch (e: Exception) {
            null
        }
        if (arr == null) return emptyList()

        val result = mutableListOf<Routine>()
        val seenIds = mutableSetOf<String>()
        for (i in 0 until arr.length()) {
            val parsed = parseRoutine(arr.optJSONObject(i)) ?: continue
            val routine = if (seenIds.contains(parsed.id)) Routine(parsed.name, parsed.workouts) else parsed
            seenIds.add(routine.id)
            result.add(routine)
        }
        return result
    }

    // Parses one routine, skipping invalid or duplicate-named workouts.
    private fun parseRoutine(obj: JSONObject?): Routine? {
        if (obj == null) return null
        return try {
            val id = obj.optString("id", "").ifBlank { UUID.randomUUID().toString() }
            val routine = Routine(obj.getString("name"), id = id)
            val arr = obj.optJSONArray("workouts")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val w = parseWorkout(arr.optJSONObject(i)) ?: continue
                    if (routine.workouts.none { it.name == w.name }) routine.workouts.add(w)
                }
            }
            routine
        } catch (e: Exception) {
            null
        }
    }

    // Parses one workout, returning null when fields are missing or sets is below 1.
    private fun parseWorkout(obj: JSONObject?): Workout? {
        if (obj == null) return null
        return try {
            val w = Workout(
                obj.getString("name"),
                obj.getString("muscleGroup"),
                obj.getInt("sets"),
                obj.getString("reps"),
                obj.getString("level")
            )
            if (w.sets < 1) null else w
        } catch (e: Exception) {
            null
        }
    }
}