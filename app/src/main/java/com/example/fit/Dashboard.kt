package com.example.fit

import android.content.Intent
import android.os.Bundle
import android.widget.ImageView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity

class Dashboard : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_dashboard)

        findViewById<ImageView>(R.id.btnProfile).setOnClickListener {
            startActivity(Intent(this, UserProfile::class.java))
        }
        findViewById<ImageView>(R.id.navWorkout).setOnClickListener {
            startActivity(Intent(this, RepCount::class.java))
        }
    }
}