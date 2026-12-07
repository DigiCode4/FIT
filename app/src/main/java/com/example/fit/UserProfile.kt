package com.example.fit

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Locale

class UserProfile : AppCompatActivity() {

    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()
    private fun confirmLogout() {
        AlertDialog.Builder(this)
            .setTitle("Log out")
            .setMessage("Are you sure you want to log out?")
            .setPositiveButton("Log out") { _, _ ->
                auth.signOut()
                goToLogin()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        workoutsExpanded = savedInstanceState?.getBoolean(STATE_WORKOUTS_EXPANDED) ?: false

        if (auth.currentUser == null) {
            goToLogin()
            return
        }

        enableEdgeToEdge()
        setContentView(R.layout.activity_user_profile)
        RoutineStore.load(this)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        findViewById<Button>(R.id.btnLogout).setOnClickListener {
            confirmLogout()
        }

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, userSettings::class.java))
        }
        findViewById<Button>(R.id.btnEditMeasurement).setOnClickListener {
            startActivity(Intent(this, addMeasure::class.java))
        }
        findViewById<View>(R.id.workoutHeader).setOnClickListener { toggleWorkouts() }

        show(ID_NAME, "Loading...")
        show(ID_EMAIL, auth.currentUser?.email ?: "—")
        show(ID_CONTACT, "—")
        show(ID_BIRTHDAY, "—")
        show(ID_WEIGHT, "Weight: —")
        show(ID_HEIGHT, "Height: —")
        show(ID_BMI, "BMI: —")
        show(ID_AGE, "Age: —")
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_WORKOUTS_EXPANDED, workoutsExpanded)
    }

    override fun onResume() {
        super.onResume()

        val current = StreakStore.currentStreak(this)
        val best = StreakStore.bestStreak(this)
        show(ID_STREAK, "Streaks : $current" + if (best > current) " (best $best)" else "")

        findViewById<ImageView>(R.id.imgProfile)?.let { ProfilePhoto.load(it) }

        renderWorkouts()
        loadAchievements()

        val uid = auth.currentUser?.uid ?: return
        loadProfile(uid)
    }

    private fun loadProfile(uid: String) {
        db.collection("users").document(uid).get()
            .addOnSuccessListener { doc ->
                if (!doc.exists()) {
                    show(ID_NAME, "Profile not found")
                    return@addOnSuccessListener
                }

                val first = doc.getString("firstName").orEmpty()
                val last = doc.getString("lastName").orEmpty()
                val fullName = "$first $last".trim()
                show(ID_NAME, if (fullName.isEmpty()) "—" else fullName)

                show(ID_EMAIL, doc.getString("email") ?: auth.currentUser?.email ?: "—")
                show(ID_CONTACT, doc.getString("contact") ?: "—")
                show(ID_BIRTHDAY, doc.getString("birthday") ?: "—")

                val w = doc.getDouble("weight")
                val h = doc.getDouble("height")
                val b = doc.getDouble("bmi")
                show(ID_WEIGHT, if (w != null) "Weight: ${fmt2(w)} kg" else "Weight: —")
                show(ID_HEIGHT, if (h != null) "Height: ${fmt2(h)} cm" else "Height: —")
                show(ID_BMI, if (b != null) "BMI: ${fmt2(b)}" else "BMI: —")

                val age = ProfileValidation.ageFromBirthday(doc.getString("birthday").orEmpty())
                show(ID_AGE, if (age != null) "Age: $age" else "Age: —")
            }
            .addOnFailureListener { e ->
                Log.w(TAG, "loadProfile failed", e)
                show(ID_NAME, "Couldn't load profile")
                Toast.makeText(this, "Could not load profile: ${e.message}", Toast.LENGTH_LONG).show()
            }
    }

    private fun show(idName: String, text: String) {
        val id = resources.getIdentifier(idName, "id", packageName)
        if (id == 0) {
            Log.w(TAG, "No view with id '$idName' in activity_user_profile.xml, skipping")
            return
        }
        findViewById<TextView>(id)?.text = text
    }

    private fun goToLogin() {
        val intent = Intent(this, MainActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }

    // ---------- helpers ----------

    private var achSeq = 0
    private var workoutsExpanded = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // Same limit as the input filter: always 2 decimals, capped at 999.99 (older larger values are capped)
    private fun fmt2(v: Double) = String.format(Locale.US, "%.2f", v.coerceIn(0.0, 999.99))

    private fun label(text: String, sp: Float, color: String, bold: Boolean = false, topDp: Int = 0) =
        TextView(this).apply {
            this.text = text
            textSize = sp
            setTextColor(Color.parseColor(color))
            if (bold) setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(topDp) }
        }

    // ---------- Achievements ----------

    private fun cell(value: String, weight: Float, g: Int) = TextView(this).apply {
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
        text = value
        gravity = g
        textSize = 14f
        setTextColor(Color.WHITE)
    }

    private fun achievementRow(name: String, maxSet: String, maxRep: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(dp(6), dp(6), dp(6), dp(6))
        addView(cell(name, 2f, Gravity.START))
        addView(cell(maxSet, 1f, Gravity.CENTER))
        addView(cell(maxRep, 1f, Gravity.CENTER))
    }

    private fun loadAchievements() {
        val seq = ++achSeq
        FitRepo.recentSets()
            .addOnSuccessListener { snap ->
                if (seq != achSeq) return@addOnSuccessListener
                val stats = snap.documents.mapNotNull { d ->
                    val session = d.get("sessionId")?.toString() ?: return@mapNotNull null
                    val reps = d.getLong("reps")?.toInt() ?: return@mapNotNull null
                    session to reps
                }
                renderAchievements(stats)
            }
            .addOnFailureListener { e ->
                if (seq != achSeq) return@addOnFailureListener
                Log.w(TAG, "recentSets failed", e)
                renderAchievements(emptyList())
            }
    }

    private fun renderAchievements(stats: List<Pair<String, Int>>) { // (sessionId, reps)
        val box = findViewById<LinearLayout>(R.id.llAchievementRows) ?: return
        box.removeAllViews()

        if (stats.isNotEmpty()) {
            val maxSet = stats.groupingBy { it.first }.eachCount().values.maxOrNull() ?: 0
            val maxRep = stats.maxOf { it.second }
            box.addView(achievementRow("All Workouts", maxSet.toString(), maxRep.toString()))
        }
        val best = StreakStore.bestStreak(this)
        if (best > 0) box.addView(achievementRow("Best Streak: $best", "—", "—"))

        if (box.childCount == 0) {
            box.addView(label("No achievements yet", 14f, "#8A8F94").apply {
                setPadding(dp(6), dp(6), dp(6), dp(6))
            })
        }
    }

    // ---------- Workouts ----------

    private fun renderWorkouts() {
        val card = findViewById<ConstraintLayout>(R.id.workoutEmptyCard) ?: return

        // current is null only when there are no routines (it falls back to the first routine)
        val routine = RoutineStore.current
        val empty = routine == null

        val emptyVis = if (empty) View.VISIBLE else View.GONE
        val routineVis = if (empty) View.GONE else View.VISIBLE
        findViewById<View>(R.id.imgWorkout)?.visibility = emptyVis
        findViewById<View>(R.id.tvNoWorkouts)?.visibility = emptyVis
        findViewById<View>(R.id.workoutHeader)?.visibility = routineVis
        // GONE shadows collapse to a point at the card's bottom edge, so measurementCard
        // (constrained below workoutShadow2) still sits directly under the card.
        findViewById<View>(R.id.workoutShadow1)?.visibility = emptyVis
        findViewById<View>(R.id.workoutShadow2)?.visibility = emptyVis

        (card.layoutParams as? ConstraintLayout.LayoutParams)?.let {
            it.matchConstraintPercentWidth = if (empty) 0.64f else 0.9f
            card.layoutParams = it
        }
        // The 118dp minimum only belongs to the empty state; a collapsed card is just the header.
        card.minHeight = if (empty) dp(118) else 0

        val rows = findViewById<LinearLayout>(R.id.llWorkoutRows)
        rows?.removeAllViews()

        if (routine == null) {
            rows?.visibility = View.GONE
            return
        }

        findViewById<TextView>(R.id.tvActiveRoutine)?.text = routine.name
        val count = routine.workouts.size
        findViewById<TextView>(R.id.tvActiveMeta)?.text = when (count) {
            0 -> "No exercises"
            1 -> "1 exercise"
            else -> "$count exercises"
        }

        if (routine.workouts.isEmpty()) {
            rows?.addView(label("No workouts yet", 12f, "#8A8F94"))
        } else {
            routine.workouts.forEachIndexed { i, w ->
                rows?.addView(
                    label("${w.name}  ${w.sets} x ${w.reps}", 12f, "#FFFFFF", topDp = if (i == 0) 0 else 2)
                )
            }
        }

        applyWorkoutsExpanded(animate = false)
    }

    private fun toggleWorkouts() {
        workoutsExpanded = !workoutsExpanded
        applyWorkoutsExpanded(animate = true)
    }

    private fun applyWorkoutsExpanded(animate: Boolean) {
        val card = findViewById<ConstraintLayout>(R.id.workoutEmptyCard) ?: return
        val rows = findViewById<View>(R.id.llWorkoutRows) ?: return
        val chevron = findViewById<View>(R.id.imgWorkoutChevron)
        val header = findViewById<View>(R.id.workoutHeader)
        val targetRotation = if (workoutsExpanded) 180f else 0f

        if (animate) {
            // Animate from the scroll content so the card's growth and the views below it move smoothly.
            TransitionManager.beginDelayedTransition(
                (card.parent as? ViewGroup) ?: card,
                AutoTransition().setDuration(200L)
            )
            chevron?.animate()?.rotation(targetRotation)?.setDuration(200L)?.start()
        } else {
            chevron?.animate()?.cancel()
            chevron?.rotation = targetRotation
        }

        rows.visibility = if (workoutsExpanded) View.VISIBLE else View.GONE
        header?.contentDescription = if (workoutsExpanded) "Collapse workouts" else "Expand workouts"
    }

    companion object {
        private const val TAG = "UserProfile"
        private const val STATE_WORKOUTS_EXPANDED = "workoutsExpanded"

        private const val ID_NAME = "tvName"
        private const val ID_EMAIL = "tvEmail"
        private const val ID_CONTACT = "tvContact"
        private const val ID_BIRTHDAY = "tvBirthday"
        private const val ID_STREAK = "tvStreak"

        private const val ID_WEIGHT = "tvWeight"
        private const val ID_HEIGHT = "tvHeight"
        private const val ID_BMI = "tvBmi"
        private const val ID_AGE = "tvAge"
    }

    private fun refreshStreak() {
        val current = StreakStore.currentStreak(this)
        val best = StreakStore.bestStreak(this)
        show(ID_STREAK, "Streaks : $current" + if (best > current) " (best $best)" else "")
    }
}