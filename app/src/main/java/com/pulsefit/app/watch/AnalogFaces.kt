package com.pulsefit.app.watch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.pulsefit.app.watch.MoYoungFaceFile.DayDigits
import com.pulsefit.app.watch.MoYoungFaceFile.Hand
import com.pulsefit.app.watch.MoYoungFaceFile.Pos
import com.pulsefit.app.watch.MoYoungFaceFile.Sprite
import com.pulsefit.app.watch.MoYoungFaceFile.Weekday
import com.pulsefit.app.watch.PixelFaces.Accent
import kotlin.math.cos
import kotlin.math.sin

/**
 * Analog dials on pure black (AMOLED): the background holds the dial artwork, and the watch itself turns the
 * hour, minute and second hands we draw here. Everything outside the artwork is #000000.
 */
internal object AnalogFaces {
    private const val S = MoYoungFaceFile.SIZE
    internal const val C = MoYoungFaceFile.PIVOT.toFloat()
    private const val WHITE = 0xFFF2F2F2.toInt()
    private const val GREY = 0xFF9AA0A6.toInt()
    private const val DARK = 0xFF3C4043.toInt()
    private const val FAINT = 0xFF26282B.toInt()

    class Dial(
        val bg: Bitmap,
        val hour: Hand, val minute: Hand, val second: Hand?,
        val cap: Sprite?, val day: DayDigits?, val weekday: Weekday?,
        /** Extra preview drawing (date values) under the hands. */
        val previewDate: (Canvas) -> Unit = {},
    )

    // ───────── helpers ─────────

