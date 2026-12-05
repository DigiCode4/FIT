package com.example.fit

import android.content.Intent
import android.os.Bundle
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.auth.FirebaseAuth

class SuggestedWorkouts : AppCompatActivity() {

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

        findViewById<RecyclerView>(R.id.rvMuscleGroups).layoutManager = LinearLayoutManager(this)
        // TODO: set an adapter that inflates item_muscle_group.xml

        // Menu icon -> back to the workout program
        findViewById<ImageView>(R.id.tvMenu).setOnClickListener { finish() }

        findViewById<ImageView>(R.id.imgProfile).setOnClickListener {
            startActivity(Intent(this, UserProfile::class.java))
        }

        BottomNav.setup(this, SuggestedWorkouts::class.java)
    }
}
