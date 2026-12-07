package com.example.fit

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Workout(
    val name: String,
    val muscleGroup: String,
    val sets: Int,
    val reps: String,
    val level: String
)

class Routine(
    var name: String,
    val workouts: MutableList<Workout> = mutableListOf(),
    val id: String = UUID.randomUUID().toString()
)

fun levelColor(level: String): Int = when (level) {
    "Beginner" -> Color.parseColor("#2196F3")
    "Amateur" -> Color.parseColor("#FF9800")
    "Pro" -> Color.parseColor("#E53935")
    else -> Color.WHITE
}

fun levelRank(level: String): Int = when (level) {
    "Beginner" -> 0
    "Amateur" -> 1
    "Pro" -> 2
    else -> 3
}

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

object RoutineStore {
    private const val PREFS_NAME = "routine_store"

    private var loadedFor: String? = null
    private var prefsRef: SharedPreferences? = null

    private var savedJson: String? = null

    private val routineList = mutableListOf<Routine>()
    private var activeId: String? = null

    private var suppressCloudPush = false

    val routines: List<Routine>
        get() = routineList.toList()

    val current: Routine?
        get() = routineList.firstOrNull { it.id == activeId } ?: routineList.firstOrNull()

    private fun uid() = FirebaseAuth.getInstance().currentUser?.uid ?: "guest"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun routinesKey(uid: String) = "routines_$uid"
    private fun legacyKey(uid: String) = "routine_$uid"
    private fun activeKey(uid: String) = "active_routine_$uid"

    fun load(context: Context) {
        loadLocal(context)
        CloudSync.pullIfNeeded(context)
    }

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

    fun create(name: String) {
        val routine = Routine(name)
        routineList.add(routine)
        activeId = routine.id
        persistActive()
    }

    fun setActive(id: String) {
        if (routineList.none { it.id == id }) return
        activeId = id
        persistActive()
    }

    /**
     * Deleting is permanent and committed immediately (prefs, savedJson and cloud),
     * because there is no global Save any more.
     */
    fun deleteRoutine(id: String): Boolean {
        val removed = routineList.removeAll { it.id == id }
        if (!removed) return false
        normalizeActive()
        commitDelete(id)
        return true
    }

    private fun commitDelete(id: String) {
        val owner = loadedFor ?: return
        val oldSaved = parseRoutines(savedJson)
        if (oldSaved.none { it.id == id }) return // never saved: nothing stored locally or in the cloud

        val newSaved = oldSaved.filter { it.id != id }
        val oldIndex = oldSaved.withIndex().associate { it.value.id to it.index }
        // Routines after the deleted one shift up; re-push only those so "order" stays consistent.
        val shifted = newSaved.withIndex()
            .filter { (i, r) -> oldIndex[r.id] != i }
            .map { it.value.id }
            .toSet()

        val json = toJson(newSaved)
        savedJson = json
        prefsRef?.edit()?.putString(routinesKey(owner), json)?.apply()

        CloudSync.pushRoutines(owner, newSaved, listOf(id), activeId, onlyIds = shifted)
    }

    fun addWorkout(workout: Workout): Boolean {
        val routine = current ?: return false
        if (routine.workouts.any { it.name == workout.name }) return false
        routine.workouts.add(workout)
        return true
    }

    fun removeWorkout(name: String): Boolean {
        val id = current?.id ?: return false
        return removeWorkout(id, name)
    }

    fun removeWorkout(routineId: String, name: String): Boolean {
        val routine = routineList.firstOrNull { it.id == routineId } ?: return false
        return routine.workouts.removeAll { it.name == name }
    }

    fun updateWorkout(name: String, sets: Int, reps: String): Boolean {
        val id = current?.id ?: return false
        return updateWorkout(id, name, sets, reps)
    }

    fun updateWorkout(routineId: String, name: String, sets: Int, reps: String): Boolean {
        if (sets < 1) return false
        val routine = routineList.firstOrNull { it.id == routineId } ?: return false
        val index = routine.workouts.indexOfFirst { it.name == name }
        if (index == -1) return false
        routine.workouts[index] = routine.workouts[index].copy(sets = sets, reps = reps)
        return true
    }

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

