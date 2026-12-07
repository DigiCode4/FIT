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
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.auth.FirebaseAuth

data class MuscleGroupSection(val name: String, val workouts: List<Workout>)

class SuggestedWorkouts : AppCompatActivity() {

    private lateinit var spLevel: Spinner
    private lateinit var tvNoResults: TextView
    private lateinit var tvAddingTo: TextView
    private lateinit var tvAddedCount: TextView
    private lateinit var groupAdapter: GroupAdapter

    private var allWorkouts: List<Workout> = emptyList()
    private var loaded = false

    // Blocks a second confirm dialog on rapid double taps.
    private var confirming = false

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

        spLevel = findViewById(R.id.spLevel)
        tvNoResults = findViewById(R.id.tvNoResults)
        tvAddingTo = findViewById(R.id.tvAddingTo)
        tvAddedCount = findViewById(R.id.tvAddedCount)

        groupAdapter = GroupAdapter { workout -> addToRoutine(workout) }
        findViewById<RecyclerView>(R.id.rvMuscleGroups).apply {
            layoutManager = LinearLayoutManager(this@SuggestedWorkouts)
            adapter = groupAdapter
        }

        spLevel.adapter = darkAdapter(listOf(WorkoutCatalog.ALL_LEVELS))

        spLevel.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = applyFilter()
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        findViewById<ImageView>(R.id.imgProfile).setOnClickListener {
            startActivity(Intent(this, UserProfile::class.java))
        }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        CatalogRepo.loadCatalog { list ->
            if (isFinishing || isDestroyed) return@loadCatalog
            allWorkouts = list
            loaded = true
            setSpinnerItems(
                spLevel,
                listOf(WorkoutCatalog.ALL_LEVELS) +
                        list.map { it.level }.distinct().sortedWith(compareBy({ levelRank(it) }, { it }))
            )
            applyFilter()
        }

