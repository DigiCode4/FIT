package com.example.fit

import android.graphics.Bitmap
import android.os.Bundle
import android.widget.Button
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

// Dialog-style screen for picking or taking a new profile picture.
class changeProfile : AppCompatActivity() {

    // ---------- Properties ----------

    // Photo picked or taken but not yet saved.
    private var selected: Bitmap? = null
    // Launches the photo picker and previews the chosen image.
    private val pickImage = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val bmp = PhotoCodec.fromUri(this, uri)
            if (bmp != null) setPhoto(bmp) else toast("Couldn't read that image")
        }
    }

    // Launches the camera and previews the returned thumbnail.
    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) setPhoto(bmp)
    }

    // ---------- Lifecycle ----------

    // Shows the current photo and wires the pick, camera, cancel and save buttons.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_change_profile)
        window.setBackgroundDrawableResource(android.R.color.transparent)

        FitRepo.loadProfile().addOnSuccessListener { doc ->
            val current = PhotoCodec.fromBase64(doc.getString("photoBase64"))
            if (current != null && selected == null) {
                findViewById<ImageView>(R.id.imgProfilePreview).setImageBitmap(current)
            }
        }

        val btnSave = findViewById<Button>(R.id.btnSave)

        findViewById<Button>(R.id.btnChooseFromLibrary).setOnClickListener {
            pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        findViewById<Button>(R.id.btnTakePhoto).setOnClickListener { takePhoto.launch(null) }
        findViewById<Button>(R.id.btnCancel).setOnClickListener { finish() }

        btnSave.setOnClickListener {
            val bmp = selected
            if (bmp == null) {
                toast("Choose or take a photo first")
                return@setOnClickListener
            }

            val encoded = PhotoCodec.toBase64(bmp)

            btnSave.isEnabled = false
            FitRepo.updateProfile(mapOf("photoBase64" to encoded))
                .addOnSuccessListener {
                    ProfilePhoto.set(PhotoCodec.fromBase64(encoded))
                    toast("Profile picture updated")
                    finish()
                }
                .addOnFailureListener { e ->
                    btnSave.isEnabled = true
                    toast(e.message ?: "Couldn't save picture")
                }
        }
    }

    // ---------- Rendering ----------

    // Stores the new selection and previews it.
    private fun setPhoto(bmp: Bitmap) {
        selected = bmp
        findViewById<ImageView>(R.id.imgProfilePreview).setImageBitmap(bmp)
    }

    // Shows a long toast message.
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}