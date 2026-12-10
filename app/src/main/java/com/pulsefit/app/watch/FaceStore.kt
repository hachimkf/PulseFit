package com.pulsefit.app.watch

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** Dial kinds from HANDOVER §6.1. Built-ins here are PulseFit's own original designs. */
enum class FaceId(val title: String, val dialType: DialType) {
    Rings("Pulse Rings", DialType.Bin),
    Neon("Neon", DialType.Bin),
    Analog("Classic", DialType.Bin),
    Aurora("Aurora", DialType.Bin),
    Sport("Sport", DialType.Bin),
    Photo("My photo", DialType.Custom),
}

enum class DialType { Custom, InWatch, Bin, Other }

enum class TimePosition { Top, Center, Bottom }

enum class Complication(val label: String) { Date("Date"), Steps("Steps"), Heart("Heart"), Battery("Battery"), Off("Off") }

data class CustomDial(
    val timePosition: TimePosition = TimePosition.Center,
    val top: Complication = Complication.Date,
    val bottom: Complication = Complication.Steps,
    val textColor: Long = 0xFFFFFFFF,
    val hasPhoto: Boolean = false,
    val photoVersion: Int = 0,
)

/** Persists the selected face and the custom photo-dial layout (§6.3 layout object). */
object FaceStore {
    private lateinit var prefs: SharedPreferences
    private lateinit var photoFile: File

    private val _selected = MutableStateFlow(FaceId.Rings)
    val selected: StateFlow<FaceId> = _selected.asStateFlow()

    private val _custom = MutableStateFlow(CustomDial())
    val custom: StateFlow<CustomDial> = _custom.asStateFlow()

    private val _photo = MutableStateFlow<Bitmap?>(null)
    val photo: StateFlow<Bitmap?> = _photo.asStateFlow()

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("faces", Context.MODE_PRIVATE)
        photoFile = File(context.filesDir, "dial_photo.jpg")
        _selected.value = runCatching { FaceId.valueOf(prefs.getString("selected", FaceId.Rings.name)!!) }.getOrDefault(FaceId.Rings)
        _custom.value = CustomDial(
            timePosition = runCatching { TimePosition.valueOf(prefs.getString("time_pos", "Center")!!) }.getOrDefault(TimePosition.Center),
            top = runCatching { Complication.valueOf(prefs.getString("top", "Date")!!) }.getOrDefault(Complication.Date),
            bottom = runCatching { Complication.valueOf(prefs.getString("bottom", "Steps")!!) }.getOrDefault(Complication.Steps),
            textColor = prefs.getLong("text_color", 0xFFFFFFFF),
            hasPhoto = photoFile.exists(),
        )
        if (photoFile.exists()) _photo.value = runCatching { BitmapFactory.decodeFile(photoFile.path) }.getOrNull()
    }

    fun select(id: FaceId) {
        _selected.value = id
        prefs.edit().putString("selected", id.name).apply()
    }

    fun updateCustom(c: CustomDial) {
        _custom.value = c
        prefs.edit()
            .putString("time_pos", c.timePosition.name)
            .putString("top", c.top.name)
            .putString("bottom", c.bottom.name)
            .putLong("text_color", c.textColor)
            .apply()
    }

    /** Copies + center-crops the picked photo to a square 480×480 JPEG owned by the app. */
    suspend fun setPhoto(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 480 && bounds.outHeight / (sample * 2) >= 480) sample *= 2
            val src = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@runCatching false
            val side = minOf(src.width, src.height)
            val square = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
            val scaled = Bitmap.createScaledBitmap(square, 480, 480, true)
            photoFile.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            _photo.value = scaled
            _custom.value = _custom.value.copy(hasPhoto = true, photoVersion = _custom.value.photoVersion + 1)
            true
        }.getOrDefault(false)
    }
}
