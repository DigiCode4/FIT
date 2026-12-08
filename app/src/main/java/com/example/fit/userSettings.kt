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

// Settings screen for editing the profile, changing photo or password, and logout.
class userSettings : AppCompatActivity() {

    // ---------- Properties ----------

    private val auth = FirebaseAuth.getInstance()
    private lateinit var etFullName: EditText
    private lateinit var etBirthday: EditText
    private lateinit var etContactNumber: EditText
    private lateinit var btnSaveProfile: Button
    // Ids of fields the user has typed in, so reloads do not overwrite them.
    private val editedFields = mutableSetOf<Int>()
    // True while code sets text, so it does not count as a user edit.
    private var programmatic = false
    // True while a save is in flight; blocks double submits.
    private var saving = false
    // Counts loads so stale responses are ignored.
    private var loadSeq = 0
    // Last loaded or saved name; name fields are written only if the input differs.
    private var loadedFullName = ""

    // ---------- Lifecycle ----------

    // Redirects if signed out; else binds fields, edit tracking and buttons.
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

    // Rechecks sign-in, then reloads the photo and profile.
    override fun onResume() {
        super.onResume()
        if (auth.currentUser == null) {
            goToLogin()
            return
        }
        findViewById<ImageView>(R.id.imgProfile)?.let { ProfilePhoto.load(it) }
        loadProfile()
    }

    // ---------- Actions and navigation ----------

    // Validates the form, then writes birthday, contact and any changed name.
    private fun saveProfile() {
        if (saving) return

        val fullName = collapseSpaces(etFullName.text.toString())
        val birthdayInput = etBirthday.text.toString().trim()
        val contactInput = etContactNumber.text.toString().trim()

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

    // Asks for confirmation, then signs out and opens the login screen.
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

    // Opens the login screen and clears the back stack.
    private fun goToLogin() {
        val intent = Intent(this, MainActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }

    // ---------- Rendering ----------

    // Marks a field as edited and clears its error when the user types.
    private fun trackEdits(et: EditText) {
        et.addTextChangedListener(object : TextWatcher {
            // Does nothing; required by the interface.
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            // Does nothing; required by the interface.
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            // Records a user edit and clears the field's error.
            override fun afterTextChanged(s: Editable?) {
                if (programmatic) return
                editedFields.add(et.id)
                et.error = null
            }
        })
    }

    // Sets a field's text from code without marking it as edited.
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

    // Fills a field with loaded data unless the user has already edited it.
    private fun applyLoaded(et: EditText, text: String) {
        if (et.id !in editedFields) setField(et, text)
    }

    // Sets a text view found by id name; logs and skips it if the layout lacks it.
    private fun setText(idName: String, text: String) {
        val id = resources.getIdentifier(idName, "id", packageName)
        if (id == 0) {
            Log.w(TAG, "No view with id '$idName' in activity_user_settings.xml, skipping")
            return
        }
        findViewById<TextView>(id)?.text = text
    }

    // ---------- Data helpers ----------

    // Fetches the profile and fills the form, ignoring stale responses.
    private fun loadProfile() {
        setText(ID_EMAIL, auth.currentUser?.email ?: "")

        val seq = ++loadSeq

        FitRepo.loadProfile()
            .addOnSuccessListener { doc ->
                if (seq != loadSeq) return@addOnSuccessListener

                if (!doc.exists()) {
                    setText(ID_HEADER_NAME, "Profile not found")
                    return@addOnSuccessListener
                }

                val first = doc.getString("firstName").orEmpty()
                val last = doc.getString("lastName").orEmpty()
                val fullName = collapseSpaces("$first $last")

                setText(ID_HEADER_NAME, fullName.ifEmpty { "—" })
                setText(ID_EMAIL, doc.getString("email") ?: auth.currentUser?.email ?: "")

                loadedFullName = fullName
                applyLoaded(etFullName, fullName)

                val rawBirthday = doc.getString("birthday").orEmpty()
                val birthday = ProfileValidation.normalizeBirthday(rawBirthday) ?: rawBirthday
                applyLoaded(etBirthday, birthday)

                applyLoaded(etContactNumber, doc.getString("contact").orEmpty())
            }
            .addOnFailureListener { e ->
                if (seq != loadSeq) return@addOnFailureListener
                Log.w(TAG, "loadProfile failed", e)
                setText(ID_HEADER_NAME, "Couldn't load profile")
                Toast.makeText(this, "Could not load profile: ${e.message}", Toast.LENGTH_LONG).show()
            }
    }

    // Trims the text and reduces each run of whitespace to one space.
    private fun collapseSpaces(text: String): String = text.trim().replace(SPACES, " ")

    // ---------- Constants ----------

    // Holds the log tag, whitespace pattern and view id names.
    companion object {
        // Log tag for this screen.
        private const val TAG = "UserSettings"
        // Matches runs of whitespace.
        private val SPACES = Regex("\\s+")

        // Id name of the header name text.
        private const val ID_HEADER_NAME = "tvName"
        // Id name of the email field.
        private const val ID_EMAIL = "etEmail"
    }
}