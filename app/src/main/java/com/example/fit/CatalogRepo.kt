package com.example.fit

import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore

// Loads the workout catalog from Firestore, falling back to the built-in offline list.
object CatalogRepo {
    // ---------- State ----------

    // Log tag for catalog warnings.
    private const val TAG = "CatalogRepo"
    // Firestore collection that holds the catalog.
    private const val COLLECTION = "workoutCatalog"

    // Fixed display order for known muscle groups.
    private val GROUP_ORDER = listOf("Chest", "Back", "Legs", "Shoulders", "Arms", "Core")
    // Posts results to the main thread.
    private val mainHandler = Handler(Looper.getMainLooper())

    // ---------- Loading ----------

    // Fetches the catalog and delivers it on the main thread, or the offline list on failure.
    fun loadCatalog(onResult: (List<Workout>) -> Unit) {
        try {
            FirebaseFirestore.getInstance()
                .collection(COLLECTION)
                .get()
                .addOnSuccessListener { snapshot ->
                    val list = snapshot.documents.mapNotNull { toWorkout(it) }
                    deliver(if (list.isEmpty()) WorkoutCatalog.all else list, onResult)
                }
                .addOnFailureListener { e ->
                    Log.w(TAG, "Catalog fetch failed, using offline catalog", e)
                    deliver(WorkoutCatalog.all, onResult)
                }
        } catch (e: Exception) {
            Log.w(TAG, "Catalog fetch could not start, using offline catalog", e)
            deliver(WorkoutCatalog.all, onResult)
        }
    }

    // Converts a catalog document to a Workout, or null if any field is missing or invalid.
    private fun toWorkout(doc: DocumentSnapshot): Workout? = try {
        val name = (doc.get("name") as? String)?.trim()
        val group = (doc.get("muscleGroup") as? String)?.trim()
        val reps = (doc.get("reps") as? String)?.trim()
        val level = (doc.get("level") as? String)?.trim()
        val setsNum = doc.get("sets") as? Number

        if (name.isNullOrEmpty() || group.isNullOrEmpty() || reps.isNullOrEmpty() ||
            level.isNullOrEmpty() || setsNum == null
        ) {
            null
        } else {
            val d = setsNum.toDouble()
            if (d.isNaN() || d.isInfinite() || d % 1.0 != 0.0 || d < 1) null
            else Workout(name, group, d.toInt(), reps, level)
        }
    } catch (e: Exception) {
        null
    }

    // Invokes the callback on the main thread.
    private fun deliver(result: List<Workout>, onResult: (List<Workout>) -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) onResult(result)
        else mainHandler.post { onResult(result) }
    }

    // ---------- Display ----------

    // Groups by muscle in fixed order, unknown groups last; sorts by level then name.
    fun groupForDisplay(list: List<Workout>): List<Pair<String, List<Workout>>> {
        val byGroup = list.groupBy { it.muscleGroup }
        val known = GROUP_ORDER.filter { it in byGroup }
        val unknown = byGroup.keys
            .filter { it !in GROUP_ORDER }
            .sortedWith(String.CASE_INSENSITIVE_ORDER.thenComparing(naturalOrder()))
        val workoutOrder = compareBy<Workout> { levelRank(it.level) }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            .thenBy { it.name }
        return (known + unknown).map { group ->
            group to byGroup.getValue(group).sortedWith(workoutOrder)
        }
    }

    // ---------- Seeding ----------

    // Uploads the built-in catalog to Firestore, one document per workout name.
    fun seedCatalog() {
        val db = FirebaseFirestore.getInstance()
        val batch = db.batch()
        WorkoutCatalog.all.forEach { w ->
            batch.set(
                db.collection(COLLECTION).document(w.name),
                mapOf(
                    "name" to w.name,
                    "muscleGroup" to w.muscleGroup,
                    "sets" to w.sets,
                    "reps" to w.reps,
                    "level" to w.level
                )
            )
        }
        batch.commit()
            .addOnSuccessListener { Log.i(TAG, "Seeded ${WorkoutCatalog.all.size} workouts") }
            .addOnFailureListener { e -> Log.w(TAG, "Seeding failed", e) }
    }
}