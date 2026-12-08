package com.example.fit

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.WriteBatch
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList


// Syncs routines, streaks and today's progress between local stores and Firestore.
object CloudSync {
    // ---------- State ----------

    // Log tag for sync warnings.
    private const val TAG = "CloudSync"

    // Callbacks run on the main thread after cloud data is applied.
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    // Posts work to the main thread.
    private val mainHandler = Handler(Looper.getMainLooper())

    // User id whose cloud data was fully pulled; blocks repeat pulls.
    private var pulledFor: String? = null
    // User id with a pull in progress; blocks overlapping pulls.
    private var inFlightFor: String? = null

    // ---------- Listeners ----------

    // Registers a callback for when cloud data changes local state.
    fun addListener(l: () -> Unit) {
        listeners.add(l)
    }

    // Unregisters a change callback.
    fun removeListener(l: () -> Unit) {
        listeners.remove(l)
    }

    // Runs every listener on the main thread, logging any that throw.
    private fun notifyChanged() {
        onMain {
            for (l in listeners) {
                try {
                    l()
                } catch (e: Exception) {
                    Log.w(TAG, "listener failed", e)
                }
            }
        }
    }

    // ---------- Pull ----------

    // Starts a one-time server pull for the signed-in user unless done or running.
    fun pullIfNeeded(context: Context) {
        val appContext = context.applicationContext
        onMain {
            try {
                val uid = signedInUid() ?: return@onMain
                if (pulledFor == uid || inFlightFor == uid) return@onMain
                inFlightFor = uid

                userRef(uid).get(Source.SERVER)
                    .addOnSuccessListener { doc -> onMain { onUserDoc(appContext, uid, doc) } }
                    .addOnFailureListener { e ->
                        Log.w(TAG, "user document get failed", e)
                        onMain { release(uid) }
                    }
            } catch (e: Exception) {
                Log.w(TAG, "pullIfNeeded failed", e)
                inFlightFor = null
            }
        }
    }

    // First sync uploads local data; later syncs fetch routines, streak and today together.
    private fun onUserDoc(context: Context, uid: String, doc: DocumentSnapshot) {
        try {
            if (signedInUid() != uid) {
                release(uid)
                return
            }

            if (doc.getBoolean("syncInitialized") != true) {
                val (routines, active) = RoutineStore.savedForCloud()
                val streak = StreakStore.exportAll(context)
                val date = ProgressStore.todayKey()
                val checked = ProgressStore.exportToday(context)
                pushRoutines(uid, routines, emptyList(), active, streak, date, checked)
                pulledFor = uid
                release(uid)
                return
            }

            val activeId = doc.getString("activeRoutineId")
            val date = ProgressStore.todayKey()
            val ref = userRef(uid)
            val routinesTask = ref.collection("routines").orderBy("order").get(Source.SERVER)
            val streakTask = ref.collection("meta").document("streak").get(Source.SERVER)
            val daysTask = ref.collection("days").document(date).get(Source.SERVER)

            Tasks.whenAllComplete(routinesTask, streakTask, daysTask)
                .addOnCompleteListener {
                    onMain { onPulled(context, uid, activeId, date, routinesTask, streakTask, daysTask) }
                }
        } catch (e: Exception) {
            Log.w(TAG, "onUserDoc failed", e)
            release(uid)
        }
    }

