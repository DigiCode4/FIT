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

// One muscle group heading with the workouts listed under it.
data class MuscleGroupSection(val name: String, val workouts: List<Workout>)

// Screen that browses the workout catalog and adds workouts to the active routine.
class SuggestedWorkouts : AppCompatActivity() {

    // ---------- Properties ----------

    private lateinit var spLevel: Spinner
    private lateinit var tvNoResults: TextView
    private lateinit var tvAddingTo: TextView
    private lateinit var tvAddedCount: TextView
    // Adapter for the collapsible muscle group list.
    private lateinit var groupAdapter: GroupAdapter

    // Full catalog as loaded, before the level filter.
    private var allWorkouts: List<Workout> = emptyList()
    // True once the catalog has arrived; filtering waits for it.
    private var loaded = false

    // Blocks a second confirm dialog on rapid double taps.
    private var confirming = false

    // Refreshes the target routine label when cloud data changes.
    private val cloudListener: () -> Unit = {
        if (!isFinishing && ::tvAddingTo.isInitialized) updateAddingTo()
    }

    // ---------- Lifecycle ----------

    // Redirects signed-out users, wires the views and loads the catalog.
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

    // Starts listening for cloud sync updates.
    override fun onStart() {
        super.onStart()
        CloudSync.addListener(cloudListener)
    }

    // Refreshes the target routine label and the profile photo.
    override fun onResume() {
        super.onResume()
        if (::tvAddingTo.isInitialized) updateAddingTo()
        findViewById<ImageView>(R.id.imgProfile)?.let { ProfilePhoto.load(it) }
    }

    // Stops listening for cloud sync updates.
    override fun onStop() {
        super.onStop()
        CloudSync.removeListener(cloudListener)
    }

    // ---------- User actions ----------

    // Asks to confirm adding a workout; duplicates are checked first since adding mutates.
    private fun addToRoutine(workout: Workout) {
        if (confirming || isFinishing) return

        val routine = RoutineStore.current
        if (routine == null) {
            Toast.makeText(this, "Create a routine first in Workout Program", Toast.LENGTH_SHORT).show()
            return
        }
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

    // Adds the workout if the active routine is unchanged, then reports the result.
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

    // ---------- Rendering ----------

    // Shows which routine workouts will be added to, plus its workout count.
    private fun updateAddingTo() {
        val name = RoutineStore.current?.name
        tvAddingTo.text =
            if (name != null) "Adding to: $name"
            else "No routine yet - create one in Workout Program"
        updateAddedCount()
    }

    // Shows how many workouts the active routine holds.
    private fun updateAddedCount() {
        val count = RoutineStore.current?.workouts?.size ?: 0
        tvAddedCount.text = if (count == 1) "1 workout added" else "$count workouts added"
    }

    // Filters the catalog by the selected level and shows it grouped by muscle.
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

    // Replaces spinner items while keeping the previous selection when it still exists.
    private fun setSpinnerItems(spinner: Spinner, items: List<String>) {
        val previous = spinner.selectedItem as? String
        spinner.adapter = darkAdapter(items)
        val index = items.indexOf(previous)
        if (index >= 0) spinner.setSelection(index)
    }

    // Builds a spinner adapter with white text on the dark theme.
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

    // ---------- Nested classes ----------

    // Lists muscle groups that expand into workout cards with how-to details.
    private class GroupAdapter(
        private val onAdd: (Workout) -> Unit
    ) : RecyclerView.Adapter<GroupAdapter.VH>() {

        // ---------- State ----------

        // Sections currently shown.
        private var items: List<MuscleGroupSection> = emptyList()

        // Names of muscle groups whose workout list is open.
        private val expandedGroups = mutableSetOf<String>()
        // Names of workouts whose how-to details are open.
        private val expandedDetails = mutableSetOf<String>()

        // ---------- Binding ----------

        // Replaces the sections and redraws the list.
        fun submit(list: List<MuscleGroupSection>) {
            items = list
            notifyDataSetChanged()
        }

        // Inflates a muscle group row.
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_muscle_group, parent, false))

        // Returns the number of sections.
        override fun getItemCount() = items.size

        // Fills a group row and wires its show/hide toggle.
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

        // Shows or hides a group's workout cards based on its expanded state.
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

