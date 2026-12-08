package com.example.fit

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth

// Home screen showing the active routine's checklist, progress and streak.
class Dashboard : AppCompatActivity() {

    // ---------- Properties ----------

    private lateinit var tvWorkoutDay: TextView
    private lateinit var btnPrevDay: ImageView
    private lateinit var btnNextDay: ImageView
    private lateinit var tvWorkoutProgress: TextView
    private lateinit var pbWorkoutProgress: ProgressBar
    private lateinit var exerciseTable: TableLayout
    private lateinit var ivFlame: ImageView
    private lateinit var tvStreakCount: TextView

    // Re-renders the screen when cloud data arrives.
    private val cloudListener: () -> Unit = {
        if (!isFinishing && ::exerciseTable.isInitialized) render()
    }

    // ---------- Lifecycle ----------

    // Redirects signed-out users, loads routines and wires the views.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (FirebaseAuth.getInstance().currentUser == null) {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
            finish()
            return
        }

        enableEdgeToEdge()
        setContentView(R.layout.activity_dashboard)

        RoutineStore.load(this)

        tvWorkoutDay = findViewById(R.id.tvWorkoutDay)
        btnPrevDay = findViewById(R.id.btnPrevDay)
        btnNextDay = findViewById(R.id.btnNextDay)
        tvWorkoutProgress = findViewById(R.id.tvWorkoutProgress)
        pbWorkoutProgress = findViewById(R.id.pbWorkoutProgress)
        exerciseTable = findViewById(R.id.exerciseTable)
        ivFlame = findViewById(R.id.ivFlame)
        tvStreakCount = findViewById(R.id.tvStreakCount)

        findViewById<ImageView>(R.id.btnProfile).setOnClickListener {
            startActivity(Intent(this, UserProfile::class.java))
        }

        btnPrevDay.setOnClickListener { switchDay(-1) }
        btnNextDay.setOnClickListener { switchDay(1) }

        BottomNav.setup(this, Dashboard::class.java)
    }

    // Starts listening for cloud sync updates.
    override fun onStart() {
        super.onStart()
        CloudSync.addListener(cloudListener)
    }

    // Redraws the screen and reloads the profile photo.
    override fun onResume() {
        super.onResume()
        if (isFinishing) return
        render()
        ProfilePhoto.load(findViewById(R.id.btnProfile))
    }

    // Stops listening for cloud sync updates.
    override fun onStop() {
        super.onStop()
        CloudSync.removeListener(cloudListener)
    }

    // ---------- User actions ----------

    // Moves the active routine forward or back, wrapping around the list.
    private fun switchDay(step: Int) {
        val routines = RoutineStore.routines
        if (routines.size < 2) return
        val index = routines.indexOfFirst { it.id == RoutineStore.current?.id }.coerceAtLeast(0)
        val target = routines[(index + step + routines.size) % routines.size]
        RoutineStore.setActive(target.id)
        render()
    }

    // ---------- Rendering ----------

    // Redraws the routine checklist and the streak.
    private fun render() {
        renderRoutine()
        refreshStreak()
    }

    // Builds the active routine's rows; checkboxes update progress and the streak.
    private fun renderRoutine() {
        val routines = RoutineStore.routines
        val routine = RoutineStore.current

        val arrowVisibility = if (routines.size >= 2) View.VISIBLE else View.INVISIBLE
        btnPrevDay.visibility = arrowVisibility
        btnNextDay.visibility = arrowVisibility

        if (exerciseTable.childCount > 1) {
            exerciseTable.removeViews(1, exerciseTable.childCount - 1)
        }

        if (routine == null) {
            tvWorkoutDay.text = "No routine"
            setProgressVisible(false)
            addMessageRow("No routine yet. Create one in Workout Program.")
            return
        }

        tvWorkoutDay.text = if (routines.size > 1) {
            val position = routines.indexOfFirst { it.id == routine.id } + 1
            "${routine.name} ($position/${routines.size})"
        } else {
            routine.name
        }

        if (routine.workouts.isEmpty()) {
            setProgressVisible(false)
            addMessageRow("This routine has no workouts yet.")
            return
        }

        setProgressVisible(true)
        updateProgress(routine)

        routine.workouts.forEach { workout ->
            val row = layoutInflater.inflate(R.layout.item_dashboard_exercise, exerciseTable, false)
            row.findViewById<TextView>(R.id.tvExerciseName).text = workout.name
            row.findViewById<TextView>(R.id.tvExerciseSets).text = "${workout.sets} x ${workout.reps}"

            val checkBox = row.findViewById<CheckBox>(R.id.cbExercise)
            checkBox.isChecked = ProgressStore.isDone(this, routine.id, workout.name)
            checkBox.setOnCheckedChangeListener { _, checked ->
                ProgressStore.setDone(this, routine.id, workout.name, checked)
                updateProgress(routine)
                StreakStore.setRoutineComplete(this, routine.id, isComplete(routine))
                refreshStreak()
            }
            exerciseTable.addView(row)
        }

        if (isComplete(routine)) {
            StreakStore.setRoutineComplete(this, routine.id, true)
        }
    }

    // Updates the progress bar and the done counter text.
    private fun updateProgress(routine: Routine) {
        val total = routine.workouts.size
        val done = ProgressStore.doneCount(this, routine)
        pbWorkoutProgress.max = total
        pbWorkoutProgress.progress = done
        tvWorkoutProgress.text =
            if (total > 0 && done >= total) "Workout complete!" else "$done/$total done"
    }

    // Shows the current streak and tints the flame when today is done.
    private fun refreshStreak() {
        tvStreakCount.text = StreakStore.currentStreak(this).toString()
        val color = if (StreakStore.isTodayDone(this)) "#00E5FF" else "#6B7280"
        ivFlame.imageTintList = ColorStateList.valueOf(Color.parseColor(color))
    }

    // Shows or hides the progress text and bar.
    private fun setProgressVisible(visible: Boolean) {
        val v = if (visible) View.VISIBLE else View.GONE
        tvWorkoutProgress.visibility = v
        pbWorkoutProgress.visibility = v
    }

    // Adds a full-width message row to the exercise table.
    private fun addMessageRow(message: String) {
        val text = TextView(this).apply {
            this.text = message
            setTextColor(Color.parseColor("#D1D5DB"))
            textSize = 15f
            setPadding(0, (8 * resources.displayMetrics.density).toInt(), 0, 0)
        }
        val row = TableRow(this)
        row.addView(
            text,
            TableRow.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { span = 3 }
        )
        exerciseTable.addView(row)

    }

    // ---------- Data helpers ----------

    // True if every workout in the routine is checked off today.
    private fun isComplete(routine: Routine): Boolean {
        val total = routine.workouts.size
        return total > 0 && ProgressStore.doneCount(this, routine) >= total
    }
}