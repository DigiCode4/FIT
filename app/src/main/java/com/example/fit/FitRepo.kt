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

/**
 * Firestore layout (everything lives under the signed-in user):
 *
 * users/{uid}                     profile + latest measurement + settings
 *     firstName, lastName, birthday, contact, email   (written by Registration)
 *     weight, height, bmi, measuredAt                 (latest measurement)
 *     photoBase64                                     (small profile picture)
 *     settings { units: "metric", ... }
 * users/{uid}/measurements/{id}   weight, height, bmi, createdAt          (history)
 * users/{uid}/repStats/{id}       sessionId, setNumber, reps, createdAt   (one doc per completed set)
 *
 * Every function returns a Task, so callers attach addOnSuccessListener / addOnFailureListener.
 * If nobody is signed in, the Task fails with "Not signed in" instead of crashing.
 */
object FitRepo {

    private val db get() = FirebaseFirestore.getInstance()

    private fun userRef(): DocumentReference? =
        FirebaseAuth.getInstance().currentUser?.uid?.let { db.collection("users").document(it) }

    private fun <T> notSignedIn(): Task<T> =
        Tasks.forException(IllegalStateException("Not signed in"))

    // ---------------------------------------------------------------- profile

    fun loadProfile(): Task<DocumentSnapshot> =
        userRef()?.get() ?: notSignedIn()

    /** Merges the given fields into users/{uid}; other fields are left alone. */
    fun updateProfile(fields: Map<String, Any>): Task<Void> =
        userRef()?.set(fields, SetOptions.merge()) ?: notSignedIn()

    // ---------------------------------------------------------------- settings

    val DEFAULT_SETTINGS: Map<String, Any> = mapOf("units" to "metric")

    /** Saved settings layered on top of the defaults, so missing keys never come back null. */
    fun loadSettings(): Task<Map<String, Any>> = loadProfile().continueWith { task ->
        @Suppress("UNCHECKED_CAST")
        val saved = task.result?.get("settings") as? Map<String, Any> ?: emptyMap()
        DEFAULT_SETTINGS + saved
    }

    /** Only the keys you pass are changed, e.g. saveSettings(mapOf("units" to "imperial")). */
    fun saveSettings(changes: Map<String, Any>): Task<Void> =
        updateProfile(mapOf("settings" to changes))

    // ---------------------------------------------------------------- measurements

    /**
     * Adds a history entry AND updates the "latest" weight/height/bmi on the user doc,
     * in one atomic batch, so the profile screen keeps working as before.
     */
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

    /** Newest first. Not shown on any screen yet; use it for a history list or chart. */
    fun measurementHistory(limit: Long = 30): Task<QuerySnapshot> =
        userRef()?.collection("measurements")
            ?.orderBy("createdAt", Query.Direction.DESCENDING)
            ?.limit(limit)
            ?.get() ?: notSignedIn()

    // ---------------------------------------------------------------- rep stats

    /** One id per visit to the rep counter, so sets can be grouped into workouts later. */
    fun newSessionId(): String = UUID.randomUUID().toString()

    fun saveSet(sessionId: String, setNumber: Int, reps: Int): Task<DocumentReference> =
        userRef()?.collection("repStats")?.add(
            mapOf(
                "sessionId" to sessionId,
                "setNumber" to setNumber,
                "reps" to reps,
                "createdAt" to FieldValue.serverTimestamp()
            )
        ) ?: notSignedIn()

    /** Newest first. Not shown on any screen yet; use it for the dashboard. */
    fun recentSets(limit: Long = 50): Task<QuerySnapshot> =
        userRef()?.collection("repStats")
            ?.orderBy("createdAt", Query.Direction.DESCENDING)
            ?.limit(limit)
            ?.get() ?: notSignedIn()
}

/**
 * Profile pictures are stored as a small Base64 JPEG (256px, roughly 20-40 KB) directly in
 * the user document. Firestore documents are capped at 1 MiB, so never store full-size photos.
 */
object PhotoCodec {

    private const val MAX_SIDE = 256

    /** Reads an image from the picker, downsampled and rotated upright. Null if it can't be read. */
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

    fun fromBase64(data: String?): Bitmap? {
        if (data.isNullOrEmpty()) return null
        return try {
            val bytes = Base64.decode(data, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    private fun exifDegrees(input: InputStream): Int =
        when (ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }

    private fun rotate(bmp: Bitmap, degrees: Int): Bitmap =
        Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
}
