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
        onRemovedWorkout = { render() },
        onSave = { routine -> saveRoutine(routine) },
        onCancel = { routine -> confirmCancel(routine) }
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
        rvRoutines = findViewById<RecyclerView>(R.id.rvRoutines).apply {
            layoutManager = LinearLayoutManager(this@WorkoutProgram)
            adapter = this@WorkoutProgram.adapter
        }

        findViewById<ImageView>(R.id.imgProfile).setOnClickListener {
            startActivity(Intent(this, UserProfile::class.java))
        }

        // Create adds a NEW routine card; it no longer replaces the one shown.
        findViewById<Button>(R.id.btnCreateRoutine).setOnClickListener { showCreateDialog() }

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

    private fun saveRoutine(routine: Routine) {
        if (routine.workouts.isEmpty()) {
            Toast.makeText(this, "\"${routine.name}\" needs at least 1 workout", Toast.LENGTH_SHORT).show()
            return
        }
        if (RoutineStore.saveRoutine(this, routine.id)) {
            Toast.makeText(this, "\"${routine.name}\" saved", Toast.LENGTH_SHORT).show()
        }
        render()
    }

    private fun confirmCancel(routine: Routine) {
        AlertDialog.Builder(this)
            .setTitle("Discard changes?")
            .setMessage("Unsaved changes to \"${routine.name}\" will be lost.")
            .setPositiveButton("Discard") { _, _ ->
                RoutineStore.cancelRoutine(routine.id)
                render()
            }
            .setNegativeButton("Keep editing", null)
            .show()
    }

    private fun confirmDelete(routine: Routine) {
        AlertDialog.Builder(this)
            .setTitle("Delete \"${routine.name}\"?")
            .setMessage("This permanently deletes the routine and its workouts. This can't be undone.")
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
        adapter.submit(routines, RoutineStore.current?.id)
    }

    private class RoutineAdapter(
        private val onSetActive: (String) -> Unit,
        private val onAddSuggested: (String) -> Unit,
        private val onDelete: (Routine) -> Unit,
        private val onRemovedWorkout: () -> Unit,
        private val onSave: (Routine) -> Unit,
        private val onCancel: (Routine) -> Unit
    ) : RecyclerView.Adapter<RoutineAdapter.VH>() {

        private var items: List<Routine> = emptyList()
        private var activeId: String? = null

        // Ids of expanded cards; survives notifyDataSetChanged().
        private val expanded = mutableSetOf<String>()
        // Ids already seen: only the first time a routine appears do we pick its default state.
        private val known = mutableSetOf<String>()

        @SuppressLint("NotifyDataSetChanged")
        fun submit(list: List<Routine>, active: String?) {
            val ids = list.map { it.id }.toSet()
            known.retainAll(ids)
            expanded.retainAll(ids)
            // Default: new/unsaved routines start expanded, routines loaded from storage collapsed.
            list.forEach { r ->
                if (known.add(r.id) && RoutineStore.isDirty(r.id)) expanded.add(r.id)
            }
            items = list
            activeId = active
            notifyDataSetChanged()
        }

        class VH(view: View) : RecyclerView.ViewHolder(view) {
            val name: TextView = view.findViewById(R.id.tvRoutineName)
            val status: TextView = view.findViewById(R.id.tvRoutineStatus)
            val delete: ImageView = view.findViewById(R.id.btnDeleteRoutine)
            val expand: ImageView = view.findViewById(R.id.btnExpand)
            val body: View = view.findViewById(R.id.routineBody)
            val container: LinearLayout = view.findViewById(R.id.exerciseContainer)
            val hint: TextView = view.findViewById(R.id.tvRoutineEmptyHint)
            val addSuggested: Button = view.findViewById(R.id.btnAddSuggested)
            val actions: View = view.findViewById(R.id.routineActions)
            val save: Button = view.findViewById(R.id.btnSaveRoutine)
            val cancel: Button = view.findViewById(R.id.btnCancelRoutine)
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
            h.save.setOnClickListener {
                val pos = h.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onSave(items[pos])
            }
            h.cancel.setOnClickListener {
                val pos = h.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onCancel(items[pos])
            }

            // Chevron and routine name both toggle. Pure UI state: nothing is written to RoutineStore.
            val toggle = View.OnClickListener {
                val pos = h.bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@OnClickListener
                val r = items[pos]
                if (!expanded.remove(r.id)) expanded.add(r.id)
                applyState(h, r)
            }
            h.expand.setOnClickListener(toggle)
            h.name.setOnClickListener(toggle)
            return h
        }

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val routine = items[position]
            val isActive = routine.id == activeId

            holder.name.text = routine.name
            holder.status.text = if (isActive) "● Active" else "Set active"
            holder.status.setTextColor(if (isActive) 0xFF00E5E5.toInt() else 0xFF8A8F94.toInt())

            bindExercises(holder, routine)
            applyState(holder, routine)
        }

        private fun applyState(holder: VH, routine: Routine) {
            val open = routine.id in expanded
            holder.body.visibility = if (open) View.VISIBLE else View.GONE
            holder.expand.rotation = if (open) 180f else 0f
            holder.expand.contentDescription = if (open) "Collapse routine" else "Expand routine"
            holder.hint.visibility = if (routine.workouts.isEmpty()) View.VISIBLE else View.GONE
            refreshActions(holder, routine)
        }

        private fun refreshActions(holder: VH, routine: Routine) {
            holder.actions.visibility = if (RoutineStore.isDirty(routine.id)) View.VISIBLE else View.GONE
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
                    // Only toggle this card's Save/Cancel row: a full re-render would steal focus.
                    refreshActions(holder, routine)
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
                    refreshActions(holder, routine)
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