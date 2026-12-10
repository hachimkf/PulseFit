package com.pulsefit.app.watch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.pulsefit.app.watch.MoYoungFaceFile.Font
import com.pulsefit.app.watch.MoYoungFaceFile.Layout
import com.pulsefit.app.watch.MoYoungFaceFile.Pos
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pixel Watch–style faces for the TECNO Watch Neo, drawn with Google Sans Flex (SIL OFL, bundled in assets/fonts)
 * and packed into real face files with [MoYoungFaceFile]. Every number on them is drawn live by the watch from the
 * digit images we generate here; everything else is the background.
 */
object PixelFaces {
    enum class Design(val title: String, val subtitle: String, val analog: Boolean = false) {
        Chrono("Chrono", "Numeral rings, date window, moving hands · after Vespera (Figma Community)", true),
        Dots("Dots", "Bold rounded hands, dots at the hours", true),
        Railway("Railway", "Minute track and big numerals", true),
        Sport("Sport", "Tachymeter scale with a day-and-date sub-dial", true),
        TwoTone("Two-tone", "Accent minute hand and date", true),
        Bold("Bold", "Big two-tone numerals"),
        Concentric("Concentric", "Dial ring, heart rate and steps"),
        Active("Active", "Time with heart rate, steps, calories and battery"),
        Minimal("Minimal", "Thin numerals and the date"),
    }

    /** Material You–like accents (tone 80 on black). */
    enum class Accent(val title: String, val color: Int, val container: Int) {
        Blue("Blue", 0xFFA8C7FA.toInt(), 0xFF1B2A44.toInt()),
        Mint("Mint", 0xFF8BD8B5.toInt(), 0xFF15302A.toInt()),
        Peach("Peach", 0xFFFFB59A.toInt(), 0xFF3A2219.toInt()),
        Lilac("Lilac", 0xFFD0BCFF.toInt(), 0xFF2B2140.toInt()),
        Lemon("Lemon", 0xFFE6E080.toInt(), 0xFF302E12.toInt()),
    }

    class Built(val file: ByteArray, val preview: Bitmap)

    private const val S = MoYoungFaceFile.SIZE
    private const val C = S / 2f
    private const val WHITE = 0xFFF2F2F2.toInt()
    private const val GREY = 0xFFC4C7C5.toInt()
    private const val DIM = 0xFF5F6368.toInt()

    internal fun typeface(ctx: Context, wght: Int, wdth: Int = 100, rond: Int = 100): Typeface =
        Typeface.Builder(ctx.assets, "fonts/GoogleSansFlex.ttf")
            .setFontVariationSettings("'wght' $wght, 'wdth' $wdth, 'ROND' $rond, 'opsz' 144")
            .build()

