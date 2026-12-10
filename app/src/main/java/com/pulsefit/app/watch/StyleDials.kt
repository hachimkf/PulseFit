package com.pulsefit.app.watch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.pulsefit.app.watch.AnalogFaces.C
import com.pulsefit.app.watch.AnalogFaces.capOf
import com.pulsefit.app.watch.AnalogFaces.day
import com.pulsefit.app.watch.AnalogFaces.fill
import com.pulsefit.app.watch.AnalogFaces.hand
import com.pulsefit.app.watch.AnalogFaces.label
import com.pulsefit.app.watch.AnalogFaces.polar
import com.pulsefit.app.watch.AnalogFaces.stroke
import com.pulsefit.app.watch.AnalogFaces.textPaint
import com.pulsefit.app.watch.AnalogFaces.tick
import com.pulsefit.app.watch.AnalogFaces.weekday
import com.pulsefit.app.watch.MoYoungFaceFile.Pos
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Ready-made analog faces in four styles, each drawn from scratch (no photos, no brand marks): huge warped numerals,
 * an aventurine starfield with rose-gold sub-dials, a wave illustration with polished bar indices, and a sunny
 * coloured dial with bar indices. Outside the round dial every pixel is #000000.
 */
object StyleDials {
    enum class Style { Swirl, Aventurine, Wave, Sunray }

    class Preset(val id: String, val title: String, val style: Style, val palette: IntArray)

    private fun rgb(v: Long) = v.toInt()

    /** The default set shown in the app. palette meaning depends on the style (see each draw function). */
    val presets: List<Preset> = listOf(
        // Swirl: numeral, background glow, accent (insert / seconds)
        Preset("swirl-cream", "Swirl Cream", Style.Swirl, intArrayOf(rgb(0xFFF1E6CF), rgb(0xFF3A3A3A), rgb(0xFFE53935))),
        Preset("swirl-sage", "Swirl Sage", Style.Swirl, intArrayOf(rgb(0xFFC9D8B6), rgb(0xFF2F3A2C), rgb(0xFFFF8A65))),
        Preset("swirl-peach", "Swirl Peach", Style.Swirl, intArrayOf(rgb(0xFFFFC9A8), rgb(0xFF3D2E28), rgb(0xFF4FC3F7))),
        // Aventurine: dial dark, dial light, fleck, metal light, metal dark
        Preset("aventurine-navy", "Aventurine Navy", Style.Aventurine, intArrayOf(rgb(0xFF0A1230), rgb(0xFF1C2A5C), rgb(0xFFE8C9A0), rgb(0xFFF3C9AE), rgb(0xFFA8664C))),
        Preset("aventurine-green", "Aventurine Green", Style.Aventurine, intArrayOf(rgb(0xFF06201A), rgb(0xFF12443A), rgb(0xFFE9D9A6), rgb(0xFFF1D9A0), rgb(0xFF9C7A3C))),
        Preset("aventurine-black", "Aventurine Black", Style.Aventurine, intArrayOf(rgb(0xFF050507), rgb(0xFF1A1A22), rgb(0xFFDADDE6), rgb(0xFFE6E8EE), rgb(0xFF8A8F99))),
        // Wave: deep, mid, light, foam, sky
        Preset("wave-blue", "Wave Blue", Style.Wave, intArrayOf(rgb(0xFF0B1E4A), rgb(0xFF1D4E9E), rgb(0xFF4F86D6), rgb(0xFFDCE8F5), rgb(0xFF8FA6C4))),
        Preset("wave-red", "Wave Red", Style.Wave, intArrayOf(rgb(0xFF3A0A0E), rgb(0xFF8E1C22), rgb(0xFFD2503F), rgb(0xFFF6E3D3), rgb(0xFFC9A58E))),
        // Sunray: dial centre, dial edge, index ink
        Preset("sunray-turquoise", "Sunray Turquoise", Style.Sunray, intArrayOf(rgb(0xFF9FE7E1), rgb(0xFF62CBC4), rgb(0xFF101010))),
        Preset("sunray-salmon", "Sunray Salmon", Style.Sunray, intArrayOf(rgb(0xFFFFC1A6), rgb(0xFFF08F70), rgb(0xFF101010))),
        Preset("sunray-olive", "Sunray Olive", Style.Sunray, intArrayOf(rgb(0xFF8E9A5B), rgb(0xFF5C6A33), rgb(0xFFF2F2EA))),
        Preset("sunray-ice", "Sunray Ice", Style.Sunray, intArrayOf(rgb(0xFFDDEFFB), rgb(0xFFA9CFEA), rgb(0xFF0E2233))),
    )

