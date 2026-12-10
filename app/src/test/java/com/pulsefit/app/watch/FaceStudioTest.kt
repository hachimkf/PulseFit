package com.pulsefit.app.watch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Builds studio designs into face files: build/faces/studio_<name>.png (preview) and .bin (installable). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class FaceStudioTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val dir = File("build/faces").apply { mkdirs() }

    private fun save(name: String, b: FaceStudio.Built) {
        File(dir, "studio_$name.bin").writeBytes(b.file)
        File(dir, "studio_$name.png").outputStream().use { b.preview.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("studio_$name: ${b.file.size} bytes")
    }

    private fun le16(b: ByteArray, at: Int) = (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8)

    @Test fun starter() {
        val d = FaceStudio.starter()
        val b = FaceStudio.build(ctx, d)
        save("starter", b)
        assertTrue(b.file.size <= FaceStudio.MAX_FILE)
        // The header must match the decoded store format.
        assertEquals(0x23, b.file[0].toInt())
        assertEquals(0x15E, le16(b.file, 0x0E))
        // Heart-rate value sits where the layer says (x), centre-aligned (code 2).
        val hr = d.layers.first { it.live == LiveKind.HeartRate }
        assertEquals(hr.x.toInt(), le16(b.file, 0x1A4))
        assertEquals(2, b.file[0x1A3].toInt())
    }

    /** Every layer kind at once, including a photo and a translucent PNG sticker. */
    @Test fun everything() {
        val photo = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888).also { b ->
            val c = Canvas(b)
            for (y in 0 until 400 step 20) c.drawRect(0f, y.toFloat(), 600f, y + 20f, Paint().apply { color = Color.HSVToColor(floatArrayOf(y * 0.9f, 0.6f, 0.5f)) })
        }
        val sticker = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888).also { Canvas(it).drawCircle(60f, 60f, 50f, Paint().apply { color = 0x80FFD54F.toInt() }) }
        FaceStudio.putImage("test_photo.png", photo)
        FaceStudio.putImage("test_sticker.png", sticker)
        var id = 100L
        val d = FaceDesign(
            layers = listOf(
                Layer(id++, LayerKind.Fill, color = 0xFF4A1C2E.toInt(), color2 = 0xFF000000.toInt()),
                Layer(id++, LayerKind.Image, image = "test_photo.png", opacity = 0.6f),
                Layer(id++, LayerKind.Image, image = "test_sticker.png", x = 360f, y = 120f, scale = 0.3f),
                Layer(id++, LayerKind.Shape, shape = ShapeKind.Arc, size = 215f, stroke = 10f, sweep = 200f, color = 0xFFFFB59A.toInt(), color2 = 0xFF3A2219.toInt()),
                Layer(id++, LayerKind.Shape, shape = ShapeKind.Rect, y = 360f, size = 80f, height = 26f, color = 0xCC202124.toInt()),
                Layer(id++, LayerKind.Text, text = "PULSE", y = 70f, size = 26f, face = NumberFace.Wide, color = 0xFFC4C7C5.toInt(), rotation = 0f),
                Layer(id++, LayerKind.Icon, icon = IconKind.Bolt, x = FaceStudio.C - 50, y = 360f, size = 26f, color = 0xFF8BD8B5.toInt()),
                Layer(id++, LayerKind.Live, live = LiveKind.Time, y = 200f),
                Layer(id++, LayerKind.Live, live = LiveKind.Date, y = 290f),
                Layer(id++, LayerKind.Live, live = LiveKind.Battery, x = FaceStudio.C + 10, y = 360f),
                Layer(id++, LayerKind.Live, live = LiveKind.Kcal, x = 120f, y = 250f),
            ),
            time = NumberStyle(NumberFace.Heavy, 150f, 0xFFFFFFFF.toInt(), 0xFFFFB59A.toInt()),
            timeStacked = false,
        )
        val b = FaceStudio.build(ctx, d)
        save("everything", b)
        assertTrue("${b.file.size} bytes", b.file.size <= FaceStudio.MAX_FILE)
        // Steps and heart rate are absent: hidden in the corner.
        assertEquals(0, le16(b.file, 0x1CF)); assertEquals(0, le16(b.file, 0x1A4))

        val stacked = FaceStudio.build(ctx, d.copy(timeStacked = true, time = d.time.copy(size = 110f)))
        save("stacked", stacked)
    }

    @Test fun jsonRoundTrip() {
        val d = FaceStudio.starter().let { it.copy(layers = it.layers + Layer(9, LayerKind.Text, text = "Hi", rotation = 12f)) }
        assertEquals(d, FaceStudio.fromJson(FaceStudio.toJson(d)))
    }
}