    /** Ten digits rendered into equal cells, so tens and units line up whatever the digit. */
    internal class Digits(tf: Typeface, px: Float, ink: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).also { it.typeface = tf; it.textSize = px; it.color = ink; it.fontFeatureSettings = "'tnum' 1" }
        val top: Int; val bottom: Int; val w: Int; val h: Int
        init {
            val r = android.graphics.Rect()
            var t = 0; var b = 0
            for (d in 0..9) { paint.getTextBounds("$d", 0, 1, r); t = minOf(t, r.top); b = maxOf(b, r.bottom) }
            top = t; bottom = b
            w = kotlin.math.ceil((0..9).maxOf { paint.measureText("$it") }).toInt()
            h = b - t + 2
        }
        fun bitmap(d: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawText("$d", (w - paint.measureText("$d")) / 2f, (-top + 1).toFloat(), paint)
        }
        fun font(): Font = Font(w, h, (0..9).map { argb(bitmap(it)) })
        /** Draws a number the way the watch will (for the preview). align: 0 left, 1 right, 2 centre. */
        fun draw(c: Canvas, s: String, x: Int, y: Int, align: Int = 0) {
            val total = s.length * w
            val x0 = when (align) { 2 -> x - total / 2; 1 -> x - total; else -> x }
            s.forEachIndexed { i, ch -> c.drawBitmap(bitmap(ch - '0'), (x0 + i * w).toFloat(), y.toFloat(), null) }
        }
    }

    internal object Blank {
        val font = Font(8, 8, List(10) { IntArray(64) })
    }

    internal fun argb(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
    private fun stroke(color: Int, w: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color; style = Paint.Style.STROKE; strokeWidth = w; strokeCap = Paint.Cap.ROUND
    }

    // ---------- icons (24-unit grid, scaled) ----------

    internal fun icon(c: Canvas, kind: String, cx: Float, cy: Float, size: Float, color: Int) {
        c.save(); c.translate(cx - size / 2, cy - size / 2); c.scale(size / 24f, size / 24f)
        val p = Path()
        when (kind) {
            "heart" -> {
                p.moveTo(12f, 21f)
                p.cubicTo(5f, 15.5f, 2f, 12.3f, 2f, 8.5f); p.cubicTo(2f, 5.4f, 4.4f, 3f, 7.5f, 3f)
                p.cubicTo(9.3f, 3f, 11f, 3.9f, 12f, 5.3f); p.cubicTo(13f, 3.9f, 14.7f, 3f, 16.5f, 3f)
                p.cubicTo(19.6f, 3f, 22f, 5.4f, 22f, 8.5f); p.cubicTo(22f, 12.3f, 19f, 15.5f, 12f, 21f); p.close()
            }
            "steps" -> {
                p.addOval(RectF(4f, 2f, 10f, 12f), Path.Direction.CW); p.addOval(RectF(4.5f, 13f, 9.5f, 17f), Path.Direction.CW)
                p.addOval(RectF(14f, 7f, 20f, 17f), Path.Direction.CW); p.addOval(RectF(14.5f, 18f, 19.5f, 22f), Path.Direction.CW)
            }
            "flame" -> {
                p.moveTo(12f, 2f); p.cubicTo(13f, 6f, 19f, 9f, 19f, 15f); p.cubicTo(19f, 19f, 16f, 22f, 12f, 22f)
                p.cubicTo(8f, 22f, 5f, 19f, 5f, 15f); p.cubicTo(5f, 12f, 7f, 10f, 8f, 9f); p.cubicTo(8f, 11f, 9f, 13f, 10.5f, 13f)
                p.cubicTo(10.5f, 9f, 11f, 5f, 12f, 2f); p.close()
            }
            "bolt" -> { p.moveTo(13f, 2f); p.lineTo(5f, 14f); p.lineTo(11f, 14f); p.lineTo(10f, 22f); p.lineTo(19f, 9f); p.lineTo(13f, 9f); p.close() }
        }
        c.drawPath(p, fill(color)); c.restore()
    }

    private fun colon(c: Canvas, x: Float, yTop: Float, h: Float, r: Float, color: Int) {
        c.drawCircle(x, yTop + h * 0.32f, r, fill(color)); c.drawCircle(x, yTop + h * 0.72f, r, fill(color))
    }

    // ---------- designs ----------

    private class Plan(val bg: Bitmap, val fonts: List<Font>, val layout: Layout, val preview: (Canvas) -> Unit)

    private fun plan(ctx: Context, design: Design, accent: Accent): Plan = when (design) {
        Design.Bold -> bold(ctx, accent)
        Design.Concentric -> concentric(ctx, accent)
        Design.Active -> active(ctx, accent)
        Design.Minimal -> minimal(ctx, accent)
        else -> error("$design is analog")
    }

    private fun dial(ctx: Context, design: Design, a: Accent): AnalogFaces.Dial = when (design) {
        Design.Chrono -> AnalogFaces.chrono(ctx, a)
        Design.Dots -> AnalogFaces.dots(ctx, a)
        Design.Railway -> AnalogFaces.railway(ctx, a)
        Design.Sport -> AnalogFaces.sport(ctx, a)
        Design.TwoTone -> AnalogFaces.twoTone(ctx, a)
        else -> error("$design is digital")
    }

    private fun render(plan: Plan): Bitmap =
        plan.bg.copy(Bitmap.Config.ARGB_8888, true).also { plan.preview(Canvas(it)) }

    /** How the face looks with sample values (10:09, 09/12, 72 bpm…), without building the file. */
    fun preview(ctx: Context, design: Design, accent: Accent = Accent.Blue): Bitmap =
        if (design.analog) AnalogFaces.preview(dial(ctx, design, accent)) else render(plan(ctx, design, accent))

    fun build(ctx: Context, design: Design, accent: Accent = Accent.Blue): Built {
        if (design.analog) {
            val d = dial(ctx, design, accent)
            val preview = AnalogFaces.preview(d)
            return Built(AnalogFaces.file(d, preview), preview)
        }
        val plan = plan(ctx, design, accent)
        val preview = render(plan)
        val thumb = Bitmap.createScaledBitmap(preview, MoYoungFaceFile.THUMB, MoYoungFaceFile.THUMB, true)
        val file = MoYoungFaceFile.build(argb(plan.bg), argb(thumb), plan.fonts, plan.layout)
        return Built(file, preview)
    }

    private fun canvas(): Pair<Bitmap, Canvas> {
        val b = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.BLACK)
        return b to c
    }

    /** Sample values for previews. */
    private const val H = "10"; private const val M = "09"; private const val DD = "09"; private const val MM = "12"

    private fun bold(ctx: Context, a: Accent): Plan {
        val hours = Digits(typeface(ctx, 800, 100), 212f, a.color)
        val mins = Digits(typeface(ctx, 800, 100), 212f, WHITE)
        val date = Digits(typeface(ctx, 500), 30f, GREY)
        val (bg, c) = canvas()
        val gap = 6
        val hx = (C - hours.w).toInt(); val hy = (C - hours.h - gap / 2).toInt()
        val my = (C + gap / 2).toInt()
        val dy = my + mins.h + 14
        val dx = (C - date.w * 2 - 8).toInt()
        c.drawText("/", C - date.paint.measureText("/") / 2, dy - date.top + 1f, date.paint)
        val L = Layout(
            hourTens = Pos(hx, hy), hourUnits = Pos(hx + hours.w, hy),
            minuteTens = Pos(hx, my), minuteUnits = Pos(hx + mins.w, my),
            dayTens = Pos(dx, dy), dayUnits = Pos(dx + date.w, dy),
            monthTens = Pos((C + 8).toInt(), dy), monthUnits = Pos((C + 8).toInt() + date.w, dy),
        )
        return Plan(bg, listOf(date.font(), Blank.font, mins.font(), hours.font()), L) { p ->
            hours.draw(p, H, hx, hy); mins.draw(p, M, hx, my); date.draw(p, DD, dx, dy); date.draw(p, MM, (C + 8).toInt(), dy)
        }
    }

    private fun concentric(ctx: Context, a: Accent): Plan {
        val hours = Digits(typeface(ctx, 650, 100), 116f, a.color)
        val mins = Digits(typeface(ctx, 650, 100), 116f, WHITE)
        val stat = Digits(typeface(ctx, 600), 30f, WHITE)
        val (bg, c) = canvas()
        for (i in 0 until 60) {
            val ang = Math.toRadians(i * 6.0 - 90)
            val hour = i % 5 == 0
            val r1 = if (hour) 204f else 212f
            c.drawLine(C + (r1 * cos(ang)).toFloat(), C + (r1 * sin(ang)).toFloat(), C + (222 * cos(ang)).toFloat(), C + (222 * sin(ang)).toFloat(),
                stroke(if (hour) GREY else DIM, if (hour) 5f else 2.5f))
        }
        c.drawCircle(C, C, 178f, fill(a.container))
        c.drawArc(RectF(C - 190, C - 190, C + 190, C + 190), 135f, 270f, false, stroke(a.color, 6f))
        val colonGap = 26
        val total = hours.w * 4 + colonGap
        val x0 = (C - total / 2f).toInt(); val ty = (C - hours.h / 2f).toInt()
        colon(c, x0 + hours.w * 2 + colonGap / 2f, ty.toFloat(), hours.h.toFloat(), 7f, WHITE)
        val hrY = ty - stat.h - 34; val stY = ty + hours.h + 30
        icon(c, "heart", C - 46, hrY + stat.h / 2f, 26f, 0xFFF28B82.toInt())
        icon(c, "steps", C - 62, stY + stat.h / 2f, 26f, a.color)
        val L = Layout(
            hourTens = Pos(x0, ty), hourUnits = Pos(x0 + hours.w, ty),
            minuteTens = Pos(x0 + hours.w * 2 + colonGap, ty), minuteUnits = Pos(x0 + hours.w * 3 + colonGap, ty),
            heartRate = Pos((C - 26).toInt(), hrY), steps = Pos((C - 42).toInt(), stY), statAlign = 0,
        )
        return Plan(bg, listOf(Blank.font, stat.font(), mins.font(), hours.font()), L) { p ->
            hours.draw(p, H, L.hourTens.x, ty); mins.draw(p, M, L.minuteTens.x, ty)
            stat.draw(p, "72", L.heartRate.x, hrY); stat.draw(p, "6420", L.steps.x, stY)
        }
    }

    private fun active(ctx: Context, a: Accent): Plan {
        val hours = Digits(typeface(ctx, 500, 100), 128f, WHITE)
        val mins = Digits(typeface(ctx, 500, 100), 128f, WHITE)
        val date = Digits(typeface(ctx, 500), 28f, a.color)
        val stat = Digits(typeface(ctx, 600, 90), 27f, WHITE)
        val (bg, c) = canvas()
        val colonGap = 24
        val total = hours.w * 4 + colonGap
        val x0 = (C - total / 2f).toInt(); val ty = 58
        colon(c, x0 + hours.w * 2 + colonGap / 2f, ty.toFloat(), hours.h.toFloat(), 7f, a.color)
        val dy = ty + hours.h + 12
        val dx = (C - date.w * 2 - 8).toInt()
        c.drawText("/", C - date.paint.measureText("/") / 2, dy - date.top + 1f, date.paint)
        // Three round complications: heart rate, steps, calories.
        val cy = 268f; val r = 56f
        val spots = listOf(Triple(C - 122, "heart", 0xFFF28B82.toInt()), Triple(C, "steps", a.color), Triple(C + 122, "flame", 0xFFFDD663.toInt()))
        spots.forEach { (x, kind, col) ->
            c.drawCircle(x, cy, r, fill(0xFF202124.toInt()))
            icon(c, kind, x, cy - 20, 30f, col)
        }
        val vy = (cy + 4).toInt()
        // Battery pill at the bottom.
        val by = 356
        c.drawRoundRect(RectF(C - 66, by - 10f, C + 66, by + stat.h + 10f), 30f, 30f, fill(0xFF202124.toInt()))
        icon(c, "bolt", C - 40, by + stat.h / 2f, 24f, 0xFF8BD8B5.toInt())
        c.drawText("%", C + 34, by - stat.top + 1f, stat.paint)
        val L = Layout(
            hourTens = Pos(x0, ty), hourUnits = Pos(x0 + hours.w, ty),
            minuteTens = Pos(x0 + hours.w * 2 + colonGap, ty), minuteUnits = Pos(x0 + hours.w * 3 + colonGap, ty),
            dayTens = Pos(dx, dy), dayUnits = Pos(dx + date.w, dy),
            monthTens = Pos((C + 8).toInt(), dy), monthUnits = Pos((C + 8).toInt() + date.w, dy),
            heartRate = Pos((C - 122).toInt(), vy), steps = Pos(C.toInt(), vy), kcal = Pos((C + 122).toInt(), vy),
            battery = Pos((C + 4).toInt(), by), statAlign = 2,
        )
        return Plan(bg, listOf(date.font(), stat.font(), mins.font(), hours.font()), L) { p ->
            hours.draw(p, H, x0, ty); mins.draw(p, M, L.minuteTens.x, ty)
            date.draw(p, DD, dx, dy); date.draw(p, MM, L.monthTens.x, dy)
            stat.draw(p, "72", L.heartRate.x, vy, 2); stat.draw(p, "6420", L.steps.x, vy, 2); stat.draw(p, "285", L.kcal.x, vy, 2)
            stat.draw(p, "86", L.battery.x, by, 2)
        }
    }

    private fun minimal(ctx: Context, a: Accent): Plan {
        val hours = Digits(typeface(ctx, 220, 100, 0), 150f, WHITE)
        val mins = Digits(typeface(ctx, 220, 100, 0), 150f, WHITE)
        val date = Digits(typeface(ctx, 450), 28f, a.color)
        val (bg, c) = canvas()
        val colonGap = 22
        val total = hours.w * 4 + colonGap
        val x0 = (C - total / 2f).toInt(); val ty = (C - hours.h / 2f - 16).toInt()
        colon(c, x0 + hours.w * 2 + colonGap / 2f, ty.toFloat(), hours.h.toFloat(), 4f, WHITE)
        val dy = ty + hours.h + 22
        val dx = (C - date.w * 2 - 8).toInt()
        c.drawText("/", C - date.paint.measureText("/") / 2, dy - date.top + 1f, date.paint)
        val L = Layout(
            hourTens = Pos(x0, ty), hourUnits = Pos(x0 + hours.w, ty),
            minuteTens = Pos(x0 + hours.w * 2 + colonGap, ty), minuteUnits = Pos(x0 + hours.w * 3 + colonGap, ty),
            dayTens = Pos(dx, dy), dayUnits = Pos(dx + date.w, dy),
            monthTens = Pos((C + 8).toInt(), dy), monthUnits = Pos((C + 8).toInt() + date.w, dy),
        )
        return Plan(bg, listOf(date.font(), Blank.font, mins.font(), hours.font()), L) { p ->
            hours.draw(p, H, x0, ty); mins.draw(p, M, L.minuteTens.x, ty)
            date.draw(p, DD, dx, dy); date.draw(p, MM, L.monthTens.x, dy)
        }
    }
}
