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

class userSettings : AppCompatActivity() {

    private val auth = FirebaseAuth.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (auth.currentUser == null) {
            goToLogin()
            return
        }

        enableEdgeToEdge()
        setContentView(R.layout.activity_user_settings)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        findViewById<Button>(R.id.btnChangeProfilePicture).setOnClickListener {
            startActivity(Intent(this, changeProfile::class.java))
        }

        findViewById<Button>(R.id.btnChangePassword).setOnClickListener {
            startActivity(Intent(this, changePass::class.java))
        }

        findViewById<Button>(R.id.btnLogout).setOnClickListener {
            confirmLogout()
        }
    }

    override fun onResume() {
        super.onResume()
        if (auth.currentUser == null) {
            goToLogin()
            return
        }
        loadProfile()
    }

    /** Fills the screen with what the person entered at registration (stored in users/{uid}). */
    private fun loadProfile() {
        // The email is available from Firebase Auth immediately, even before Firestore answers
        setText(ID_EMAIL, auth.currentUser?.email ?: "")

        FitRepo.loadProfile()
            .addOnSuccessListener { doc ->
                if (!doc.exists()) {
                    setText(ID_HEADER_NAME, "Profile not found")
                    return@addOnSuccessListener
                }

                val first = doc.getString("firstName").orEmpty()
                val last = doc.getString("lastName").orEmpty()
                val fullName = "$first $last".trim()

                setText(ID_HEADER_NAME, fullName.ifEmpty { "—" })
                setText(ID_NAME, fullName)
                setText(ID_EMAIL, doc.getString("email") ?: auth.currentUser?.email ?: "")
                setText(ID_CONTACT, doc.getString("contact").orEmpty())
                setText(ID_BIRTHDAY, doc.getString("birthday").orEmpty())

                // Show the saved profile picture, if there is one
                PhotoCodec.fromBase64(doc.getString("photoBase64"))?.let { bmp ->
                    findViewById<ImageView>(R.id.imgProfile)?.setImageBitmap(bmp)
                }
            }
            .addOnFailureListener { e ->
                Log.w(TAG, "loadProfile failed", e)
                setText(ID_HEADER_NAME, "Couldn't load profile")
                Toast.makeText(this, "Could not load profile: ${e.message}", Toast.LENGTH_LONG).show()
            }
    }

    /**
     * Looks the view up by name so a mismatch with the XML shows up in Logcat
     * (filter: UserSettings) instead of crashing or silently showing nothing.
     * Works for TextView and EditText (EditText extends TextView).
     */
    private fun setText(idName: String, text: String) {
        val id = resources.getIdentifier(idName, "id", packageName)
        if (id == 0) {
            Log.w(TAG, "No view with id '$idName' in activity_user_settings.xml, skipping")
            return
        }
        findViewById<TextView>(id)?.text = text
    }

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

    private fun goToLogin() {
        val intent = Intent(this, MainActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }

    companion object {
        private const val TAG = "UserSettings"

        // These must match the android:id values in activity_user_settings.xml
        private const val ID_HEADER_NAME = "tvName"          // bold name under the avatar
        private const val ID_NAME = "etFullName"
        private const val ID_EMAIL = "etEmail"
        private const val ID_CONTACT = "etContactNumber"
        private const val ID_BIRTHDAY = "etBirthday"
    }
}
