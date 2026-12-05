package com.example.fit

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.auth.FirebaseAuth

class WorkoutProgram : AppCompatActivity() {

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

        findViewById<RecyclerView>(R.id.rvWorkoutProgram).layoutManager = LinearLayoutManager(this)
        // TODO: set an adapter that inflates item_workout_program.xml

        // Menu icon -> Dashboard
        findViewById<ImageView>(R.id.tvMenu).setOnClickListener {
            val intent = Intent(this, Dashboard::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
            finish()
        }

        findViewById<ImageView>(R.id.imgProfile).setOnClickListener {
            startActivity(Intent(this, UserProfile::class.java))
        }

        // Add Exercise -> Suggested Workouts (no finish(), so Back returns here)
        findViewById<Button>(R.id.btnAddExercise).setOnClickListener {
            startActivity(Intent(this, SuggestedWorkouts::class.java))
        }

        BottomNav.setup(this, WorkoutProgram::class.java)
    }
}
