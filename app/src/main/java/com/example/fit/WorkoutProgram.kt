package com.example.fit

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.auth.FirebaseAuth

class WorkoutProgram : AppCompatActivity() {

    private lateinit var cardEmpty: View
    private lateinit var rvRoutines: RecyclerView
    private lateinit var actionBar: View

    private val adapter = RoutineAdapter(
        onSetActive = { id ->
            RoutineStore.setActive(id)
            render()
        },
        onAddSuggested = { id ->
            RoutineStore.setActive(id) // SuggestedWorkouts adds to the active routine
            startActivity(Intent(this@WorkoutProgram, SuggestedWorkouts::class.java))
        },
        onDelete = { routine -> confirmDelete(routine) },
        onRemovedWorkout = { render() }
    )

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
        actionBar = findViewById(R.id.actionBar)
        rvRoutines = findViewById<RecyclerView>(R.id.rvRoutines).apply {
            layoutManager = LinearLayoutManager(this@WorkoutProgram)
            adapter = this@WorkoutProgram.adapter
        }

        findViewById<ImageView>(R.id.imgProfile).setOnClickListener {
            startActivity(Intent(this, UserProfile::class.java))
        }

        // Create adds a NEW routine card; it no longer replaces the one shown.
        findViewById<Button>(R.id.btnCreateRoutine).setOnClickListener { showCreateDialog() }

        findViewById<Button>(R.id.btnSave).setOnClickListener {
            val routines = RoutineStore.routines
            if (routines.isEmpty()) return@setOnClickListener
            val empty = routines.firstOrNull { it.workouts.isEmpty() }
            if (empty != null) {
                Toast.makeText(this, "\"${empty.name}\" needs at least 1 workout", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            RoutineStore.save(this)
            val msg = if (routines.size == 1) "\"${routines[0].name}\" saved" else "${routines.size} routines saved"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnCancel).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Discard changes?")
                .setMessage("Unsaved changes to your routines will be lost.")
                .setPositiveButton("Discard") { _, _ ->
                    RoutineStore.cancel()
                    render()
                }
                .setNegativeButton("Keep editing", null)
                .show()
        }

        BottomNav.setup(this, WorkoutProgram::class.java)
    }

    override fun onResume() {
        super.onResume()
        if (isFinishing) return
        // Header photo: every other screen reloads it here, this one was missing it.
        findViewById<ImageView>(R.id.imgProfile)?.let { ProfilePhoto.load(it) }
        if (::cardEmpty.isInitialized) render()
    }

    private fun showCreateDialog() {
        CreateRoutine(this) { name ->
            RoutineStore.create(name)
            render()
        }.show()
    }

    private fun confirmDelete(routine: Routine) {
        AlertDialog.Builder(this)
            .setTitle("Delete \"${routine.name}\"?")
            .setMessage("This removes the routine and its workouts. Press Save to keep the change, or Cancel to undo it.")
            .setPositiveButton("Delete") { _, _ ->
                RoutineStore.deleteRoutine(routine.id)
                render()
            }
            .setNegativeButton("Keep", null)
            .show()
    }

    private fun render() {
        val routines = RoutineStore.routines
        val hasAny = routines.isNotEmpty()
        cardEmpty.visibility = if (hasAny) View.GONE else View.VISIBLE
        rvRoutines.visibility = if (hasAny) View.VISIBLE else View.GONE
        actionBar.visibility = if (hasAny) View.VISIBLE else View.GONE
        adapter.submit(routines, RoutineStore.current?.id)
    }

    private class RoutineAdapter(
        private val onSetActive: (String) -> Unit,
        private val onAddSuggested: (String) -> Unit,
        private val onDelete: (Routine) -> Unit,
        private val onRemovedWorkout: () -> Unit
    ) : RecyclerView.Adapter<RoutineAdapter.VH>() {

        private var items: List<Routine> = emptyList()
        private var activeId: String? = null

        @SuppressLint("NotifyDataSetChanged")
        fun submit(list: List<Routine>, active: String?) {
            items = list
            activeId = active
            notifyDataSetChanged()
        }

        class VH(view: View) : RecyclerView.ViewHolder(view) {
            val name: TextView = view.findViewById(R.id.tvRoutineName)
            val status: TextView = view.findViewById(R.id.tvRoutineStatus)
            val delete: ImageView = view.findViewById(R.id.btnDeleteRoutine)
            val container: LinearLayout = view.findViewById(R.id.exerciseContainer)
            val hint: TextView = view.findViewById(R.id.tvRoutineEmptyHint)
            val addSuggested: Button = view.findViewById(R.id.btnAddSuggested)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val h = VH(LayoutInflater.from(parent.context).inflate(R.layout.item_routine_workout, parent, false))

            h.status.setOnClickListener {
                val pos = h.bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@setOnClickListener
                val r = items[pos]
                if (r.id != activeId) onSetActive(r.id)
            }
            h.delete.setOnClickListener {
                val pos = h.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onDelete(items[pos])
            }
            h.addSuggested.setOnClickListener {
                val pos = h.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onAddSuggested(items[pos].id)
            }
            return h
        }

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val routine = items[position]
            val isActive = routine.id == activeId

            holder.name.text = routine.name
            holder.status.text = if (isActive) "● Active" else "Set active"
            holder.status.setTextColor(if (isActive) 0xFF00E5E5.toInt() else 0xFF8A8F94.toInt())

            holder.hint.visibility = if (routine.workouts.isEmpty()) View.VISIBLE else View.GONE
            bindExercises(holder, routine)
        }

        private fun bindExercises(holder: VH, routine: Routine) {
            val container = holder.container
            container.removeAllViews()
            val inflater = LayoutInflater.from(container.context)

            // Copy: removing an exercise mutates routine.workouts while we iterate.
            routine.workouts.toList().forEach { w ->
                val card = inflater.inflate(R.layout.item_workout_program, container, false)
                val tvName: TextView = card.findViewById(R.id.txtExerciseName)
                val remove: ImageView = card.findViewById(R.id.btnRemove)
                val edtSets: EditText = card.findViewById(R.id.edtSets)
                val edtReps: EditText = card.findViewById(R.id.edtReps)

                // Fill BEFORE attaching watchers so binding never writes to the store.
                tvName.text = w.name
                edtSets.setText(w.sets.toString())
                edtReps.setText(w.reps)

                edtSets.afterChanged { text ->
                    val n = text.trim().toIntOrNull()
                    if (n == null || n < 1) {
                        edtSets.error = "Min 1"
                        return@afterChanged
                    }
                    edtSets.error = null
                    val live = routine.workouts.firstOrNull { it.name == w.name } ?: return@afterChanged
                    RoutineStore.updateWorkout(routine.id, w.name, n, live.reps)
                }

                edtReps.afterChanged { text ->
                    val r = text.trim()
                    if (r.isEmpty()) {
                        edtReps.error = "Required"
                        return@afterChanged
                    }
                    edtReps.error = null
                    val live = routine.workouts.firstOrNull { it.name == w.name } ?: return@afterChanged
                    RoutineStore.updateWorkout(routine.id, w.name, live.sets, r)
                }

                remove.setOnClickListener {
                    RoutineStore.removeWorkout(routine.id, w.name)
                    onRemovedWorkout()
                }

                container.addView(card)
            }
        }
    }
}

// Must stay at file level (outside WorkoutProgram) so the nested adapter can call it.
private fun EditText.afterChanged(block: (String) -> Unit) {
    addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) = block(s?.toString().orEmpty())
    })
}