        // Fills one workout card and wires its details toggle and add button.
        private fun bindExercise(card: View, w: Workout) {
            val name: TextView = card.findViewById(R.id.tvWorkoutName)
            val toggle: Button = card.findViewById(R.id.btnToggle)
            val details: View = card.findViewById(R.id.layoutDetails)
            val tvHowTo: TextView = card.findViewById(R.id.tvHowTo)
            val muscle: TextView = card.findViewById(R.id.tvMuscleGroup)
            val level: TextView = card.findViewById(R.id.tvLevel)
            val add: Button = card.findViewById(R.id.btnAddWorkout)

            name.text = w.name
            muscle.text = w.muscleGroup
            level.text = w.level
            level.setTextColor(levelColor(w.level))
            tvHowTo.text = howTo(w.name)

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

        // ---------- Exercise guides ----------

        // How-to steps per exercise; add an entry for every new catalog exercise.
        private val WORKOUT_GUIDES = mapOf(
            "Push-Ups" to "1. Start in a high plank, hands just wider than shoulders.\n2. Keep your body in a straight line from head to heels.\n3. Lower your chest to just above the floor.\n4. Press back up without letting your hips sag.",
            "Dumbbell Bench Press" to "1. Lie on a bench with a dumbbell in each hand at chest level.\n2. Press the weights up until your arms are straight.\n3. Lower slowly until elbows are about level with your torso.\n4. Keep your feet flat and shoulder blades pinched.",
            "Barbell Bench Press" to "1. Lie back with eyes under the bar, feet flat, shoulder blades squeezed together.\n2. Grip slightly wider than shoulder width and unrack the bar.\n3. Lower to your mid-chest under control.\n4. Press up and slightly back until arms lock out.",
            "Incline Bench Press" to "1. Set the bench to a 30-45 degree incline.\n2. Unrack the bar with a grip slightly wider than shoulders.\n3. Lower to your upper chest.\n4. Press straight up, keeping your back against the bench.",
            "Weighted Dips" to "1. Attach a weight with a dip belt and grip parallel bars.\n2. Lean your torso slightly forward to target the chest.\n3. Lower until your upper arms are parallel to the floor.\n4. Press up to full lockout without swinging.",
            "Lat Pulldown" to "1. Sit with your thighs secured under the pads, grip the bar wider than shoulders.\n2. Lean back slightly and pull the bar to your upper chest.\n3. Drive your elbows down and back.\n4. Let the bar rise slowly until your arms are fully stretched.",
            "Pull Ups" to "1. Hang from the bar with an overhand grip, slightly wider than shoulders.\n2. Pull your shoulder blades down, then pull your chin over the bar.\n3. Lower with control to a full hang.\n4. Avoid kipping or swinging.",
            "Barbell Row" to "1. Hinge at the hips with a flat back, knees slightly bent, bar hanging at arm's length.\n2. Pull the bar to your lower ribs, leading with your elbows.\n3. Squeeze your shoulder blades together at the top.\n4. Lower slowly without rounding your back.",
            "Weighted Pull Ups" to "1. Attach a weight with a dip belt and hang from the bar.\n2. Start each rep from a full dead hang.\n3. Pull until your chin clears the bar.\n4. Lower slowly; stop if your form breaks down.",
            "Bodyweight Squats" to "1. Stand with feet shoulder-width apart, toes slightly out.\n2. Push your hips back and bend your knees.\n3. Lower until your thighs are about parallel to the floor.\n4. Drive through your heels to stand, keeping your chest up.",
            "Barbell Squat" to "1. Set the bar on your upper back, step out, and stand with feet shoulder-width apart.\n2. Brace your core and sit down and back.\n3. Lower until thighs are at least parallel, knees tracking over toes.\n4. Drive up through your mid-foot to standing.",
            "Pistol Squats" to "1. Stand on one leg with the other extended in front of you.\n2. Push your hips back and lower slowly on the standing leg.\n3. Go as deep as you can while keeping your heel down.\n4. Stand back up with control. Hold a support if you need balance.",
            "Dumbbell Shoulder Press" to "1. Sit or stand with dumbbells at shoulder height, palms forward.\n2. Press the weights overhead until your arms are straight.\n3. Lower back to shoulder level slowly.\n4. Keep your core tight and avoid arching your lower back.",
            "Overhead Press" to "1. Hold the bar at collarbone height with a shoulder-width grip.\n2. Squeeze your glutes and brace your core.\n3. Press the bar straight up, moving your head slightly back then through.\n4. Lock out overhead, then lower to your collarbone.",
            "Handstand Push-Ups" to "1. Kick up into a handstand against a wall, hands shoulder-width apart.\n2. Lower your head toward the floor with control.\n3. Press back up to full arm extension.\n4. Keep your core tight; use a pad under your head for safety.",
            "Bicep Curls" to "1. Stand holding dumbbells at your sides, palms forward.\n2. Curl the weights up while keeping your elbows pinned to your sides.\n3. Squeeze at the top.\n4. Lower slowly; don't swing your body.",
            "Tricep Dips" to "1. Place your hands on a bench behind you, legs out in front.\n2. Bend your elbows to lower your body until upper arms are about parallel to the floor.\n3. Keep your elbows pointing back, not flared out.\n4. Press up until your arms are straight.",
            "Plank" to "1. Rest on your forearms and toes, elbows under shoulders.\n2. Keep your body in a straight line from head to heels.\n3. Squeeze your abs and glutes; don't let your hips sag or pike.\n4. Breathe steadily and hold for the target time.",
            "Hanging Leg Raises" to "1. Hang from a pull-up bar with arms straight.\n2. Keeping your legs together, raise them until they are parallel to the floor or higher.\n3. Tilt your pelvis up at the top to engage the abs.\n4. Lower slowly without swinging.",
            "Ab Wheel Rollout" to "1. Kneel with the wheel under your shoulders and brace your core.\n2. Roll forward slowly, keeping your back flat.\n3. Go as far as you can without your hips sagging.\n4. Pull back to the start using your abs, not your hips."
        )

        // Returns the how-to text for an exercise, or a fallback message.
        private fun howTo(name: String): String =
            WORKOUT_GUIDES[name] ?: "No instructions available for this exercise yet."

        // ---------- View holder ----------

        // Holds the views of one muscle group row.
        class VH(view: View) : RecyclerView.ViewHolder(view) {
            val name: TextView = view.findViewById(R.id.txtMuscleGroup)
            val count: TextView = view.findViewById(R.id.txtExerciseCount)
            val toggle: Button = view.findViewById(R.id.btnShowList)
            val container: LinearLayout = view.findViewById(R.id.exerciseContainer)
        }
    }
}