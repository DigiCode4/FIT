package com.example.fit

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class RepCount : AppCompatActivity() {
    private var reps = 0
    private var sets = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_rep_count)

        val tvCount = findViewById<TextView>(R.id.textView6)
        fun render() { tvCount.text = "$reps / $sets" }
        render()

        findViewById<Button>(R.id.btnAddRep).setOnClickListener { reps++; render() }
        findViewById<Button>(R.id.btnSubRep).setOnClickListener { if (reps > 0) reps--; render() }
        findViewById<Button>(R.id.btnCompleteSet).setOnClickListener { sets++; reps = 0; render() }
    }
}