    internal fun fill(c: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c; style = Paint.Style.FILL }
    internal fun stroke(c: Int, w: Float, round: Boolean = true) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = c; style = Paint.Style.STROKE; strokeWidth = w; strokeCap = if (round) Paint.Cap.ROUND else Paint.Cap.BUTT
    }

    internal fun polar(r: Float, deg: Double) = (C + r * cos(Math.toRadians(deg - 90))).toFloat() to (C + r * sin(Math.toRadians(deg - 90))).toFloat()

    internal fun canvas(): Pair<Bitmap, Canvas> {
        val b = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888)
        return b to Canvas(b).also { it.drawColor(Color.BLACK) }
    }

    /** Radial tick from r1 to r2 at [deg] (0 = 12 o'clock). */
    internal fun tick(c: Canvas, deg: Double, r1: Float, r2: Float, p: Paint) {
        val (x1, y1) = polar(r1, deg); val (x2, y2) = polar(r2, deg); c.drawLine(x1, y1, x2, y2, p)
    }

    /** Upright text centred on the point at radius r, angle deg. */
    internal fun label(c: Canvas, text: String, r: Float, deg: Double, p: Paint) {
        val (x, y) = polar(r, deg)
        val b = android.graphics.Rect(); p.getTextBounds(text, 0, text.length, b)
        c.drawText(text, x, y - b.exactCenterY(), p)
    }

    /** Text following the ring (tangential); flipped on the lower half so it always reads upright. */
    internal fun ringLabel(c: Canvas, text: String, r: Float, deg: Double, p: Paint) {
        val (x, y) = polar(r, deg)
        val flip = deg > 90 && deg < 270
        val b = android.graphics.Rect(); p.getTextBounds(text, 0, text.length, b)
        c.save(); c.translate(x, y); c.rotate((deg + if (flip) 180 else 0).toFloat())
        c.drawText(text, 0f, -b.exactCenterY(), p); c.restore()
    }

    internal fun textPaint(ctx: Context, wght: Int, px: Float, color: Int, wdth: Int = 100) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = PixelFaces.typeface(ctx, wght, wdth); textSize = px; this.color = color; textAlign = Paint.Align.CENTER
    }

    /**
     * Draws one hand pointing up into its own image: [len] above the pivot, [tail] below, tapering from [base] to
     * [tip] wide, with an optional disc on the pivot and a lollipop ring near the tip.
     */
    internal fun hand(
        len: Int, tail: Int, base: Float, tip: Float, color: Int,
        disc: Float = 0f, discColor: Int = color, lollipop: Float = 0f, lollipopAt: Int = 0,
        inner: Int? = null, tailWidth: Float = base, outline: Float = 0f,
    ): Hand {
        val pad = 3
        var w = kotlin.math.ceil(maxOf(base, tip, tailWidth, disc * 2, lollipop * 2 + 6) + pad * 2).toInt()
        if (w % 2 == 0) w++
        val top = maxOf(pad, (lollipop + 3).toInt())
        val pivot = top + len
        val h = pivot + maxOf(tail, disc.toInt()) + pad
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = w / 2 + 0.5f
        val tipY = (pivot - len).toFloat()
        val p = Path().apply {
            moveTo(cx - base / 2, pivot.toFloat()); lineTo(cx - tip / 2, tipY + tip / 2)
            lineTo(cx + tip / 2, tipY + tip / 2); lineTo(cx + base / 2, pivot.toFloat()); close()
        }
        if (outline > 0f) {
            c.drawPath(p, fill(Color.BLACK)); c.drawPath(p, stroke(color, outline).apply { strokeJoin = Paint.Join.ROUND })
        } else {
            c.drawPath(p, fill(color))
            c.drawCircle(cx, tipY + tip / 2, tip / 2, fill(color))
        }
        if (tail > 0) c.drawLine(cx, pivot.toFloat(), cx, (pivot + tail - tailWidth / 2), stroke(color, tailWidth))
        if (inner != null && base > 8) {
            c.drawLine(cx, pivot - len * 0.32f, cx, tipY + tip * 1.4f, stroke(inner, maxOf(2f, tip * 0.38f)))
        }
        if (lollipop > 0) {
            val ly = (pivot - lollipopAt).toFloat()
            c.drawCircle(cx, ly, lollipop, fill(Color.BLACK)); c.drawCircle(cx, ly, lollipop, stroke(color, 3f))
        }
        if (disc > 0) c.drawCircle(cx, pivot.toFloat(), disc, fill(discColor))
        val argb = IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
        return Hand(argb, w, h, pivot)
    }

    internal fun capOf(r: Float, ring: Int, centre: Int): Sprite {
        var d = (r * 2 + 4).toInt(); if (d % 2 == 0) d++
        val b = Bitmap.createBitmap(d, d, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val m = d / 2 + 0.5f
        c.drawCircle(m, m, r, fill(ring)); c.drawCircle(m, m, r * 0.42f, fill(centre))
        return Sprite(IntArray(d * d).also { b.getPixels(it, 0, d, 0, 0, d, d) }, d, d, MoYoungFaceFile.PIVOT - d / 2, MoYoungFaceFile.PIVOT - d / 2)
    }

    private val DAYS = listOf("SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT")

    /** Weekday names rendered into same-size images, centred. */
    internal fun weekday(ctx: Context, px: Float, color: Int, centre: Pos, wght: Int = 600): Weekday {
        val p = textPaint(ctx, wght, px, color)
        val r = android.graphics.Rect()
        var top = 0; var bottom = 0
        DAYS.forEach { p.getTextBounds(it, 0, it.length, r); top = minOf(top, r.top); bottom = maxOf(bottom, r.bottom) }
        val w = kotlin.math.ceil(DAYS.maxOf { p.measureText(it) }).toInt() + 4
        val h = bottom - top + 4
        val imgs = DAYS.map { d ->
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(b).drawText(d, w / 2f, (-top + 2).toFloat(), p)
            IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
        }
        return Weekday(imgs, w, h, Pos(centre.x - w / 2, centre.y - h / 2))
    }

    /** Day-of-month digits centred on [centre]. */
    internal fun day(ctx: Context, px: Float, color: Int, centre: Pos, wght: Int = 650): Pair<DayDigits, PixelFaces.Digits> {
        val d = PixelFaces.Digits(PixelFaces.typeface(ctx, wght), px, color)
        val x = centre.x - d.w; val y = centre.y - d.h / 2
        return DayDigits(d.font(), Pos(x, y), Pos(x + d.w, y)) to d
    }

    // ───────── preview ─────────

    private const val SAMPLE_DAY = 3 // Wednesday
    private const val SAMPLE_DATE = "09"

    fun preview(d: Dial): Bitmap {
        val out = d.bg.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        d.weekday?.let { w ->
            val b = Bitmap.createBitmap(w.images[SAMPLE_DAY], w.w, w.h, Bitmap.Config.ARGB_8888)
            c.drawBitmap(b, w.pos.x.toFloat(), w.pos.y.toFloat(), null)
        }
        d.previewDate(c)
        fun draw(h: Hand, deg: Float) {
            val b = Bitmap.createBitmap(h.argb, h.w, h.h, Bitmap.Config.ARGB_8888)
            c.save(); c.rotate(deg, C + 0.5f, C + 0.5f); c.drawBitmap(b, h.x.toFloat(), h.y.toFloat(), Paint(Paint.FILTER_BITMAP_FLAG)); c.restore()
        }
        // 10:09:30
        draw(d.hour, (10 + 9 / 60f) * 30f)
        draw(d.minute, (9 + 30 / 60f) * 6f)
        d.second?.let { draw(it, 30 * 6f) }
        d.cap?.let { s -> c.drawBitmap(Bitmap.createBitmap(s.argb, s.w, s.h, Bitmap.Config.ARGB_8888), s.x.toFloat(), s.y.toFloat(), null) }
        return out
    }

    fun file(d: Dial, preview: Bitmap): ByteArray {
        val thumb = Bitmap.createScaledBitmap(preview, MoYoungFaceFile.THUMB, MoYoungFaceFile.THUMB, true)
        return MoYoungFaceFile.buildAnalog(
            PixelFaces.argb(d.bg), PixelFaces.argb(thumb), d.hour, d.minute, d.second, d.cap, d.day, d.weekday,
        )
    }

    // ───────── designs ─────────

    /** Numeral rings (minutes outside, hours inside) with a date window at 3 — after Vespera (Figma Community). */
    fun chrono(ctx: Context, a: Accent): Dial {
        val (bg, c) = canvas()
        for (i in 0 until 60) {
            val deg = i * 6.0
            if (i in 13..17) continue // window
            tick(c, deg, if (i % 5 == 0) 212f else 218f, 226f, stroke(if (i % 5 == 0) GREY else DARK, if (i % 5 == 0) 2.5f else 1.5f))
        }
        val minP = textPaint(ctx, 300, 26f, GREY)
        for (m in 0 until 12) if (m != 3) ringLabel(c, "%02d".format(if (m == 0) 60 else m * 5), 192f, m * 30.0, minP)
        for (i in 0 until 48) if (i !in 11..13) tick(c, i * 7.5, 166f, if (i % 4 == 0) 174f else 170f, stroke(DARK, 1.5f))
        val hrP = textPaint(ctx, 500, 30f, WHITE)
        for (h in 1..12) if (h != 3) label(c, "$h", 140f, h * 30.0, hrP)
        // Window at 3 o'clock: weekday over day.
        val box = RectF(C + 118, C - 40, C + 214, C + 40)
        c.drawRoundRect(box, 18f, 18f, fill(0xFF111214.toInt()))
        c.drawRoundRect(box, 18f, 18f, stroke(DARK, 2f))
        c.drawLine(box.left + 2, box.top + 14, box.left + 2, box.bottom - 14, stroke(a.color, 5f))
        val wc = Pos((box.centerX() + 2).toInt(), (C - 15).toInt())
        val wk = weekday(ctx, 22f, GREY, wc, 500)
        val (dd, digits) = day(ctx, 30f, WHITE, Pos(wc.x, (C + 15).toInt()))
        val hour = hand(118, 22, 9f, 6f, WHITE, inner = Color.BLACK)
        val minute = hand(178, 22, 7f, 5f, WHITE, inner = Color.BLACK)
        val second = hand(196, 46, 3f, 2f, a.color, tailWidth = 7f, disc = 7f)
        return Dial(bg, hour, minute, second, capOf(8f, a.color, Color.BLACK), dd, wk) { p -> digits.draw(p, SAMPLE_DATE, dd.tens.x, dd.tens.y) }
    }

    /** Dots at the hours, bold rounded hands, accent second hand. */
    fun dots(ctx: Context, a: Accent): Dial {
        val (bg, c) = canvas()
        for (h in 0 until 12) {
            val (x, y) = polar(206f, h * 30.0)
            if (h % 3 == 0) c.drawCircle(x, y, 9f, fill(if (h == 0) a.color else WHITE)) else c.drawCircle(x, y, 5f, fill(GREY))
        }
        val hour = hand(112, 0, 18f, 18f, WHITE)
        val minute = hand(174, 0, 14f, 14f, 0xFFD9DADC.toInt())
        val second = hand(190, 34, 3f, 3f, a.color, disc = 6f)
        return Dial(bg, hour, minute, second, capOf(12f, WHITE, Color.BLACK), null, null)
    }

    /** Railway: fine minute track, large Arabic numerals, lollipop second hand. */
    fun railway(ctx: Context, a: Accent): Dial {
        val (bg, c) = canvas()
        c.drawCircle(C, C, 222f, stroke(DARK, 1.5f)); c.drawCircle(C, C, 206f, stroke(DARK, 1.5f))
        for (i in 0 until 60) tick(c, i * 6.0, 206f, 222f, stroke(if (i % 5 == 0) WHITE else GREY, if (i % 5 == 0) 4f else 1.5f, round = false))
        val num = textPaint(ctx, 400, 50f, WHITE, wdth = 90)
        for (h in 1..12) label(c, "$h", 168f, h * 30.0, num)
        val hour = hand(110, 26, 14f, 8f, WHITE)
        val minute = hand(168, 26, 11f, 6f, WHITE)
        val second = hand(176, 50, 3f, 3f, a.color, lollipop = 10f, lollipopAt = 150, disc = 7f)
        return Dial(bg, hour, minute, second, capOf(6f, a.color, a.color), null, null)
    }

    /** Sport: tachymeter-style outer scale, bold indices, weekday and date sub-dial at 6. */
    fun sport(ctx: Context, a: Accent): Dial {
        val (bg, c) = canvas()
        val scale = textPaint(ctx, 500, 15f, GREY)
        listOf(60, 70, 80, 90, 100, 120, 150, 200, 300, 400).forEach { v ->
            val deg = 360.0 * (60.0 / v) // tachymeter: speed for a lap of 60/v of a minute
            if (deg < 355) { ringLabel(c, "$v", 222f, deg, scale); tick(c, deg, 206f, 212f, stroke(GREY, 2f)) }
        }
        c.drawCircle(C, C, 202f, stroke(DARK, 1.5f))
        for (i in 0 until 60) if (i % 5 != 0) tick(c, i * 6.0, 190f, 198f, stroke(DARK, 2f))
        for (h in 0 until 12) {
            val big = h % 3 == 0
            if (h == 6) continue
            tick(c, h * 30.0, if (big) 150f else 166f, 198f, stroke(if (h == 0) a.color else WHITE, if (big) 14f else 8f))
        }
        // Sub-dial at 6.
        val sc = Pos(C.toInt(), (C + 118).toInt())
        c.drawCircle(sc.x.toFloat(), sc.y.toFloat(), 50f, fill(0xFF111214.toInt()))
        c.drawCircle(sc.x.toFloat(), sc.y.toFloat(), 50f, stroke(DARK, 2f))
        c.drawArc(RectF(sc.x - 50f, sc.y - 50f, sc.x + 50f, sc.y + 50f), 200f, 140f, false, stroke(a.color, 4f))
        val wk = weekday(ctx, 18f, GREY, Pos(sc.x, sc.y - 15))
        val (dd, digits) = day(ctx, 32f, WHITE, Pos(sc.x, sc.y + 13))
        val hour = hand(106, 24, 20f, 14f, WHITE, inner = a.color)
        val minute = hand(164, 24, 16f, 10f, WHITE, inner = a.color)
        val second = hand(188, 44, 4f, 3f, a.color, disc = 9f)
        return Dial(bg, hour, minute, second, capOf(10f, a.color, Color.BLACK), dd, wk) { p -> digits.draw(p, SAMPLE_DATE, dd.tens.x, dd.tens.y) }
    }

    /** Two-tone: slim batons, white hour hand, accent minute hand, date at 3. */
    fun twoTone(ctx: Context, a: Accent): Dial {
        val (bg, c) = canvas()
        for (i in 0 until 60) {
            if (i % 5 == 0) {
                if (i == 15) continue
                tick(c, i * 6.0, if (i % 15 == 0) 176f else 190f, 216f, stroke(if (i == 0) a.color else WHITE, if (i % 15 == 0) 7f else 5f))
            } else tick(c, i * 6.0, 210f, 216f, stroke(FAINT, 2f))
        }
        val box = RectF(C + 150, C - 22, C + 206, C + 22)
        c.drawRoundRect(box, 10f, 10f, stroke(DARK, 2f))
        val (dd, digits) = day(ctx, 30f, a.color, Pos(box.centerX().toInt(), C.toInt()))
        val hour = hand(116, 18, 12f, 9f, WHITE)
        val minute = hand(184, 18, 9f, 6f, a.color)
        val second = hand(196, 40, 2.5f, 2f, GREY)
        return Dial(bg, hour, minute, second, capOf(7f, a.color, Color.BLACK), dd, null) { p -> digits.draw(p, SAMPLE_DATE, dd.tens.x, dd.tens.y) }
    }
}