    fun cancel() {
        routineList.clear()
        routineList.addAll(parseRoutines(savedJson))
        normalizeActive()
    }

    /** True if the routine is new (not in savedJson) or differs from its saved version. */
    fun isDirty(id: String): Boolean {
        val local = routineList.firstOrNull { it.id == id } ?: return false
        val saved = parseRoutines(savedJson).firstOrNull { it.id == id } ?: return true
        return routineToJson(local).toString() != routineToJson(saved).toString()
    }

    /**
     * Saves ONLY this routine into savedJson/prefs and pushes only it (plus any routine whose
     * "order" index changed). Other routines' unsaved edits stay unsaved; nothing is deleted.
     */
    fun saveRoutine(context: Context, id: String): Boolean {
        val owner = loadedFor ?: return false
        val local = routineList.firstOrNull { it.id == id } ?: return false
        if (local.workouts.isEmpty()) return false

        val oldSaved = parseRoutines(savedJson)
        val savedById = oldSaved.associateBy { it.id }
        val snapshot = Routine(local.name, local.workouts.toMutableList(), local.id)

        // Saved list follows the on-screen order; unsaved routines are left out.
        val newSaved = mutableListOf<Routine>()
        routineList.forEach { r ->
            if (r.id == id) newSaved.add(snapshot)
            else savedById[r.id]?.let { newSaved.add(it) }
        }
        // Saved routines that are not in memory (e.g. added from another device) are kept.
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

    /** New routine: removed. Existing routine: reverted to its saved version. Others untouched. */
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

    fun savedForCloud(): Pair<List<Routine>, String?> {
        val owner = loadedFor ?: return Pair(emptyList(), null)
        val saved = parseRoutines(savedJson)
        val stored = prefsRef?.getString(activeKey(owner), null)
        return Pair(saved, stored?.takeIf { id -> saved.any { it.id == id } })
    }

    fun applyCloud(json: String?, activeId: String?) {
        val owner = loadedFor ?: return
        if (owner != FirebaseAuth.getInstance().currentUser?.uid) return
        val p = prefsRef ?: return

        val cloudJson = json ?: toJson(emptyList())

        // Per-routine guard: only routines that are new or edited since the last save are protected.
        // Must be computed BEFORE savedJson is overwritten below.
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
            // New, unsaved local routines are not in the cloud: keep them.
            routineList
                .filter { it.id in dirtyIds && merged.none { m -> m.id == it.id } }
                .forEach { merged.add(it) }
            routineList.clear()
            routineList.addAll(merged)
            withoutCloudPush { normalizeActive() }
        }
    }

    private inline fun withoutCloudPush(block: () -> Unit) {
        suppressCloudPush = true
        try {
            block()
        } finally {
            suppressCloudPush = false
        }
    }

    private fun normalizeActive() {
        if (routineList.any { it.id == activeId }) return
        val fallback = routineList.firstOrNull()?.id
        if (fallback != activeId) {
            activeId = fallback
            persistActive()
        }
    }

    private fun persistActive() {
        val owner = loadedFor ?: return
        val p = prefsRef ?: return
        val edit = p.edit()
        val id = activeId
        if (id == null) edit.remove(activeKey(owner)) else edit.putString(activeKey(owner), id)
        edit.apply()
        if (!suppressCloudPush) CloudSync.pushActive(owner, id)
    }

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

    private fun toJson(routines: List<Routine>): String {
        val routineArr = JSONArray()
        routines.forEach { routineArr.put(routineToJson(it)) }
        return JSONObject().put("routines", routineArr).toString()
    }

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

    private fun migrateLegacy(legacyJson: String): String? {
        val routine = try {
            parseRoutine(JSONObject(legacyJson))
        } catch (e: Exception) {
            null
        }
        return routine?.let { toJson(listOf(it)) }
    }
}