    // Applies pulled data, backfills what the cloud lacks; partial failures retry next load.
    private fun onPulled(
        context: Context,
        uid: String,
        activeId: String?,
        date: String,
        routinesTask: Task<QuerySnapshot>,
        streakTask: Task<DocumentSnapshot>,
        daysTask: Task<DocumentSnapshot>
    ) {
        try {
            if (signedInUid() != uid) {
                release(uid)
                return
            }

            var allOk = true
            var applied = false
            var streakBackfill: Map<String, List<String>> = emptyMap()
            var checkedBackfill: Map<String, List<String>> = emptyMap()

            val routinesSnap = if (routinesTask.isSuccessful) routinesTask.result else null
            if (routinesSnap != null) {
                try {
                    RoutineStore.applyCloud(buildJson(routinesSnap.documents), activeId)
                    applied = true
                } catch (e: Exception) {
                    Log.w(TAG, "apply routines failed", e)
                    allOk = false
                }
            } else {
                Log.w(TAG, "routines get failed", routinesTask.exception)
                allOk = false
            }

            val streakDoc = if (streakTask.isSuccessful) streakTask.result else null
            if (streakDoc != null) {
                try {
                    if (streakDoc.exists()) {
                        StreakStore.applyCloud(context, toListMap(streakDoc.get("byDay")))
                        applied = true
                    } else {
                        streakBackfill = StreakStore.exportAll(context)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "apply streak failed", e)
                    allOk = false
                }
            } else {
                Log.w(TAG, "streak get failed", streakTask.exception)
                allOk = false
            }

            val daysDoc = if (daysTask.isSuccessful) daysTask.result else null
            if (daysDoc != null) {
                try {
                    if (daysDoc.exists()) {
                        ProgressStore.applyCloudToday(context, date, toListMap(daysDoc.get("checked")))
                        applied = true
                    } else {
                        checkedBackfill = ProgressStore.exportToday(context)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "apply today failed", e)
                    allOk = false
                }
            } else {
                Log.w(TAG, "today get failed", daysTask.exception)
                allOk = false
            }

            backfill(uid, streakBackfill, date, checkedBackfill)

            if (allOk) pulledFor = uid
            release(uid)
            if (applied) notifyChanged()
        } catch (e: Exception) {
            Log.w(TAG, "onPulled failed", e)
            release(uid)
        }
    }

    // Uploads local streak and today's checks that the cloud never received.
    private fun backfill(
        uid: String,
        streakByDay: Map<String, List<String>>,
        date: String,
        checked: Map<String, List<String>>
    ) {
        try {
            if (streakByDay.isEmpty() && checked.isEmpty()) return
            if (signedInUid() != uid) return
            val db = FirebaseFirestore.getInstance()
            val batch = db.batch()
            addLocalExtras(batch, db.collection("users").document(uid), streakByDay, date, checked)
            batch.commit().addOnFailureListener { e -> Log.w(TAG, "backfill failed", e) }
        } catch (e: Exception) {
            Log.w(TAG, "backfill failed", e)
        }
    }

    // Converts a Firestore map field into string keys with non-empty string lists.
    private fun toListMap(raw: Any?): Map<String, List<String>> {
        val result = LinkedHashMap<String, List<String>>()
        val map = raw as? Map<*, *> ?: return result
        for ((k, v) in map) {
            val key = k as? String ?: continue
            val list = (v as? List<*>)?.filterIsInstance<String>() ?: continue
            if (list.isNotEmpty()) result[key] = list
        }
        return result
    }

    // Builds RoutineStore JSON from routine documents, skipping malformed entries.
    private fun buildJson(docs: List<DocumentSnapshot>): String {
        val routineArr = JSONArray()
        for (doc in docs) {
            val name = doc.getString("name") ?: continue
            val workoutArr = JSONArray()
            val raw = doc.get("workouts") as? List<*>
            raw?.forEach { item ->
                val m = item as? Map<*, *> ?: return@forEach
                val wName = m["name"] as? String ?: return@forEach
                val group = m["muscleGroup"] as? String ?: return@forEach
                val sets = (m["sets"] as? Number)?.toInt() ?: return@forEach
                val reps = m["reps"] as? String ?: return@forEach
                val level = m["level"] as? String ?: return@forEach
                workoutArr.put(
                    JSONObject()
                        .put("name", wName)
                        .put("muscleGroup", group)
                        .put("sets", sets)
                        .put("reps", reps)
                        .put("level", level)
                )
            }
            routineArr.put(
                JSONObject()
                    .put("id", doc.id)
                    .put("name", name)
                    .put("workouts", workoutArr)
            )
        }
        return JSONObject().put("routines", routineArr).toString()
    }

    // ---------- Push ----------

