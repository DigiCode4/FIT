package com.example.fit

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.widget.Button
import android.widget.EditText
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

    private lateinit var etFullName: EditText
    private lateinit var etBirthday: EditText
    private lateinit var etContactNumber: EditText
    private lateinit var btnSaveProfile: Button

    /** Ids of the fields the user changed since the last load/save. Those are never overwritten by a reload. */
    private val editedFields = mutableSetOf<Int>()

    /** True while the code itself sets a field's text, so the TextWatchers ignore it. */
    private var programmatic = false

    private var saving = false

    /** Bumped on every load and every successful save: an older load response is then ignored. */
    private var loadSeq = 0

    /** Full name as last read from Firestore (spaces collapsed). */
    private var loadedFullName = ""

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

        etFullName = findViewById(R.id.etFullName)
        etBirthday = findViewById(R.id.etBirthday)
        etContactNumber = findViewById(R.id.etContactNumber)
        btnSaveProfile = findViewById(R.id.btnSaveProfile)

        trackEdits(etFullName)
        trackEdits(etBirthday)
        trackEdits(etContactNumber)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        findViewById<Button>(R.id.btnChangeProfilePicture).setOnClickListener {
            startActivity(Intent(this, changeProfile::class.java))
        }

        findViewById<Button>(R.id.btnChangePassword).setOnClickListener {
            startActivity(Intent(this, changePass::class.java))
        }

        btnSaveProfile.setOnClickListener { saveProfile() }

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

    // ---- edit tracking ----

    private fun trackEdits(et: EditText) {
        et.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (programmatic) return
                editedFields.add(et.id)
                et.error = null
            }
        })
    }

    /** Sets the text from code (not counted as a user edit). */
    private fun setField(et: EditText, text: String) {
        if (et.text.toString() == text) return
        programmatic = true
        try {
            et.setText(text)
            et.setSelection(et.text.length)
        } finally {
            programmatic = false
        }
    }

    /** Sets a field from Firestore only if the user has not edited it since the last load. */
    private fun applyLoaded(et: EditText, text: String) {
        if (et.id !in editedFields) setField(et, text)
    }

    // ---- load ----

    private fun loadProfile() {
        // The email is available from Firebase Auth immediately, even before Firestore answers
        setText(ID_EMAIL, auth.currentUser?.email ?: "")

        val seq = ++loadSeq

        FitRepo.loadProfile()
            .addOnSuccessListener { doc ->
                if (seq != loadSeq) return@addOnSuccessListener // a newer load or a save happened meanwhile

                if (!doc.exists()) {
                    setText(ID_HEADER_NAME, "Profile not found")
                    return@addOnSuccessListener
                }

                val first = doc.getString("firstName").orEmpty()
                val last = doc.getString("lastName").orEmpty()
                val fullName = collapseSpaces("$first $last")

                // Always refreshed: header name, email, photo
                setText(ID_HEADER_NAME, fullName.ifEmpty { "—" })
                setText(ID_EMAIL, doc.getString("email") ?: auth.currentUser?.email ?: "")

                // Refreshed only if the user hasn't typed in them
                loadedFullName = fullName
                applyLoaded(etFullName, fullName)

                val rawBirthday = doc.getString("birthday").orEmpty()
                val birthday = ProfileValidation.normalizeBirthday(rawBirthday) ?: rawBirthday
                applyLoaded(etBirthday, birthday)

                applyLoaded(etContactNumber, doc.getString("contact").orEmpty())

                // Show the saved profile picture, if there is one
                PhotoCodec.fromBase64(doc.getString("photoBase64"))?.let { bmp ->
                    findViewById<ImageView>(R.id.imgProfile)?.setImageBitmap(bmp)
                }
            }
            .addOnFailureListener { e ->
                if (seq != loadSeq) return@addOnFailureListener
                Log.w(TAG, "loadProfile failed", e)
                setText(ID_HEADER_NAME, "Couldn't load profile")
                Toast.makeText(this, "Could not load profile: ${e.message}", Toast.LENGTH_LONG).show()
            }
    }

    // ---- save ----

    private fun saveProfile() {
        if (saving) return

        val fullName = collapseSpaces(etFullName.text.toString())
        val birthdayInput = etBirthday.text.toString().trim()
        val contactInput = etContactNumber.text.toString().trim()

        // Last word = last name, everything before the last space = first name
        val lastSpace = fullName.lastIndexOf(' ')
        val firstName = if (lastSpace > 0) fullName.substring(0, lastSpace) else ""
        val lastName = if (lastSpace > 0) fullName.substring(lastSpace + 1) else ""

        val nameMsg = when {
            lastSpace <= 0 -> "Enter your first and last name"
            !ProfileValidation.isValidName(firstName) || !ProfileValidation.isValidName(lastName) ->
                "Enter a valid name"
            else -> null
        }

        val normalizedBirthday = ProfileValidation.normalizeBirthday(birthdayInput)
        val birthdayMsg = ProfileValidation.birthdayError(birthdayInput)
            ?: if (normalizedBirthday == null) "Enter a valid birthday (MM/DD/YYYY)" else null

        val contact = ProfileValidation.formatContactNumber(contactInput)
        val contactMsg = if (contact == null) "Enter a valid Philippine mobile number" else null

        etFullName.error = nameMsg
        etBirthday.error = birthdayMsg
        etContactNumber.error = contactMsg

        val firstInvalid = when {
            nameMsg != null -> etFullName
            birthdayMsg != null -> etBirthday
            contactMsg != null -> etContactNumber
            else -> null
        }
        if (firstInvalid != null) {
            firstInvalid.requestFocus()
            return
        }
        val birthdayValue = normalizedBirthday ?: return
        val contactValue = contact ?: return

        val fields = mutableMapOf<String, Any>()
        // An unchanged name is not rewritten, so "Mary Ann Reyes" is never re-split by accident.
        if (fullName != loadedFullName) {
            fields["firstName"] = firstName
            fields["lastName"] = lastName
        }
        fields["birthday"] = birthdayValue
        fields["contact"] = contactValue

        saving = true
        btnSaveProfile.isEnabled = false

        FitRepo.updateProfile(fields).addOnCompleteListener { task ->
            saving = false
            btnSaveProfile.isEnabled = true

            if (!task.isSuccessful) {
                Log.w(TAG, "updateProfile failed", task.exception)
                Toast.makeText(
                    this,
                    "Could not save: ${task.exception?.message ?: "unknown error"}",
                    Toast.LENGTH_LONG
                ).show()
                return@addOnCompleteListener
            }

            // Saved: all fields count as unedited, and any load that started earlier is stale.
            loadSeq++
            loadedFullName = fullName
            setField(etFullName, fullName)
            setField(etBirthday, birthdayValue)
            setField(etContactNumber, contactValue)
            editedFields.clear()
            setText(ID_HEADER_NAME, fullName)
            Toast.makeText(this, "Profile updated", Toast.LENGTH_SHORT).show()
        }
    }

    private fun collapseSpaces(text: String): String = text.trim().replace(SPACES, " ")

    // ---- unchanged helpers ----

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
        private val SPACES = Regex("\\s+")

        private const val ID_HEADER_NAME = "tvName"
        private const val ID_EMAIL = "etEmail"
    }
}