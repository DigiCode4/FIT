package com.example.fit

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.auth.FirebaseAuth

class WorkoutProgram : AppCompatActivity() {

    private lateinit var cardEmpty: View
    private lateinit var cardRoutine: View
    private lateinit var tvRoutineName: TextView
    private lateinit var tvRoutineEmptyHint: TextView
    private val adapter = RoutineAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (FirebaseAuth.getInstance().currentUser == null) {
            val intent = Intent(this, MainActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
            return
        }

        setContentView(R.layout.activity_workout_program)
        RoutineStore.load(this)

        cardEmpty = findViewById(R.id.cardEmpty)
        cardRoutine = findViewById(R.id.cardRoutine)
        tvRoutineName = findViewById(R.id.tvRoutineName)
        tvRoutineEmptyHint = findViewById(R.id.tvRoutineEmptyHint)

        findViewById<RecyclerView>(R.id.rvWorkoutProgram).apply {
            layoutManager = LinearLayoutManager(this@WorkoutProgram)
            adapter = this@WorkoutProgram.adapter
        }

        findViewById<ImageView>(R.id.imgProfile).setOnClickListener {
            startActivity(Intent(this, UserProfile::class.java))
        }

        findViewById<Button>(R.id.btnCreateRoutine).setOnClickListener {
            if (RoutineStore.current != null) {
                AlertDialog.Builder(this)
                    .setTitle("Create a new routine?")
                    .setMessage("This replaces the routine shown now. Your last saved routine is only replaced when you press Save.")
                    .setPositiveButton("Continue") { _, _ -> showCreateDialog() }
                    .setNegativeButton("Cancel", null)
                    .show()
            } else {
                showCreateDialog()
            }
        }

        findViewById<Button>(R.id.btnAddSuggested).setOnClickListener {
            startActivity(Intent(this, SuggestedWorkouts::class.java))
        }

        findViewById<Button>(R.id.btnSave).setOnClickListener {
            val routine = RoutineStore.current ?: return@setOnClickListener
            if (routine.workouts.isEmpty()) {
                Toast.makeText(this, "Add at least 1 workout first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            RoutineStore.save(this)
            Toast.makeText(this, "\"${routine.name}\" saved", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnCancel).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Discard changes?")
                .setMessage("Unsaved changes to this routine will be lost.")
                .setPositiveButton("Discard") { _, _ ->
                    RoutineStore.cancel()
                    render()
                }
                .setNegativeButton("Keep editing", null)
                .show()
        }

        BottomNav.setup(this, WorkoutProgram::class.java)
    }

    // Refresh when coming back from Suggested Workouts
    override fun onResume() {
        super.onResume()
        if (::cardEmpty.isInitialized) render()
    }

    private fun showCreateDialog() {
        CreateRoutine(this) { name ->
            RoutineStore.create(name)
            render()
        }.show()
    }

    private fun render() {
        val routine = RoutineStore.current
        cardEmpty.visibility = if (routine == null) View.VISIBLE else View.GONE
        cardRoutine.visibility = if (routine == null) View.GONE else View.VISIBLE

        tvRoutineName.text = routine?.name.orEmpty()
        val workouts = routine?.workouts.orEmpty()
        tvRoutineEmptyHint.visibility = if (workouts.isEmpty()) View.VISIBLE else View.GONE
        adapter.submit(workouts)
    }

    private class RoutineAdapter : RecyclerView.Adapter<RoutineAdapter.VH>() {
        private var items: List<Workout> = emptyList()

        fun submit(list: List<Workout>) {
            items = list.toList()
            notifyDataSetChanged()
        }

        class VH(view: View) : RecyclerView.ViewHolder(view) {
            val muscle: TextView = view.findViewById(R.id.tvRowMuscle)
            val workout: TextView = view.findViewById(R.id.tvRowWorkout)
            val sets: TextView = view.findViewById(R.id.tvRowSets)
            val reps: TextView = view.findViewById(R.id.tvRowReps)
            val level: TextView = view.findViewById(R.id.tvRowLevel)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_routine_workout, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val w = items[position]
            holder.muscle.text = w.muscleGroup
            holder.workout.text = w.name
            holder.sets.text = w.sets.toString()
            holder.reps.text = w.reps
            holder.level.text = w.level
            holder.level.setTextColor(levelColor(w.level))
        }
    }
}
