package com.example.fit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID
// Firestore access for the user's profile, settings, measurements and sets.
object FitRepo {

    // ---------- Properties ----------

    // Fallback values for settings the user has not saved.
    val DEFAULT_SETTINGS: Map<String, Any> = mapOf("units" to "metric")
    private val db get() = FirebaseFirestore.getInstance()

    // ---------- Profile ----------

    // Fetches the user document.
    fun loadProfile(): Task<DocumentSnapshot> =
        userRef()?.get() ?: notSignedIn()

    // Merges the given fields into the user document.
    fun updateProfile(fields: Map<String, Any>): Task<Void> =
        userRef()?.set(fields, SetOptions.merge()) ?: notSignedIn()

    // ---------- Settings ----------

    // Layers saved settings over defaults, so missing keys never come back null.
    fun loadSettings(): Task<Map<String, Any>> = loadProfile().continueWith { task ->
        @Suppress("UNCHECKED_CAST")
        val saved = task.result?.get("settings") as? Map<String, Any> ?: emptyMap()
        DEFAULT_SETTINGS + saved
    }

    // Merges changed settings into the user document.
    fun saveSettings(changes: Map<String, Any>): Task<Void> =
        updateProfile(mapOf("settings" to changes))

    // ---------- Measurements ----------

    // Computes BMI, then batch-writes a history entry and the latest values.
    fun saveMeasurement(weightKg: Double, heightCm: Double): Task<Void> {
        val user = userRef() ?: return notSignedIn()
        val meters = heightCm / 100.0
        val bmi = weightKg / (meters * meters)

        val batch = db.batch()
        batch.set(
            user.collection("measurements").document(),
            mapOf(
                "weight" to weightKg,
                "height" to heightCm,
                "bmi" to bmi,
                "createdAt" to FieldValue.serverTimestamp()
            )
        )
        batch.set(
            user,
            mapOf(
                "weight" to weightKg,
                "height" to heightCm,
                "bmi" to bmi,
                "measuredAt" to FieldValue.serverTimestamp()
            ),
            SetOptions.merge()
        )
        return batch.commit()
    }

    // Fetches measurements, newest first, up to the limit.
    fun measurementHistory(limit: Long = 30): Task<QuerySnapshot> =
        userRef()?.collection("measurements")
            ?.orderBy("createdAt", Query.Direction.DESCENDING)
            ?.limit(limit)
            ?.get() ?: notSignedIn()

    // ---------- Workout sets ----------

    // Creates a unique id for a workout session.
    fun newSessionId(): String = UUID.randomUUID().toString()

    // Adds one completed set to the rep history.
    fun saveSet(sessionId: String, setNumber: Int, reps: Int): Task<DocumentReference> =
        userRef()?.collection("repStats")?.add(
            mapOf(
                "sessionId" to sessionId,
                "setNumber" to setNumber,
                "reps" to reps,
                "createdAt" to FieldValue.serverTimestamp()
            )
        ) ?: notSignedIn()

    // Fetches sets, newest first, up to the limit.
    fun recentSets(limit: Long = 50): Task<QuerySnapshot> =
        userRef()?.collection("repStats")
            ?.orderBy("createdAt", Query.Direction.DESCENDING)
            ?.limit(limit)
            ?.get() ?: notSignedIn()

    // ---------- Shared helpers ----------

    // Returns the signed-in user's document, or null if signed out.
    private fun userRef(): DocumentReference? =
        FirebaseAuth.getInstance().currentUser?.uid?.let { db.collection("users").document(it) }

    // Returns an already-failed task for signed-out calls.
    private fun <T> notSignedIn(): Task<T> =
        Tasks.forException(IllegalStateException("Not signed in"))
}

// Converts photos between URIs, bitmaps and Base64 strings.
object PhotoCodec {

    // ---------- Constants ----------

    // Pixel size photos are reduced toward; encoded images never exceed it.
    private const val MAX_SIDE = 256

    // ---------- Reading images ----------

    // Decodes a downsampled, upright bitmap from a URI, or null on failure.
    fun fromUri(context: Context, uri: Uri): Bitmap? = try {
        val resolver = context.contentResolver

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }

        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_SIDE && bounds.outHeight / (sample * 2) >= MAX_SIDE) {
            sample *= 2
        }

        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        val degrees = resolver.openInputStream(uri)?.use { exifDegrees(it) } ?: 0

        if (bmp != null && degrees != 0) rotate(bmp, degrees) else bmp
    } catch (e: Exception) {
        null
    }

    // Reads the rotation in degrees from the image's EXIF data.
    private fun exifDegrees(input: InputStream): Int =
        when (ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }

    // Returns the bitmap rotated by the given degrees.
    private fun rotate(bmp: Bitmap, degrees: Int): Bitmap =
        Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)

    // ---------- Encoding ----------

    // Scales down if needed and encodes the bitmap as a Base64 JPEG.
    fun toBase64(bitmap: Bitmap): String {
        val scale = MAX_SIDE.toFloat() / maxOf(bitmap.width, bitmap.height)
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else bitmap
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 80, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    // Decodes a Base64 string to a bitmap, or null if empty or invalid.
    fun fromBase64(data: String?): Bitmap? {
        if (data.isNullOrEmpty()) return null
        return try {
            val bytes = Base64.decode(data, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}