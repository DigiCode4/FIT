package com.example.fit

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth

class RepCount : AppCompatActivity() {

    private var reps = 0
    private val setReps = mutableListOf<Int>()
    private val sets get() = setReps.size

    private lateinit var sessionId: String

    private lateinit var tvRepCount: TextView
    private lateinit var tvSetLabel: TextView
    private lateinit var scrollSets: ScrollView
    private lateinit var setsContainer: LinearLayout

    private class SetRow(
        val view: View,
        val bar: ProgressBar,
        val name: TextView,
        val count: TextView
    )

    private val rows = mutableListOf<SetRow>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (FirebaseAuth.getInstance().currentUser == null) {
            val intent = Intent(this, MainActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
            return
        }

        setContentView(R.layout.activity_rep_count)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (savedInstanceState != null) {
            reps = savedInstanceState.getInt(KEY_REPS)
            savedInstanceState.getIntArray(KEY_SET_REPS)?.let { setReps.addAll(it.toList()) }
            sessionId = savedInstanceState.getString(KEY_SESSION) ?: FitRepo.newSessionId()
        } else {
            sessionId = FitRepo.newSessionId()
        }

        tvRepCount = findViewById(R.id.tvRepCount)
        tvSetLabel = findViewById(R.id.textView6)
        scrollSets = findViewById(R.id.scrollSets)
        setsContainer = findViewById(R.id.setsContainer)
        render()

        BottomNav.setup(this, RepCount::class.java) { proceed ->
            confirmLeave(proceed)
        }

        findViewById<ImageView>(R.id.imgProfile).setOnClickListener {
            startActivity(Intent(this, UserProfile::class.java))
        }

        findViewById<Button>(R.id.btnAddRep).setOnClickListener {
            reps++
            render()
        }

        findViewById<Button>(R.id.btnSubRep).setOnClickListener {
            if (reps > 0) reps--
            render()
        }

        findViewById<Button>(R.id.btnCompleteSet).setOnClickListener {
            if (reps == 0) {
                Toast.makeText(this, "Add at least 1 rep first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val setNumber = sets + 1
            val repsDone = reps

            FitRepo.saveSet(sessionId, setNumber, repsDone)
                .addOnSuccessListener {
                    Log.d(TAG, "Saved set $setNumber ($repsDone reps), session $sessionId")
                    Toast.makeText(applicationContext, "Set $setNumber saved", Toast.LENGTH_SHORT).show()
                }
                .addOnFailureListener { e ->
                    Log.w(TAG, "saveSet failed", e)
                    Toast.makeText(
                        applicationContext,
                        "Couldn't save set $setNumber: ${e.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }

            setReps.add(repsDone)
            reps = 0
            render()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                confirmLeave { goToDashboard() }
            }
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::sessionId.isInitialized) {
            outState.putInt(KEY_REPS, reps)
            outState.putIntArray(KEY_SET_REPS, setReps.toIntArray())
            outState.putString(KEY_SESSION, sessionId)
        }
    }

    private fun confirmLeave(onLeave: () -> Unit) {
        if (reps > 0) {
            AlertDialog.Builder(this)
                .setTitle("Unsaved reps")
                .setMessage("You have $reps reps that haven't been saved as a set. Leave anyway?")
                .setPositiveButton("Leave") { _, _ -> onLeave() }
                .setNegativeButton("Stay", null)
                .show()
        } else {
            onLeave()
        }
    }

    private fun goToDashboard() {
        val intent = Intent(this, Dashboard::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        startActivity(intent)
        finish()
    }

    private fun targetFor(index: Int): Int? = if (index == 0) null else setReps[index - 1]

    private fun createRow(index: Int): SetRow {
        val view = layoutInflater.inflate(R.layout.item_set, setsContainer, false)
        val row = SetRow(
            view = view,
            bar = view.findViewById(R.id.progressSet),
            name = view.findViewById(R.id.tvSetName),
            count = view.findViewById(R.id.tvSetReps)
        )
        row.name.text = ordinal(index + 1)
        setsContainer.addView(view)
        return row
    }

    private fun render() {
        val currentTarget = targetFor(sets)
        tvRepCount.text = if (currentTarget == null) "$reps" else "$reps / $currentTarget"

        tvSetLabel.text = "Set ${sets + 1}"

        var addedRow = false
        while (rows.size <= sets) {
            rows.add(createRow(rows.size))
            addedRow = true
        }

        for ((i, row) in rows.withIndex()) {
            val value = if (i < sets) setReps[i] else reps
            val target = targetFor(i)

            if (target == null) {
                row.bar.max = 1
                row.bar.progress = if (value > 0) 1 else 0
                row.count.text = "$value"
            } else {
                row.bar.max = target.coerceAtLeast(1)
                row.bar.progress = value.coerceAtMost(target)
                row.count.text = "$value/$target"
            }

            row.view.alpha = if (value == 0) 0.35f else 1f
        }

        if (addedRow) {
            scrollSets.post { scrollSets.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun ordinal(n: Int): String {
        val suffix = if (n % 100 in 11..13) "TH" else when (n % 10) {
            1 -> "ST"
            2 -> "ND"
            3 -> "RD"
            else -> "TH"
        }
        return "$n$suffix"
    }

    companion object {
        private const val TAG = "RepCount"
        private const val KEY_REPS = "reps"
        private const val KEY_SET_REPS = "setReps"
        private const val KEY_SESSION = "sessionId"
    }

    override fun onResume() {
        super.onResume()
        if (isFinishing) return
        findViewById<ImageView>(R.id.imgProfile)?.let { ProfilePhoto.load(it) }
    }
}