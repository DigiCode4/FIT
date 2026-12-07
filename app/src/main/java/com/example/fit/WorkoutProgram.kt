package com.example.fit

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

class WorkoutProgram : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_workout_program)

        BottomNav.setup(this, WorkoutProgram::class.java)
    }
}