    internal fun dial(ctx: Context, p: Preset): AnalogFaces.Dial = when (p.style) {
        Style.Swirl -> swirl(ctx, p.palette)
        Style.Aventurine -> aventurine(ctx, p.palette)
        Style.Wave -> wave(ctx, p.palette)
        Style.Sunray -> sunray(ctx, p.palette)
    }

    fun preview(ctx: Context, p: Preset): Bitmap = AnalogFaces.preview(dial(ctx, p))

    fun build(ctx: Context, p: Preset): PixelFaces.Built {
        val d = dial(ctx, p); val pv = AnalogFaces.preview(d)
        return PixelFaces.Built(AnalogFaces.file(d, pv), pv)
    }

    // ───────── shared ─────────

    private const val S = MoYoungFaceFile.SIZE
    private const val R = 233f

    /** Black square with a round dial clipped in it. */
    private fun dialCanvas(): Pair<Bitmap, Canvas> {
        val b = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.BLACK)
        c.clipPath(Path().apply { addCircle(C, C, R, Path.Direction.CW) })
        return b to c
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(s: Int) = (((a shr s) and 0xFF) * (1 - t) + ((b shr s) and 0xFF) * t).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** Polished bar: bright centre line, darker edges, thin dark outline. */
    private fun bar(c: Canvas, deg: Double, r1: Float, r2: Float, w: Float, outline: Int = 0xFF2A2A2A.toInt()) {
        c.save(); c.rotate(deg.toFloat(), C, C)
        val rect = RectF(C - w / 2, C - r2, C + w / 2, C - r1)
        c.drawRoundRect(rect, w * 0.3f, w * 0.3f, fill(outline))
        val inner = RectF(rect.left + 1.2f, rect.top + 1.2f, rect.right - 1.2f, rect.bottom - 1.2f)
        c.drawRoundRect(inner, w * 0.25f, w * 0.25f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(inner.left, 0f, inner.right, 0f,
                intArrayOf(0xFF9AA0A8.toInt(), 0xFFFFFFFF.toInt(), 0xFFB8BEC6.toInt(), 0xFFF4F6F8.toInt()), null, Shader.TileMode.CLAMP)
        })
        c.restore()
    }

    /** Smooth sample of an ARGB image (straight alpha) at a fractional position. */
    private fun bilinear(src: IntArray, fx: Float, fy: Float): Int {
        val x0 = kotlin.math.floor(fx).toInt(); val y0 = kotlin.math.floor(fy).toInt()
        val tx = fx - x0; val ty = fy - y0
        var a = 0f; var r = 0f; var g = 0f; var b = 0f
        for ((dx, dy, w) in listOf(Triple(0, 0, (1 - tx) * (1 - ty)), Triple(1, 0, tx * (1 - ty)), Triple(0, 1, (1 - tx) * ty), Triple(1, 1, tx * ty))) {
            val x = x0 + dx; val y = y0 + dy
            if (x !in 0 until S || y !in 0 until S) continue
            val p = src[y * S + x]; val pa = (p ushr 24) * w
            a += pa; r += ((p shr 16) and 0xFF) * pa; g += ((p shr 8) and 0xFF) * pa; b += (p and 0xFF) * pa
        }
        if (a <= 0f) return 0
        return (a.toInt().coerceIn(0, 255) shl 24) or ((r / a).toInt() shl 16) or ((g / a).toInt() shl 8) or (b / a).toInt()
    }

    // ───────── 1 · Swirl: huge bold numerals bent around the edge ─────────

    private fun swirl(ctx: Context, pal: IntArray): AnalogFaces.Dial {
        val (ink, glow, accent) = Triple(pal[0], pal[1], pal[2])
        // Draw the four numerals flat and very large, then bend them with a radial warp so they swirl into the rim.
        val flat = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888)
        val fc = Canvas(flat)
        val num = textPaint(ctx, 900, 250f, ink, wdth = 75)
        fun put(t: String, x: Float, y: Float, rot: Float) {
            val r = android.graphics.Rect(); num.getTextBounds(t, 0, t.length, r)
            fc.save(); fc.translate(x, y); fc.rotate(rot); fc.drawText(t, 0f, -r.exactCenterY(), num); fc.restore()
        }
        put("12", C, C - 140, 0f); put("3", C + 150, C, 0f); put("6", C, C + 146, 0f); put("9", C - 150, C, 0f)
        val src = IntArray(S * S).also { flat.getPixels(it, 0, S, 0, 0, S, S) }
        val out = IntArray(S * S)
        for (y in 0 until S) for (x in 0 until S) {
            val dx = x - C; val dy = y - C
            val r = sqrt(dx * dx + dy * dy)
            if (r > R) continue
            val t = r / R
            // Push content outward (centre stays clear) and twist it a little with the radius.
            val rs = R * t.toDouble().pow(0.85).toFloat()
            val twist = (0.28 * t * t * t).toFloat()
            val a = kotlin.math.atan2(dy, dx) - twist
            out[y * S + x] = bilinear(src, C + rs * cos(a), C + rs * sin(a))
        }
        val warped = Bitmap.createBitmap(out, S, S, Bitmap.Config.ARGB_8888)
        val (bg, c) = dialCanvas()
        c.drawCircle(C, C, R, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(C, C, R, intArrayOf(Color.BLACK, Color.BLACK, glow), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        })
        c.drawBitmap(warped, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        // Soft edge falloff.
        c.drawCircle(C, C, R, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(C, C, R, intArrayOf(0x00000000, 0x00000000, 0x99000000.toInt()), floatArrayOf(0f, 0.86f, 1f), Shader.TileMode.CLAMP)
        })
        // Date pill under the centre: weekday + day.
        val pill = RectF(C - 50, C + 58, C + 50, C + 86)
        c.drawRoundRect(pill, 14f, 14f, fill(ink))
        val wk = weekday(ctx, 17f, Color.BLACK, Pos((C - 18).toInt(), pill.centerY().toInt()), 600)
        val (dd, digits) = day(ctx, 18f, Color.BLACK, Pos((C + 26).toInt(), pill.centerY().toInt()), 700)
        val hour = hand(112, 16, 18f, 14f, ink, inner = accent)
        val minute = hand(172, 16, 14f, 10f, ink, outline = 3.5f)
        val second = hand(192, 40, 2.5f, 2f, accent, disc = 5f)
        return AnalogFaces.Dial(bg, hour, minute, second, capOf(6f, accent, accent), dd, wk) { p -> digits.draw(p, "12", dd.tens.x, dd.tens.y) }
    }

    // ───────── 2 · Aventurine: starfield, rose-gold bezel, stone markers, three sub-dials ─────────

    private fun aventurine(ctx: Context, pal: IntArray): AnalogFaces.Dial {
        val (deep, mid, fleck) = Triple(pal[0], pal[1], pal[2]); val metal = pal[3]; val metalDark = pal[4]
        val (bg, c) = dialCanvas()
        c.drawCircle(C, C, R, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(C - 40, C - 60, R * 1.2f, intArrayOf(mid, deep), null, Shader.TileMode.CLAMP)
        })
        val rnd = java.util.Random(7)
        repeat(1700) {
            val a = rnd.nextDouble() * 2 * PI; val r = sqrt(rnd.nextDouble()).toFloat() * 212f
            val x = C + r * cos(a).toFloat(); val y = C + r * sin(a).toFloat()
            val big = rnd.nextFloat() < 0.06f
            val col = if (rnd.nextFloat() < 0.75f) fleck else 0xFFFFFFFF.toInt()
            val alpha = (if (big) 230 else 90 + rnd.nextInt(130)) shl 24
            c.drawCircle(x, y, if (big) 1.6f else 0.5f + rnd.nextFloat() * 0.7f, fill((col and 0xFFFFFF) or alpha))
        }
        // Coin-edge bezel.
        c.drawCircle(C, C, 226f, stroke(metalDark, 16f, round = false))
        c.drawCircle(C, C, 226f, stroke(metal, 12f, round = false))
        for (i in 0 until 180) tick(c, i * 2.0, 221f, 233f, stroke(metalDark, 1.2f, round = false))
        c.drawCircle(C, C, 217f, stroke(metal, 1.5f))
        // Minute track.
        for (i in 0 until 60) tick(c, i * 6.0, 206f, if (i % 5 == 0) 213f else 210f, stroke((metal and 0xFFFFFF) or 0xCC000000.toInt(), if (i % 5 == 0) 2f else 1f))
        // Stone markers (double at 12), skipped where sub-dials sit.
        fun stone(x: Float, y: Float, r: Float) {
            c.drawCircle(x, y, r + 1.8f, fill(metal))
            c.drawCircle(x, y, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(x - r * 0.3f, y - r * 0.3f, r * 1.3f, intArrayOf(0xFFFFFFFF.toInt(), 0xFFC9D3E0.toInt(), 0xFF7F8A9C.toInt()), null, Shader.TileMode.CLAMP)
            })
            c.drawLine(x - r * 0.6f, y, x + r * 0.6f, y, stroke(0xAAFFFFFF.toInt(), 0.8f)); c.drawLine(x, y - r * 0.6f, x, y + r * 0.6f, stroke(0xAAFFFFFF.toInt(), 0.8f))
        }
        for (h in 0 until 12) {
            if (h == 3 || h == 6 || h == 9) continue
            val (x, y) = polar(188f, h * 30.0)
            if (h == 0) { stone(x - 9, y, 6.5f); stone(x + 9, y, 6.5f) } else stone(x, y, 6.5f)
        }
        // Guilloché sub-dials.
        fun subdial(cx: Float, cy: Float, r: Float) {
            c.drawCircle(cx, cy, r + 3, fill(metalDark))
            c.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(cx - r * 0.3f, cy - r * 0.4f, r * 1.4f, intArrayOf(mix(metal, Color.WHITE, 0.35f), metal, metalDark), null, Shader.TileMode.CLAMP)
            })
            var rr = 3f; while (rr < r) { c.drawCircle(cx, cy, rr, stroke((metalDark and 0xFFFFFF) or 0x40000000, 0.8f)); rr += 2.4f }
            for (i in 0 until 30) {
                val a = Math.toRadians(i * 12.0 - 90)
                val l = if (i % 5 == 0) 7f else 3.5f
                c.drawLine(cx + (r - l) * cos(a).toFloat(), cy + (r - l) * sin(a).toFloat(), cx + (r - 1) * cos(a).toFloat(), cy + (r - 1) * sin(a).toFloat(), stroke(metalDark, 1.2f))
            }
        }
        val sr = 46f
        subdial(C - 98, C, sr); subdial(C + 98, C, sr); subdial(C, C + 100, sr)
        val dark = mix(metalDark, Color.BLACK, 0.45f)
        // 9: weekday; 3: date; 6: moon and stars (decoration).
        val wk = weekday(ctx, 18f, dark, Pos((C - 98).toInt(), C.toInt()), 700)
        val (dd, digits) = day(ctx, 26f, dark, Pos((C + 98).toInt(), C.toInt()), 700)
        val mx = C; val my = C + 100
        // Moon window: a night-sky aperture with one moon rising and a few stars.
        c.save(); c.clipRect(mx - 40, my - 40, mx + 40, my + 4)
        c.drawCircle(mx, my + 4, 36f, fill(deep))
        c.drawCircle(mx + 8, my - 6, 11f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(mx + 4, my - 10, 14f, intArrayOf(mix(metal, Color.WHITE, 0.5f), metal), null, Shader.TileMode.CLAMP)
        })
        listOf(-22f to -14f, -14f to -24f, -26f to -2f, 22f to -22f, -4f to -28f).forEach { (dx, dy) -> c.drawCircle(mx + dx, my + dy, 1.3f, fill(metal)) }
        c.restore()
        c.drawLine(mx - 36, my + 4, mx + 36, my + 4, stroke(metalDark, 1.5f))
        // Rose-gold dauphine hands.
        val hour = hand(118, 14, 14f, 1f, metal, inner = mix(metal, Color.WHITE, 0.5f))
        val minute = hand(176, 14, 11f, 1f, metal, inner = mix(metal, Color.WHITE, 0.5f))
        val second = hand(196, 36, 2f, 1.5f, metal, disc = 5f)
        return AnalogFaces.Dial(bg, hour, minute, second, capOf(7f, metal, metalDark), dd, wk) { p -> digits.draw(p, "09", dd.tens.x, dd.tens.y) }
    }

    // ───────── 3 · Wave: our own wave illustration under polished bar indices ─────────

    private fun wave(ctx: Context, pal: IntArray): AnalogFaces.Dial {
        val deep = pal[0]; val mid = pal[1]; val light = pal[2]; val foam = pal[3]; val sky = pal[4]
        val (bg, c) = dialCanvas()
        c.drawRect(0f, 0f, S.toFloat(), S.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, S * 0.5f, mix(sky, Color.BLACK, 0.25f), sky, Shader.TileMode.CLAMP)
        })
        // Cloud curls in the sky.
        val curl = stroke(mix(foam, sky, 0.4f), 3f)
        val rnd = java.util.Random(11)
        repeat(9) {
            val x = 40f + rnd.nextFloat() * 390f; val y = 40f + rnd.nextFloat() * 120f; val r0 = 14f + rnd.nextFloat() * 18f
            val p = Path(); var first = true
            var t = 0.0; while (t < 4 * PI) { val rr = r0 * (1 - t / (4.4 * PI)).toFloat(); val px = x + rr * cos(t).toFloat(); val py = y + rr * sin(t).toFloat() * 0.8f; if (first) { p.moveTo(px, py); first = false } else p.lineTo(px, py); t += 0.2 }
            c.drawCircle(x, y, r0 * 1.05f, fill(mix(sky, foam, 0.35f))); c.drawPath(p, curl)
        }
        // Wave bands, back to front, each with fine lighter lines.
        val bands = 9
        for (k in 0 until bands) {
            val base = 150f + k * 38f
            val col = when (k % 3) { 0 -> mid; 1 -> deep; else -> light }
            val amp = 18f + (k % 4) * 6f; val freq = 0.012f + (k % 3) * 0.004f; val ph = k * 1.3f
            val p = Path().apply {
                moveTo(0f, S.toFloat()); lineTo(0f, base)
                var x = 0f; while (x <= S) { lineTo(x, base + amp * sin(x * freq + ph) + 8f * sin(x * freq * 3.1f + ph * 2)); x += 4f }
                lineTo(S.toFloat(), S.toFloat()); close()
            }
            c.drawPath(p, fill(col))
            for (l in 1..4) {
                val q = Path(); var x = 0f; var first = true
                while (x <= S) { val y = base + l * 7f + amp * sin(x * freq + ph + l * 0.15f) + 8f * sin(x * freq * 3.1f + ph * 2); if (first) { q.moveTo(x, y); first = false } else q.lineTo(x, y); x += 4f }
                c.drawPath(q, stroke((mix(col, foam, 0.45f) and 0xFFFFFF) or 0x99000000.toInt(), 1.4f))
            }
        }
        // The big curl breaking from the left.
        val cx = 170f; val cy = 205f
        for (layer in 0 until 3) {
            val p = Path(); var first = true; var t = 0.0
            while (t < 3.2 * PI) {
                val rr = (95f - layer * 10f) * (1 - t / (3.6 * PI)).toFloat()
                val px = cx + rr * cos(t + PI).toFloat(); val py = cy + rr * sin(t + PI).toFloat()
                if (first) { p.moveTo(px, py); first = false } else p.lineTo(px, py); t += 0.08
            }
            c.drawPath(p, stroke(if (layer == 0) foam else mix(light, foam, 0.5f), 6f - layer * 1.5f))
        }
        // Foam claws along the crest.
        for (i in 0 until 7) { val x = cx + 20 + i * 12f; c.drawCircle(x, cy - 92 + i * 3f, 5f - i * 0.4f, fill(foam)) }
        // Minute track and polished bar indices.
        c.drawCircle(C, C, 224f, stroke(0x66000000, 14f))
        for (i in 0 until 60) tick(c, i * 6.0, 218f, if (i % 5 == 0) 230f else 226f, stroke(foam, if (i % 5 == 0) 2f else 1f))
        for (h in 0 until 12) bar(c, h * 30.0, 168f, if (h == 0) 214f else 208f, if (h == 0) 16f else 12f)
        val hour = hand(112, 18, 12f, 10f, 0xFFE9ECEF.toInt(), inner = Color.WHITE)
        val minute = hand(172, 18, 10f, 8f, 0xFFE9ECEF.toInt(), inner = Color.WHITE)
        val second = hand(194, 40, 2.5f, 2f, if (deep == rgb(0xFF0B1E4A)) 0xFFE53935.toInt() else 0xFF101820.toInt(), disc = 6f)
        return AnalogFaces.Dial(bg, hour, minute, second, capOf(8f, 0xFFD5D9DE.toInt(), 0xFF5F6368.toInt()), null, null)
    }

    // ───────── 4 · Sunray: coloured dial, polished bars (doubled at 3, 6, 9), squares on the minute track ─────────

    private fun sunray(ctx: Context, pal: IntArray): AnalogFaces.Dial {
        val (centre, edge, ink) = Triple(pal[0], pal[1], pal[2])
        val (bg, c) = dialCanvas()
        c.drawCircle(C, C, R, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(C, C, R, intArrayOf(centre, mix(centre, edge, 0.5f), edge), floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP)
        })
        // Sunburst brushing.
        for (i in 0 until 360) tick(c, i * 1.0, 20f, 232f, stroke(if (i % 2 == 0) 0x0CFFFFFF else 0x0A000000, 1f))
        // Minute track with squares at 5-minute points.
        for (i in 0 until 60) {
            if (i % 5 == 0) {
                val (x, y) = polar(216f, i * 6.0)
                c.save(); c.rotate((i * 6).toFloat(), x, y); c.drawRect(x - 5, y - 5, x + 5, y + 5, fill(ink)); c.restore()
            } else tick(c, i * 6.0, 212f, 222f, stroke(ink, 1.6f, round = false))
        }
        for (h in 0 until 12) {
            if (h % 3 == 0 && h != 0) { bar(c, h * 30.0 - 2.3, 150f, 200f, 12f); bar(c, h * 30.0 + 2.3, 150f, 200f, 12f) }
            else bar(c, h * 30.0, 156f, 200f, if (h == 0) 18f else 13f)
        }
        // Light dials get dark hands with a white lume stripe; dark dials get polished steel.
        val lightDial = (Color.red(centre) + Color.green(centre) + Color.blue(centre)) > 450
        val steel = if (lightDial) 0xFF23272B.toInt() else 0xFFE4E7EB.toInt()
        val lume = if (lightDial) 0xFFF4F6F8.toInt() else Color.WHITE
        val hour = hand(112, 18, 13f, 11f, steel, inner = lume)
        val minute = hand(176, 18, 10f, 8f, steel, inner = lume)
        val second = hand(196, 42, 2.5f, 2f, if (lightDial) 0xFF23272B.toInt() else 0xFFD0D4D9.toInt(), lollipop = 6f, lollipopAt = 150, disc = 6f)
        return AnalogFaces.Dial(bg, hour, minute, second, capOf(7f, steel, 0xFF9AA0A6.toInt()), null, null)
    }
}
