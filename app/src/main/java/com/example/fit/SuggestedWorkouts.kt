package com.example.fit

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.auth.FirebaseAuth

class SuggestedWorkouts : AppCompatActivity() {

    private lateinit var spMuscleGroup: Spinner
    private lateinit var spLevel: Spinner
    private lateinit var tvNoResults: TextView
    private lateinit var adapter: SuggestionAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (FirebaseAuth.getInstance().currentUser == null) {
            val intent = Intent(this, MainActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
            return
        }

        setContentView(R.layout.activity_suggested_workouts)
        RoutineStore.load(this)

        spMuscleGroup = findViewById(R.id.spMuscleGroup)
        spLevel = findViewById(R.id.spLevel)
        tvNoResults = findViewById(R.id.tvNoResults)

        adapter = SuggestionAdapter { workout -> addToRoutine(workout) }
        findViewById<RecyclerView>(R.id.rvMuscleGroups).apply {
            layoutManager = LinearLayoutManager(this@SuggestedWorkouts)
            adapter = this@SuggestedWorkouts.adapter
        }

        spMuscleGroup.adapter = darkAdapter(WorkoutCatalog.muscleGroups)
        spLevel.adapter = darkAdapter(WorkoutCatalog.levels)

        val onFilterChanged = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = applyFilter()
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        spMuscleGroup.onItemSelectedListener = onFilterChanged
        spLevel.onItemSelectedListener = onFilterChanged

        findViewById<ImageView>(R.id.imgProfile).setOnClickListener {
            startActivity(Intent(this, UserProfile::class.java))
        }

        applyFilter()

        BottomNav.setup(this, SuggestedWorkouts::class.java)
    }

    private fun applyFilter() {
        val group = spMuscleGroup.selectedItem as? String ?: WorkoutCatalog.ALL_GROUPS
        val level = spLevel.selectedItem as? String ?: WorkoutCatalog.ALL_LEVELS

        val filtered = WorkoutCatalog.all.filter {
            (group == WorkoutCatalog.ALL_GROUPS || it.muscleGroup == group) &&
                (level == WorkoutCatalog.ALL_LEVELS || it.level == level)
        }
        adapter.submit(filtered)
        tvNoResults.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun addToRoutine(workout: Workout) {
        val routine = RoutineStore.current
        when {
            routine == null ->
                Toast.makeText(this, "Create a routine first in Workout Program", Toast.LENGTH_SHORT).show()
            !RoutineStore.addWorkout(workout) ->
                Toast.makeText(this, "${workout.name} is already in ${routine.name}", Toast.LENGTH_SHORT).show()
            else ->
                Toast.makeText(this, "Added ${workout.name} to ${routine.name}", Toast.LENGTH_SHORT).show()
        }
    }

    /** White text on the dark screen, dark dropdown list. */
    private fun darkAdapter(items: List<String>): ArrayAdapter<String> =
        object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items) {
            init {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }

            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                (super.getView(position, convertView, parent) as TextView).apply {
                    setTextColor(Color.WHITE)
                    textSize = 14f
                }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View =
                (super.getDropDownView(position, convertView, parent) as TextView).apply {
                    setTextColor(Color.WHITE)
                    setBackgroundColor(Color.parseColor("#2A3238"))
                }
        }

    private class SuggestionAdapter(
        private val onAdd: (Workout) -> Unit
    ) : RecyclerView.Adapter<SuggestionAdapter.VH>() {

        private var items: List<Workout> = emptyList()
        private val expanded = mutableSetOf<String>()

        fun submit(list: List<Workout>) {
            items = list
            notifyDataSetChanged()
        }

        class VH(view: View) : RecyclerView.ViewHolder(view) {
            val name: TextView = view.findViewById(R.id.tvWorkoutName)
            val toggle: Button = view.findViewById(R.id.btnToggle)
            val details: View = view.findViewById(R.id.layoutDetails)
            val sets: TextView = view.findViewById(R.id.tvSets)
            val reps: TextView = view.findViewById(R.id.tvReps)
            val muscle: TextView = view.findViewById(R.id.tvMuscleGroup)
            val level: TextView = view.findViewById(R.id.tvLevel)
            val add: Button = view.findViewById(R.id.btnAddWorkout)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_suggested_workout, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val w = items[position]
            val open = w.name in expanded

            holder.name.text = w.name
            holder.muscle.text = w.muscleGroup
            holder.level.text = w.level
            holder.level.setTextColor(levelColor(w.level))
            holder.sets.text = w.sets.toString()
            holder.reps.text = w.reps

            holder.details.visibility = if (open) View.VISIBLE else View.GONE
            holder.toggle.text = if (open) "Hide" else "Show"

            holder.toggle.setOnClickListener {
                val pos = holder.adapterPosition
                if (pos == RecyclerView.NO_POSITION) return@setOnClickListener
                val key = items[pos].name
                if (!expanded.remove(key)) expanded.add(key)
                notifyItemChanged(pos)
            }
            holder.add.setOnClickListener { onAdd(w) }
        }
    }
}
