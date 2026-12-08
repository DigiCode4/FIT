package com.example.fit

import android.app.Activity
import android.content.Intent
import android.widget.ImageView

// Wires the bottom navigation bar shared by the main screens.
object BottomNav {

    fun setup(
        activity: Activity,
        current: Class<out Activity>,
        guard: ((proceed: () -> Unit) -> Unit)? = null
    ) {
        bind(activity, R.id.navPlans, current, WorkoutProgram::class.java, guard)
        bind(activity, R.id.navWorkout, current, Dashboard::class.java, guard)
        bind(activity, R.id.navTimer, current, RepCount::class.java, guard)
    }

    //
    private fun bind(
        activity: Activity,
        viewId: Int,
        current: Class<out Activity>,
        target: Class<out Activity>,
        guard: ((() -> Unit) -> Unit)?
    ) {
        activity.findViewById<ImageView>(viewId).setOnClickListener {
            if (current == target) return@setOnClickListener
            val go = { navigate(activity, current, target) }
            if (guard != null) guard(go) else go()
        }
    }


    private fun navigate(activity: Activity, current: Class<out Activity>, target: Class<out Activity>) {
        val intent = Intent(activity, target)
        intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        activity.startActivity(intent)
        if (current != Dashboard::class.java) activity.finish()
    }
}