package com.pulsefit.app.watch

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Rebuilds a decoded store face with our encoder (local only: needs the decoded PNGs from the scratch folder). */
class FaceFileRoundTripTest {
    private val dir = File(System.getProperty("faceRt") ?: "/private/tmp/claude-501/s/161870905395/scratchpad/facetool/rt")

    private fun argb(name: String): Triple<Int, Int, IntArray> {
        val b = java.nio.ByteBuffer.wrap(File(dir, name.replace(".png", ".argb")).readBytes())
        val w = b.int; val h = b.int
        return Triple(w, h, IntArray(w * h) { b.int })
    }

    @Test fun roundTrip() {
        assumeTrue(dir.isDirectory)
        val fonts = (0..3).map { g ->
            val gl = (0..9).map { argb("f${g}_$it.png") }
            MoYoungFaceFile.Font(gl[0].first, gl[0].second, gl.map { it.third })
        }
        val P = MoYoungFaceFile::Pos
        val layout = MoYoungFaceFile.Layout(
            hourTens = P(273, 158), hourUnits = P(359, 158), minuteTens = P(273, 255), minuteUnits = P(356, 255),
            monthTens = P(47, 141), monthUnits = P(83, 141), dayTens = P(148, 141), dayUnits = P(184, 141),
            heartRate = P(221, 44), steps = P(109, 221), kcal = P(215, 370), battery = P(138, 296),
        )
        val out = MoYoungFaceFile.build(argb("bg.png").third, argb("thumb.png").third, fonts, layout, argb("img23.png").third)
        File("build/roundtrip.bin").writeBytes(out)
        println("roundtrip ${out.size} bytes")
    }
}