    // Writes routines in one batch; onlyIds limits writes but "order" stays the list index.
    fun pushRoutines(
        uid: String,
        routines: List<Routine>,
        removedIds: List<String>,
        activeId: String?,
        streakByDay: Map<String, List<String>> = emptyMap(),
        checkedDate: String? = null,
        checked: Map<String, List<String>> = emptyMap(),
        onlyIds: Set<String>? = null
    ) {
        try {
            if (signedInUid() != uid) return

            val db = FirebaseFirestore.getInstance()
            val userRef = db.collection("users").document(uid)
            val routinesRef = userRef.collection("routines")
            val batch = db.batch()

            routines.forEachIndexed { index, r ->
                if (r.id.isBlank()) return@forEachIndexed
                if (onlyIds != null && r.id !in onlyIds) return@forEachIndexed
                batch.set(
                    routinesRef.document(r.id),
                    mapOf(
                        "name" to r.name,
                        "order" to index,
                        "workouts" to r.workouts.map {
                            mapOf(
                                "name" to it.name,
                                "muscleGroup" to it.muscleGroup,
                                "sets" to it.sets,
                                "reps" to it.reps,
                                "level" to it.level
                            )
                        }
                    )
                )
            }
            removedIds.filter { it.isNotBlank() }.forEach { batch.delete(routinesRef.document(it)) }

            batch.set(
                userRef,
                mapOf<String, Any>(
                    "activeRoutineId" to (activeId ?: FieldValue.delete()),
                    "syncInitialized" to true
                ),
                SetOptions.merge()
            )

            addLocalExtras(batch, userRef, streakByDay, checkedDate, checked)

            batch.commit().addOnFailureListener { e -> Log.w(TAG, "pushRoutines failed", e) }
        } catch (e: Exception) {
            Log.w(TAG, "pushRoutines failed", e)
        }
    }

    // Writes the active routine id, deleting the field when null.
    fun pushActive(uid: String, activeId: String?) {
        try {
            if (signedInUid() != uid) return
            userRef(uid)
                .set(
                    mapOf<String, Any>("activeRoutineId" to (activeId ?: FieldValue.delete())),
                    SetOptions.merge()
                )
                .addOnFailureListener { e -> Log.w(TAG, "pushActive failed", e) }
        } catch (e: Exception) {
            Log.w(TAG, "pushActive failed", e)
        }
    }

    // Writes today's checked exercises for one routine; an empty list deletes its entry.
    fun pushChecked(uid: String, date: String, routineId: String, names: List<String>) {
        try {
            if (signedInUid() != uid || date.isBlank() || routineId.isBlank()) return
            val value: Any = if (names.isEmpty()) FieldValue.delete() else names
            userRef(uid).collection("days").document(date)
                .set(
                    mapOf<String, Any>("checked" to mapOf(routineId to value)),
                    SetOptions.merge()
                )
                .addOnFailureListener { e -> Log.w(TAG, "pushChecked failed", e) }
        } catch (e: Exception) {
            Log.w(TAG, "pushChecked failed", e)
        }
    }

    // Writes one day's completed routine ids; an empty list deletes that day.
    fun pushStreakDay(uid: String, date: String, ids: List<String>) {
        try {
            if (signedInUid() != uid || date.isBlank()) return
            val value: Any = if (ids.isEmpty()) FieldValue.delete() else ids
            userRef(uid).collection("meta").document("streak")
                .set(
                    mapOf<String, Any>("byDay" to mapOf(date to value)),
                    SetOptions.merge()
                )
                .addOnFailureListener { e -> Log.w(TAG, "pushStreakDay failed", e) }
        } catch (e: Exception) {
            Log.w(TAG, "pushStreakDay failed", e)
        }
    }

    // Adds merged streak and checked-exercise writes to a batch when there is data.
    private fun addLocalExtras(
        batch: WriteBatch,
        userRef: DocumentReference,
        streakByDay: Map<String, List<String>>,
        checkedDate: String?,
        checked: Map<String, List<String>>
    ) {
        if (streakByDay.isNotEmpty()) {
            batch.set(
                userRef.collection("meta").document("streak"),
                mapOf("byDay" to streakByDay),
                SetOptions.merge()
            )
        }
        if (!checkedDate.isNullOrBlank() && checked.isNotEmpty()) {
            batch.set(
                userRef.collection("days").document(checkedDate),
                mapOf("checked" to checked),
                SetOptions.merge()
            )
        }
    }

    // ---------- Helpers ----------

    // Returns the Firestore document for a user.
    private fun userRef(uid: String) = FirebaseFirestore.getInstance().collection("users").document(uid)

    // Returns the signed-in user's id, or null if none or auth fails.
    private fun signedInUid(): String? = try {
        FirebaseAuth.getInstance().currentUser?.uid
    } catch (e: Exception) {
        null
    }

    // Clears the in-flight marker if it belongs to this user.
    private fun release(uid: String) {
        if (inFlightFor == uid) inFlightFor = null
    }

    // Runs the block now on the main thread, or posts it there.
    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }
}