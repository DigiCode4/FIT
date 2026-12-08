package com.example.fit

import android.app.Activity
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.ImageView
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import com.google.firebase.auth.FirebaseAuth
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.min

// Loads, caches and displays the signed-in user's round profile photo.
object ProfilePhoto {

    // ---------- State ----------

    // Log tag.
    private const val TAG = "ProfilePhoto"
    private var cachedUid: String? = null
    private var cachedBitmap: Bitmap? = null
    private val pending = HashMap<String, MutableList<WeakReference<ImageView>>>()
    private val originals = WeakHashMap<ImageView, Original>()
    private val mainHandler = Handler(Looper.getMainLooper())

    private class Original(
        val background: Drawable?,
        val image: Drawable?,
        val scaleType: ImageView.ScaleType,
        val paddingStart: Int,
        val paddingTop: Int,
        val paddingEnd: Int,
        val paddingBottom: Int
    )

    fun load(view: ImageView) {
        if (!isMainThread()) {
            view.post { load(view) }
            return
        }
        try {
            val uid = currentUid()
            if (uid == null) {
                showDefault(view)
                return
            }

            if (cachedUid == uid) {
                val bmp = cachedBitmap
                if (bmp != null) applyPhoto(view, bmp) else showDefault(view)
                return
            }

            showDefault(view)

            val waiting = pending[uid]
            if (waiting != null) {
                waiting.add(WeakReference(view))
                return
            }
            val list = mutableListOf(WeakReference(view))
            pending[uid] = list
            fetch(uid, list)
        } catch (e: Exception) {
            Log.w(TAG, "load failed", e)
        }
    }

    private fun fetch(uid: String, list: MutableList<WeakReference<ImageView>>) {
        try {
            FitRepo.loadProfile()
                .addOnSuccessListener { doc ->
                    try {
                        val stillPending = pending[uid] === list
                        if (stillPending) pending.remove(uid)
                        if (!stillPending || currentUid() != uid) return@addOnSuccessListener

                        val bmp = PhotoCodec.fromBase64(doc.getString("photoBase64"))?.let { square(it) }
                        cachedUid = uid
                        cachedBitmap = bmp

                        for (ref in list) {
                            val v = ref.get() ?: continue
                            if (!isUsable(v)) continue
                            if (bmp != null) applyPhoto(v, bmp) else showDefault(v)
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "apply failed", e)
                    }
                }
                .addOnFailureListener { e ->
                    if (pending[uid] === list) pending.remove(uid)
                    Log.w(TAG, "fetch failed", e)
                }
        } catch (e: Exception) {
            if (pending[uid] === list) pending.remove(uid)
            Log.w(TAG, "fetch failed", e)
        }
    }

    private fun isUsable(view: View): Boolean {
        var c = view.context
        while (c is ContextWrapper) {
            if (c is Activity) return !c.isFinishing && !c.isDestroyed
            c = c.baseContext
        }
        return true
    }

    private fun applyPhoto(view: ImageView, bitmap: Bitmap) {
        if (view !in originals) originals[view] = capture(view)

        val drawable = RoundedBitmapDrawableFactory.create(view.resources, bitmap)
        drawable.setCircular(true)

        view.background = null
        view.setPaddingRelative(0, 0, 0, 0)
        view.scaleType = ImageView.ScaleType.FIT_CENTER
        view.setImageDrawable(drawable)
    }

    private fun capture(view: ImageView) = Original(
        background = view.background,
        image = view.drawable,
        scaleType = view.scaleType,
        paddingStart = view.paddingStart,
        paddingTop = view.paddingTop,
        paddingEnd = view.paddingEnd,
        paddingBottom = view.paddingBottom
    )

    private fun showDefault(view: ImageView) {
        val o = originals.remove(view) ?: return
        view.setImageDrawable(o.image)
        view.background = o.background
        view.scaleType = o.scaleType
        view.setPaddingRelative(o.paddingStart, o.paddingTop, o.paddingEnd, o.paddingBottom)
    }


    fun set(bitmap: Bitmap?) {
        if (!isMainThread()) {
            mainHandler.post { set(bitmap) }
            return
        }
        try {
            val uid = currentUid() ?: return
            pending.remove(uid)
            cachedUid = uid
            cachedBitmap = bitmap?.let { square(it) }
        } catch (e: Exception) {
            Log.w(TAG, "set failed", e)
        }
    }


    private fun square(src: Bitmap): Bitmap {
        if (src.width == src.height) return src
        val side = min(src.width, src.height)
        return Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
    }

    private fun currentUid(): String? = try {
        FirebaseAuth.getInstance().currentUser?.uid
    } catch (e: Exception) {
        null
    }

    private fun isMainThread() = Looper.myLooper() == Looper.getMainLooper()
}