        BottomNav.setup(this, SuggestedWorkouts::class.java)
    }

    override fun onResume() {
        super.onResume()
        if (::tvAddingTo.isInitialized) updateAddingTo()
        findViewById<ImageView>(R.id.imgProfile)?.let { ProfilePhoto.load(it) }
    }

    private fun updateAddingTo() {
        val name = RoutineStore.current?.name
        tvAddingTo.text =
            if (name != null) "Adding to: $name"
            else "No routine yet - create one in Workout Program"
        updateAddedCount()
    }

    private fun updateAddedCount() {
        val count = RoutineStore.current?.workouts?.size ?: 0
        tvAddedCount.text = if (count == 1) "1 workout added" else "$count workouts added"
    }

    private val cloudListener: () -> Unit = {
        if (!isFinishing && ::tvAddingTo.isInitialized) updateAddingTo()
    }

    override fun onStart() {
        super.onStart()
        CloudSync.addListener(cloudListener)
    }

    override fun onStop() {
        super.onStop()
        CloudSync.removeListener(cloudListener)
    }

    private fun setSpinnerItems(spinner: Spinner, items: List<String>) {
        val previous = spinner.selectedItem as? String
        spinner.adapter = darkAdapter(items)
        val index = items.indexOf(previous)
        if (index >= 0) spinner.setSelection(index)
    }

    private fun applyFilter() {
        if (!loaded) return

        val level = spLevel.selectedItem as? String ?: WorkoutCatalog.ALL_LEVELS

        val filtered = allWorkouts.filter {
            level == WorkoutCatalog.ALL_LEVELS || it.level == level
        }
        val sections = CatalogRepo.groupForDisplay(filtered)
            .map { (name, workouts) -> MuscleGroupSection(name, workouts) }

        groupAdapter.submit(sections)
        tvNoResults.visibility = if (sections.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun addToRoutine(workout: Workout) {
        if (confirming || isFinishing) return

        val routine = RoutineStore.current
        if (routine == null) {
            Toast.makeText(this, "Create a routine first in Workout Program", Toast.LENGTH_SHORT).show()
            return
        }
        // Checked before the dialog: addWorkout() mutates the routine.
        if (routine.workouts.any { it.name == workout.name }) {
            Toast.makeText(this, "${workout.name} is already in ${routine.name}", Toast.LENGTH_SHORT).show()
            return
        }

        confirming = true
        AlertDialog.Builder(this)
            .setTitle("Add workout")
            .setMessage("Add \"${workout.name}\" to \"${routine.name}\"?")
            .setPositiveButton("Add") { _, _ -> confirmAdd(workout, routine) }
            .setNegativeButton("Cancel", null)
            .setOnDismissListener { confirming = false }
            .show()
    }

    private fun confirmAdd(workout: Workout, routine: Routine) {
        val target = RoutineStore.current
        when {
            target == null || target.id != routine.id ->
                Toast.makeText(this, "Active routine changed. Please try again.", Toast.LENGTH_SHORT).show()
            !RoutineStore.addWorkout(workout) ->
                Toast.makeText(this, "${workout.name} is already in ${routine.name}", Toast.LENGTH_SHORT).show()
            else -> {
                updateAddedCount()
                Toast.makeText(this, "Added ${workout.name} to ${routine.name}", Toast.LENGTH_SHORT).show()
            }
        }
    }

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

    private class GroupAdapter(
        private val onAdd: (Workout) -> Unit
    ) : RecyclerView.Adapter<GroupAdapter.VH>() {

        private var items: List<MuscleGroupSection> = emptyList()

        private val expandedGroups = mutableSetOf<String>()
        private val expandedDetails = mutableSetOf<String>()

        fun submit(list: List<MuscleGroupSection>) {
            items = list
            notifyDataSetChanged()
        }

        class VH(view: View) : RecyclerView.ViewHolder(view) {
            val name: TextView = view.findViewById(R.id.txtMuscleGroup)
            val count: TextView = view.findViewById(R.id.txtExerciseCount)
            val toggle: Button = view.findViewById(R.id.btnShowList)
            val container: LinearLayout = view.findViewById(R.id.exerciseContainer)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_muscle_group, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val section = items[position]
            val n = section.workouts.size

            holder.name.text = section.name
            holder.count.text = if (n == 1) "1 Exercise" else "$n Exercises"
            bindExpansion(holder, section)

            holder.toggle.setOnClickListener {
                val pos = holder.adapterPosition
                if (pos == RecyclerView.NO_POSITION) return@setOnClickListener
                val current = items[pos]
                if (!expandedGroups.remove(current.name)) expandedGroups.add(current.name)
                bindExpansion(holder, current)
            }
        }

        private fun bindExpansion(holder: VH, section: MuscleGroupSection) {
            val open = section.name in expandedGroups
            holder.toggle.text = if (open) "Hide List" else "Show List"
            holder.container.removeAllViews()

            if (open) {
                val inflater = LayoutInflater.from(holder.container.context)
                section.workouts.forEach { workout ->
                    val card = inflater.inflate(R.layout.item_suggested_workout, holder.container, false)
                    bindExercise(card, workout)
                    holder.container.addView(card)
                }
                holder.container.visibility = View.VISIBLE
            } else {
                holder.container.visibility = View.GONE
            }
        }

        private fun bindExercise(card: View, w: Workout) {
            val name: TextView = card.findViewById(R.id.tvWorkoutName)
            val toggle: Button = card.findViewById(R.id.btnToggle)
            val details: View = card.findViewById(R.id.layoutDetails)
            val sets: TextView = card.findViewById(R.id.tvSets)
            val reps: TextView = card.findViewById(R.id.tvReps)
            val muscle: TextView = card.findViewById(R.id.tvMuscleGroup)
            val level: TextView = card.findViewById(R.id.tvLevel)
            val add: Button = card.findViewById(R.id.btnAddWorkout)

            name.text = w.name
            muscle.text = w.muscleGroup
            level.text = w.level
            level.setTextColor(levelColor(w.level))
            sets.text = w.sets.toString()
            reps.text = w.reps

            val open = w.name in expandedDetails
            details.visibility = if (open) View.VISIBLE else View.GONE
            toggle.text = if (open) "Hide" else "Show"

            toggle.setOnClickListener {
                val nowOpen = if (expandedDetails.remove(w.name)) {
                    false
                } else {
                    expandedDetails.add(w.name)
                    true
                }
                details.visibility = if (nowOpen) View.VISIBLE else View.GONE
                toggle.text = if (nowOpen) "Hide" else "Show"
            }
            add.setOnClickListener { onAdd(w) }
        }
    }
}