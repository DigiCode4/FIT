package com.example.fit

import android.os.Bundle
import android.widget.Button
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class changeProfile : AppCompatActivity() {

    private val pickImage = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) findViewById<ImageView>(R.id.imgProfilePreview).setImageURI(uri)
    }

    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) findViewById<ImageView>(R.id.imgProfilePreview).setImageBitmap(bmp)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_change_profile)
        window.setBackgroundDrawableResource(android.R.color.transparent)

        findViewById<Button>(R.id.btnChooseFromLibrary).setOnClickListener {
            pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        findViewById<Button>(R.id.btnTakePhoto).setOnClickListener { takePhoto.launch(null) }
        findViewById<Button>(R.id.btnCancel).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnSave).setOnClickListener {
            Toast.makeText(this, "Profile picture updated", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}