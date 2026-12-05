package com.example.fit

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth

class RepCount : AppCompatActivity() {

    private var reps = 0                          // reps in the set being counted right now
    private val setReps = mutableListOf<Int>()    // reps of each completed set, in order
    private val sets get() = setReps.size

    // Groups every set from this visit into one workout
    private lateinit var sessionId: String

    private lateinit var tvRepCount: TextView    // big number in the circle
    private lateinit var tvSetLabel: TextView    // small header label ("Set 1 of 3")
    private lateinit var bars: List<ProgressBar>
    private lateinit var barLabels: List<TextView>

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

        // Restore after rotation so the counts and the workout session survive
        if (savedInstanceState != null) {
            reps = savedInstanceState.getInt(KEY_REPS)
            savedInstanceState.getIntArray(KEY_SET_REPS)?.let { setReps.addAll(it.toList()) }
            sessionId = savedInstanceState.getString(KEY_SESSION) ?: FitRepo.newSessionId()
        } else {
            sessionId = FitRepo.newSessionId()
        }

        tvRepCount = findViewById(R.id.tvRepCount)
        tvSetLabel = findViewById(R.id.textView6)
        bars = listOf(
            findViewById(R.id.progressSet1),
            findViewById(R.id.progressSet2),
            findViewById(R.id.progressSet3)
        )
        barLabels = listOf(
            findViewById(R.id.tvSet1Reps),
            findViewById(R.id.tvSet2Reps),
            findViewById(R.id.tvSet3Reps)
        )
        bars.forEach { it.max = TARGET_REPS }
        render()

        // Bottom nav: Plans / Dashboard (middle) / Timer. Every tab runs the unsaved-reps check.
        BottomNav.setup(this, RepCount::class.java) { proceed ->
            confirmLeave(proceed)
        }

        // Menu icon -> Dashboard (same unsaved-reps check as the system Back button)
        findViewById<ImageView>(R.id.tvMenu).setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        // Profile icon -> profile screen. RepCount stays underneath, so the counts
        // aren't lost and Back from the profile returns here.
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

            // UI updates immediately; Firestore queues the write if offline.
            FitRepo.saveSet(sessionId, setNumber, repsDone)
                .addOnSuccessListener {
                    // Fires once Firestore has confirmed the write on the server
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

            if (setNumber == TOTAL_SETS) {
                Toast.makeText(this, "Workout complete!", Toast.LENGTH_SHORT).show()
            }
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

    /** Runs [onLeave] right away, or after confirmation if there are unsaved reps. */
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
        // Reuse the existing Dashboard instead of stacking a new one on top
        intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        startActivity(intent)
        finish()
    }

    /** Redraws the big counter, the header label and the three set bars from the current state. */
    private fun render() {
        tvRepCount.text = "$reps / $TARGET_REPS"

        tvSetLabel.text = if (sets < TOTAL_SETS) "Set ${sets + 1} of $TOTAL_SETS" else "Extra set ${sets + 1}"

        for (i in 0 until TOTAL_SETS) {
            val value = when {
                i < sets -> setReps[i]   // finished set
                i == sets -> reps        // the set being counted live
                else -> 0                // not started
            }
            bars[i].progress = value.coerceAtMost(TARGET_REPS)
            barLabels[i].text = "$value/$TARGET_REPS"
        }
    }

    companion object {
        private const val TAG = "RepCount"
        private const val TARGET_REPS = 15
        private const val TOTAL_SETS = 3
        private const val KEY_REPS = "reps"
        private const val KEY_SET_REPS = "setReps"
        private const val KEY_SESSION = "sessionId"
    }
}
