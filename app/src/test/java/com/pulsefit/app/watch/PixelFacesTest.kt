package com.pulsefit.app.watch

import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders every Pixel-style face: build/faces/<name>.png (preview) and <name>.bin (installable file). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class PixelFacesTest {
    @Test fun renderAll() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dir = File("build/faces").apply { mkdirs() }
        PixelFaces.Design.entries.forEach { d ->
            val b = PixelFaces.build(ctx, d)
            File(dir, "${d.name}.bin").writeBytes(b.file)
            File(dir, "${d.name}.png").outputStream().use { b.preview.compress(Bitmap.CompressFormat.PNG, 100, it) }
            println("${d.name}: ${b.file.size} bytes")
        }
    }

    @Test fun renderStyles() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dir = File("build/styles").apply { mkdirs() }
        StyleDials.presets.forEach { p ->
            val b = StyleDials.build(ctx, p)
            File(dir, "${p.id}.bin").writeBytes(b.file)
            File(dir, "${p.id}.png").outputStream().use { b.preview.compress(Bitmap.CompressFormat.PNG, 100, it) }
            println("${p.id}: ${b.file.size} bytes")
        }
    }
}
