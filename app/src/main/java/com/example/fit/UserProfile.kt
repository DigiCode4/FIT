package com.example.fit

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class UserProfile : AppCompatActivity() {

    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()
    private fun confirmLogout() {
        AlertDialog.Builder(this)
            .setTitle("Log out")
            .setMessage("Are you sure you want to log out?")
            .setPositiveButton("Log out") { _, _ ->
                auth.signOut()
                goToLogin()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (auth.currentUser == null) {
            goToLogin()
            return
        }

        enableEdgeToEdge()
        setContentView(R.layout.activity_user_profile)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        findViewById<Button>(R.id.btnLogout).setOnClickListener {
            confirmLogout()
        }

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, userSettings::class.java))
        }
        findViewById<Button>(R.id.btnAddMeasurement).setOnClickListener {
            startActivity(Intent(this, addMeasure::class.java))
        }

        show(ID_NAME, "Loading...")
        show(ID_EMAIL, auth.currentUser?.email ?: "—")
        show(ID_CONTACT, "—")
        show(ID_BIRTHDAY, "—")
        show(ID_WEIGHT, "Weight: —")
        show(ID_HEIGHT, "Height: —")
        show(ID_BMI, "BMI: —")
    }

    override fun onResume() {
        super.onResume()

        val current = StreakStore.currentStreak(this)
        val best = StreakStore.bestStreak(this)
        show(ID_STREAK, "Streaks : $current" + if (best > current) " (best $best)" else "")

        findViewById<ImageView>(R.id.imgProfile)?.let { ProfilePhoto.load(it) }

        val uid = auth.currentUser?.uid ?: return
        loadProfile(uid)
    }

    private fun loadProfile(uid: String) {
        db.collection("users").document(uid).get()
            .addOnSuccessListener { doc ->
                if (!doc.exists()) {
                    show(ID_NAME, "Profile not found")
                    return@addOnSuccessListener
                }

                val first = doc.getString("firstName").orEmpty()
                val last = doc.getString("lastName").orEmpty()
                val fullName = "$first $last".trim()
                show(ID_NAME, if (fullName.isEmpty()) "—" else fullName)

                show(ID_EMAIL, doc.getString("email") ?: auth.currentUser?.email ?: "—")
                show(ID_CONTACT, doc.getString("contact") ?: "—")
                show(ID_BIRTHDAY, doc.getString("birthday") ?: "—")

                val w = doc.getDouble("weight")
                val h = doc.getDouble("height")
                val b = doc.getDouble("bmi")
                show(ID_WEIGHT, if (w != null) "Weight: ${"%.1f".format(w)} kg" else "Weight: —")
                show(ID_HEIGHT, if (h != null) "Height: ${"%.1f".format(h)} cm" else "Height: —")
                show(ID_BMI, if (b != null) "BMI: ${"%.1f".format(b)}" else "BMI: —")
            }
            .addOnFailureListener { e ->
                Log.w(TAG, "loadProfile failed", e)
                show(ID_NAME, "Couldn't load profile")
                Toast.makeText(this, "Could not load profile: ${e.message}", Toast.LENGTH_LONG).show()
            }
    }

    private fun show(idName: String, text: String) {
        val id = resources.getIdentifier(idName, "id", packageName)
        if (id == 0) {
            Log.w(TAG, "No view with id '$idName' in activity_user_profile.xml, skipping")
            return
        }
        findViewById<TextView>(id)?.text = text
    }

    private fun goToLogin() {
        val intent = Intent(this, MainActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }

    companion object {
        private const val TAG = "UserProfile"

        private const val ID_NAME = "tvName"
        private const val ID_EMAIL = "tvEmail"
        private const val ID_CONTACT = "tvContact"
        private const val ID_BIRTHDAY = "tvBirthday"
        private const val ID_STREAK = "tvStreak"

        private const val ID_WEIGHT = "tvWeight"
        private const val ID_HEIGHT = "tvHeight"
        private const val ID_BMI = "tvBmi"
    }

    private fun refreshStreak() {
        val current = StreakStore.currentStreak(this)
        val best = StreakStore.bestStreak(this)
        show(ID_STREAK, "Streaks : $current" + if (best > current) " (best $best)" else "")
    }
}