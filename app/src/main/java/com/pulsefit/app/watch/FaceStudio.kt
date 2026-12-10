package com.pulsefit.app.watch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import com.pulsefit.app.watch.MoYoungFaceFile.Font
import com.pulsefit.app.watch.MoYoungFaceFile.Layout
import com.pulsefit.app.watch.MoYoungFaceFile.Pos
import com.pulsefit.app.watch.PixelFaces.Digits
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/*
 * Face studio: a free layer stack that becomes a type-146 face file.
 *
 * The watch only knows one background image plus a few live numbers drawn from 4 digit fonts. So every static
 * layer (fill, photo/PNG, shape, text, icon) is flattened, in order, into the 466×466 background on the phone —
 * any number of them. Live layers (time, date, heart rate, steps, calories, battery) become the file's live
 * elements; the watch draws them over the background, so they always sit on top.
 *
 * Font slots in the file: 0 date, 1 stats (heart rate, steps, kcal, battery share it), 2 minutes, 3 hours.
 */

enum class LayerKind { Fill, Image, Shape, Text, Icon, Live }

enum class ShapeKind(val title: String) { Circle("Circle"), Ring("Ring"), Arc("Arc"), Rect("Rectangle") }

enum class IconKind(val title: String, val key: String) { Heart("Heart", "heart"), Steps("Steps", "steps"), Flame("Flame", "flame"), Bolt("Bolt", "bolt") }

enum class LiveKind(val title: String, val sample: String) {
    Time("Time", "1009"), Date("Date", "0912"),
    HeartRate("Heart rate", "72"), Steps("Steps", "6420"), Kcal("Calories", "285"), Battery("Battery", "86");

    val isStat get() = this == HeartRate || this == Steps || this == Kcal || this == Battery
}

/** Google Sans Flex settings used for digits and text. */
enum class NumberFace(val title: String, val wght: Int, val wdth: Int, val rond: Int) {
    Thin("Thin", 220, 100, 0), Light("Light", 350, 100, 100), Regular("Regular", 500, 100, 100),
    Bold("Bold", 700, 100, 100), Heavy("Heavy", 860, 100, 100), Condensed("Condensed", 640, 60, 100), Wide("Wide", 560, 140, 100),
}

/** Watch values: 0 left, 1 right, 2 centre (see [MoYoungFaceFile.Layout.statAlign]). */
enum class StatAlign(val title: String, val code: Int) { Left("Left", 0), Centre("Centre", 2), Right("Right", 1) }

data class NumberStyle(val face: NumberFace, val size: Float, val color: Int, val color2: Int = color)

/**
 * One layer. A flat record so it is easy to edit and store; fields not used by a [kind] are ignored.
 * x, y: centre on the 466×466 face. Live layers use only x, y (their look is the design's number styles).
 */
data class Layer(
    val id: Long,
    val kind: LayerKind,
    val x: Float = FaceStudio.C,
    val y: Float = FaceStudio.C,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    val opacity: Float = 1f,
    val visible: Boolean = true,
    val color: Int = 0xFFFFFFFF.toInt(),
    val color2: Int = 0xFFFFFFFF.toInt(),
    /** Shape radius / half-width, text size, icon size. */
    val size: Float = 60f,
    val height: Float = 40f,
    /** 0 = filled. */
    val stroke: Float = 0f,
    val sweep: Float = 270f,
    val shape: ShapeKind = ShapeKind.Circle,
    val icon: IconKind = IconKind.Heart,
    val text: String = "",
    val face: NumberFace = NumberFace.Regular,
    /** Image file name inside the studio folder. */
    val image: String? = null,
    val live: LiveKind? = null,
    /** Layers sharing a group id move and centre together (a value and its icon, say). */
    val group: Long? = null,
) {
    val title: String get() = when (kind) {
        LayerKind.Fill -> "Background"
        LayerKind.Image -> "Image"
        LayerKind.Shape -> shape.title
        LayerKind.Text -> text.ifBlank { "Text" }
        LayerKind.Icon -> "${icon.title} icon"
        LayerKind.Live -> live?.title ?: "Live"
    }
}

data class FaceDesign(
    val layers: List<Layer>,
    val time: NumberStyle = NumberStyle(NumberFace.Regular, 128f, 0xFFF2F2F2.toInt()),
    val date: NumberStyle = NumberStyle(NumberFace.Regular, 28f, 0xFFA8C7FA.toInt()),
    val stats: NumberStyle = NumberStyle(NumberFace.Bold, 28f, 0xFFF2F2F2.toInt()),
    val statAlign: StatAlign = StatAlign.Centre,
    /** Hours above minutes instead of side by side. */
    val timeStacked: Boolean = false,
    val colon: Boolean = true,
) {
    fun has(k: LiveKind) = layers.any { it.live == k }

    /** Ids of the layers that move with [id]: its whole group, or just itself. */
    fun groupOf(id: Long): Set<Long> {
        val g = layers.firstOrNull { it.id == id }?.group ?: return setOf(id)
        return layers.filter { it.group == g }.map { it.id }.toSet()
    }
}

object FaceStudio {
    const val S = MoYoungFaceFile.SIZE
    const val C = S / 2f
    /** Largest face file the Watch Neo accepts (max_size from the face store query). */
    const val MAX_FILE = 720_896

    class Rendered(val preview: Bitmap, val bounds: Map<Long, RectF>)
    class Built(val file: ByteArray, val preview: Bitmap)

    /** Colours offered in the editor. */
    val Palette: List<Int> = listOf(
        0xFFFFFFFF, 0xFFC4C7C5, 0xFF5F6368, 0xFF202124, 0xFF000000,
        0xFFA8C7FA, 0xFF4285F4, 0xFF8BD8B5, 0xFF34A853, 0xFFE6E080, 0xFFFDD663,
        0xFFFFB59A, 0xFFF28B82, 0xFFEA4335, 0xFFD0BCFF, 0xFF7B1FA2, 0xFF4A1C2E,
    ).map { it.toInt() }

    // ---------- rendering ----------

    private val images = HashMap<String, Bitmap>()

    private fun imageDir(ctx: Context) = File(ctx.filesDir, "studio").apply { mkdirs() }

    private fun bitmap(ctx: Context, name: String): Bitmap? = images[name] ?: run {
        val f = File(imageDir(ctx), name)
        if (!f.exists()) null else BitmapFactory.decodeFile(f.path)?.also { images[name] = it }
    }

    /** Live positions must stay on the face: the file stores them as u16, and (0, 0) means hidden. */
    private fun pos(x: Number, y: Number) = Pos(x.toInt().coerceIn(1, S - 1), y.toInt().coerceIn(1, S - 1))

    private class Live(val digits: Map<Int, Digits>, val layout: Layout, val draw: (Canvas) -> Unit, val bounds: Map<Long, RectF>)

    private fun digits(ctx: Context, s: NumberStyle, color: Int = s.color) =
        Digits(PixelFaces.typeface(ctx, s.face.wght, s.face.wdth, s.face.rond), s.size, color)

    /**
     * Lays out the live layers: returns the fonts by slot, the file layout, the static decorations they need
     * (colon, date slash; drawn into the background) and a sampler that draws sample values (preview only).
     */
    private fun live(ctx: Context, d: FaceDesign, decorate: Canvas): Live {
        val fonts = HashMap<Int, Digits>()
        val bounds = HashMap<Long, RectF>()
        var L = Layout(MoYoungFaceFile.HIDDEN, MoYoungFaceFile.HIDDEN, MoYoungFaceFile.HIDDEN, MoYoungFaceFile.HIDDEN, statAlign = d.statAlign.code)
        val samples = ArrayList<(Canvas) -> Unit>()
        val visible = d.layers.filter { it.kind == LayerKind.Live && it.visible }

        visible.firstOrNull { it.live == LiveKind.Time }?.let { l ->
            val h = digits(ctx, d.time, d.time.color); val m = digits(ctx, d.time, d.time.color2)
            fonts[3] = h; fonts[2] = m
            val gap = (d.time.size * 0.19f).toInt()
            val (hx, hy, mx, my) = if (d.timeStacked) {
                val x0 = (l.x - h.w).toInt()
                listOf(x0, (l.y - h.h - gap / 4f).toInt(), x0, (l.y + gap / 4f).toInt())
            } else {
                val total = h.w * 4 + gap
                val x0 = (l.x - total / 2f).toInt(); val y0 = (l.y - h.h / 2f).toInt()
                listOf(x0, y0, x0 + h.w * 2 + gap, y0)
            }
            if (d.colon && !d.timeStacked) {
                val p = PaintFill(d.time.color2)
                val r = max(3f, d.time.size * 0.035f)
                val cx = hx + h.w * 2 + gap / 2f
                decorate.drawCircle(cx, hy + h.h * 0.32f, r, p); decorate.drawCircle(cx, hy + h.h * 0.72f, r, p)
            }
            L = L.copy(hourTens = pos(hx, hy), hourUnits = pos(hx + h.w, hy), minuteTens = pos(mx, my), minuteUnits = pos(mx + m.w, my))
            bounds[l.id] = RectF(hx.toFloat(), hy.toFloat(), (mx + m.w * 2).toFloat(), (my + m.h).toFloat())
            samples += { c -> h.draw(c, "10", hx, hy); m.draw(c, "09", mx, my) }
        }

        visible.firstOrNull { it.live == LiveKind.Date }?.let { l ->
            val dg = digits(ctx, d.date); fonts[0] = dg
            val gap = max(6, (dg.w * 0.35f).toInt())
            val y0 = (l.y - dg.h / 2f).toInt()
            val dx = (l.x - dg.w * 2 - gap).toInt(); val mx = (l.x + gap).toInt()
            decorate.drawText("/", l.x - dg.paint.measureText("/") / 2, y0 - dg.top + 1f, dg.paint)
            L = L.copy(dayTens = pos(dx, y0), dayUnits = pos(dx + dg.w, y0), monthTens = pos(mx, y0), monthUnits = pos(mx + dg.w, y0))
            bounds[l.id] = RectF(dx.toFloat(), y0.toFloat(), (mx + dg.w * 2).toFloat(), (y0 + dg.h).toFloat())
            samples += { c -> dg.draw(c, "09", dx, y0); dg.draw(c, "12", mx, y0) }
        }

        val stats = visible.filter { it.live?.isStat == true }
        if (stats.isNotEmpty()) {
            val sg = digits(ctx, d.stats); fonts[1] = sg
            // Digits.draw: 0 left, 1 right, 2 centre — the same codes the watch uses.
            stats.forEach { l ->
                val k = l.live!!
                val p = pos(l.x, l.y - sg.h / 2f)
                L = when (k) {
                    LiveKind.HeartRate -> L.copy(heartRate = p)
                    LiveKind.Steps -> L.copy(steps = p)
                    LiveKind.Kcal -> L.copy(kcal = p)
                    else -> L.copy(battery = p)
                }
                val wTot = sg.w * k.sample.length
                val left = when (d.statAlign) { StatAlign.Left -> p.x; StatAlign.Right -> p.x - wTot; StatAlign.Centre -> p.x - wTot / 2 }
                bounds[l.id] = RectF(left.toFloat(), p.y.toFloat(), (left + wTot).toFloat(), (p.y + sg.h).toFloat())
                samples += { c -> sg.draw(c, k.sample, p.x, p.y, d.statAlign.code) }
            }
        }
        return Live(fonts, L, { c -> samples.forEach { it(c) } }, bounds)
    }

    @Suppress("FunctionName")
    private fun PaintFill(color: Int, alpha: Float = 1f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color; style = Paint.Style.FILL; this.alpha = (Color.alpha(color) * alpha).toInt()
    }

    /** Draws one static layer; returns its untransformed bounds (for selection), or null. */
    private fun drawStatic(ctx: Context, c: Canvas, l: Layer): RectF? {
        if (l.kind == LayerKind.Fill) {
            val a = Math.toRadians(l.rotation.toDouble() + 90)
            val dx = (cos(a) * C).toFloat(); val dy = (sin(a) * C).toFloat()
            val p = Paint().apply {
                shader = if (l.color == l.color2) null else LinearGradient(C - dx, C - dy, C + dx, C + dy, l.color, l.color2, Shader.TileMode.CLAMP)
                color = l.color
            }
            c.drawRect(0f, 0f, S.toFloat(), S.toFloat(), p)
            return null
        }
        val bounds: RectF
        c.save()
        c.translate(l.x, l.y); c.rotate(l.rotation); c.scale(l.scale, l.scale)
        when (l.kind) {
            LayerKind.Image -> {
                val b = l.image?.let { bitmap(ctx, it) }
                if (b == null) { c.restore(); return null }
                // Base size covers the face; scale shrinks or grows it.
                val k = S.toFloat() / minOf(b.width, b.height)
                val w = b.width * k; val h = b.height * k
                bounds = RectF(-w / 2, -h / 2, w / 2, h / 2)
                c.drawBitmap(b, null, bounds, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { alpha = (255 * l.opacity).toInt() })
            }
            LayerKind.Shape -> {
                val p = PaintFill(l.color, l.opacity)
                if (l.stroke > 0f || l.shape == ShapeKind.Ring || l.shape == ShapeKind.Arc) {
                    p.style = Paint.Style.STROKE; p.strokeWidth = if (l.stroke > 0f) l.stroke else 10f; p.strokeCap = Paint.Cap.ROUND
                }
                val r = l.size
                bounds = when (l.shape) {
                    ShapeKind.Circle, ShapeKind.Ring -> RectF(-r, -r, r, r).also { c.drawCircle(0f, 0f, r, p) }
                    ShapeKind.Arc -> RectF(-r, -r, r, r).also {
                        val track = l.color2
                        if (Color.alpha(track) > 0 && track != l.color) c.drawArc(it, 0f, 360f, false, PaintFill(track, l.opacity).apply {
                            style = Paint.Style.STROKE; strokeWidth = p.strokeWidth
                        })
                        c.drawArc(it, -90f, l.sweep, false, p)
                    }
                    ShapeKind.Rect -> RectF(-r, -l.height, r, l.height).also { c.drawRoundRect(it, l.height * 0.5f, l.height * 0.5f, p) }
                }
                bounds.inset(-p.strokeWidth / 2, -p.strokeWidth / 2)
            }
            LayerKind.Text -> {
                val p = PaintFill(l.color, l.opacity).apply {
                    typeface = PixelFaces.typeface(ctx, l.face.wght, l.face.wdth, l.face.rond); textSize = l.size; textAlign = Paint.Align.CENTER
                }
                val fm = p.fontMetrics
                val w = p.measureText(l.text.ifEmpty { " " })
                c.drawText(l.text, 0f, -(fm.ascent + fm.descent) / 2, p)
                bounds = RectF(-w / 2, (fm.ascent - fm.descent) / 2, w / 2, (fm.descent - fm.ascent) / 2)
            }
            LayerKind.Icon -> {
                val sz = l.size
                val layerAlpha = (255 * l.opacity).toInt()
                c.saveLayerAlpha(-sz, -sz, sz, sz, layerAlpha)
                PixelFaces.icon(c, l.icon.key, 0f, 0f, sz, l.color)
                c.restore()
                bounds = RectF(-sz / 2, -sz / 2, sz / 2, sz / 2)
            }
            else -> { c.restore(); return null }
        }
        c.restore()
        // Selection box in face coordinates (rotation ignored: close enough to grab).
        return RectF(l.x + bounds.left * l.scale, l.y + bounds.top * l.scale, l.x + bounds.right * l.scale, l.y + bounds.bottom * l.scale)
    }

    private class Flat(val bg: Bitmap, val live: Live, val staticBounds: Map<Long, RectF>)

    private fun flatten(ctx: Context, d: FaceDesign): Flat {
        val bg = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888)
        val c = Canvas(bg); c.drawColor(Color.BLACK)
        val sb = HashMap<Long, RectF>()
        d.layers.filter { it.visible && it.kind != LayerKind.Live }.forEach { l -> drawStatic(ctx, c, l)?.let { sb[l.id] = it } }
        val live = live(ctx, d, c)
        return Flat(bg, live, sb)
    }

    /** Preview with sample values (10:09, 09/12, 72 bpm…) and every layer's bounds for hit-testing. */
    fun render(ctx: Context, d: FaceDesign): Rendered {
        val f = flatten(ctx, d)
        val out = f.bg.copy(Bitmap.Config.ARGB_8888, true)
        f.live.draw(Canvas(out))
        return Rendered(out, f.staticBounds + f.live.bounds)
    }

    fun build(ctx: Context, d: FaceDesign): Built {
        val f = flatten(ctx, d)
        val preview = f.bg.copy(Bitmap.Config.ARGB_8888, true).also { f.live.draw(Canvas(it)) }
        val thumb = Bitmap.createScaledBitmap(preview, MoYoungFaceFile.THUMB, MoYoungFaceFile.THUMB, true)
        val fonts: List<Font> = (0..3).map { f.live.digits[it]?.font() ?: PixelFaces.Blank.font }
        val file = MoYoungFaceFile.build(PixelFaces.argb(f.bg), PixelFaces.argb(thumb), fonts, f.live.layout)
        return Built(file, preview)
    }

    // ---------- starter design ----------

    private var nextId = System.currentTimeMillis()
    fun newId(): Long = ++nextId

    fun starter(): FaceDesign {
        var id = 1L
        val accent = 0xFF8BD8B5.toInt()
        return FaceDesign(
            layers = listOf(
                Layer(id++, LayerKind.Fill, color = 0xFF10201B.toInt(), color2 = 0xFF000000.toInt()),
                Layer(id++, LayerKind.Shape, shape = ShapeKind.Arc, size = 210f, stroke = 12f, sweep = 250f, color = accent, color2 = 0xFF22302B.toInt()),
                Layer(id++, LayerKind.Icon, icon = IconKind.Heart, x = C - 70, y = 318f, size = 26f, color = 0xFFF28B82.toInt(), group = 1001),
                Layer(id++, LayerKind.Icon, icon = IconKind.Steps, x = C + 70, y = 318f, size = 26f, color = accent, group = 1002),
                Layer(id++, LayerKind.Live, live = LiveKind.Time, y = 205f),
                Layer(id++, LayerKind.Live, live = LiveKind.Date, y = 120f),
                Layer(id++, LayerKind.Live, live = LiveKind.HeartRate, x = C - 70, y = 356f, group = 1001),
                Layer(id++, LayerKind.Live, live = LiveKind.Steps, x = C + 70, y = 356f, group = 1002),
            ),
            date = NumberStyle(NumberFace.Regular, 28f, accent),
        )
    }

    /** A sensible new layer of each kind, centred. */
    fun newLayer(kind: LayerKind, live: LiveKind? = null): Layer = when (kind) {
        LayerKind.Shape -> Layer(newId(), kind, shape = ShapeKind.Ring, size = 120f, stroke = 8f, color = 0xFFA8C7FA.toInt(), color2 = 0x00000000)
        LayerKind.Text -> Layer(newId(), kind, text = "Hello", size = 36f, face = NumberFace.Bold)
        LayerKind.Icon -> Layer(newId(), kind, size = 40f, color = 0xFFF28B82.toInt())
        LayerKind.Live -> Layer(
            newId(), kind, live = live,
            y = when (live) { LiveKind.Date -> 120f; LiveKind.Time -> C; else -> 340f },
        )
        else -> Layer(newId(), kind)
    }

    /** The icon that goes with a live value, if any. */
    fun iconFor(k: LiveKind): Pair<IconKind, Int>? = when (k) {
        LiveKind.HeartRate -> IconKind.Heart to 0xFFF28B82.toInt()
        LiveKind.Steps -> IconKind.Steps to 0xFF8BD8B5.toInt()
        LiveKind.Kcal -> IconKind.Flame to 0xFFFDD663.toInt()
        LiveKind.Battery -> IconKind.Bolt to 0xFF8BD8B5.toInt()
        else -> null
    }

    /**
     * A live value ready to place: stats come with their icon above them, grouped, so they move as one.
     * Returns the static layers (icon) and the live layer separately: they sit in different parts of the stack.
     */
    fun newLiveGroup(k: LiveKind): Pair<List<Layer>, Layer> {
        val value = newLayer(LayerKind.Live, k)
        val icon = iconFor(k) ?: return emptyList<Layer>() to value
        val g = newId()
        return listOf(Layer(newId(), LayerKind.Icon, icon = icon.first, color = icon.second, size = 26f, x = value.x, y = value.y - 38f, group = g)) to value.copy(group = g)
    }

    // ---------- storage ----------

    private val _design = MutableStateFlow(starter())
    val design: StateFlow<FaceDesign> = _design.asStateFlow()
    private var file: File? = null
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var saveJob: Job? = null

    fun init(ctx: Context) {
        val f = File(imageDir(ctx), "design.json"); file = f
        if (f.exists()) runCatching { _design.value = fromJson(JSONObject(f.readText())) }
    }

    fun update(change: (FaceDesign) -> FaceDesign) {
        _design.value = change(_design.value)
        val f = file ?: return
        saveJob?.cancel()
        saveJob = io.launch { delay(400); f.writeText(toJson(_design.value).toString()) }
    }

    fun reset() = update { starter() }

    /** Copies a picked photo or PNG into the studio folder (≤ 932 px, alpha kept) and returns its file name. */
    suspend fun importImage(ctx: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val src = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return@runCatching null
            val k = minOf(1f, 932f / max(src.width, src.height))
            val b = if (k < 1f) Bitmap.createScaledBitmap(src, (src.width * k).toInt(), (src.height * k).toInt(), true) else src
            val name = "img_${newId()}.png"
            File(imageDir(ctx), name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            images[name] = b
            name
        }.getOrNull()
    }

    /** For tests and previews: registers an in-memory image under [name]. */
    fun putImage(name: String, b: Bitmap) { images[name] = b }

    private fun styleJson(s: NumberStyle) = JSONObject().put("face", s.face.name).put("size", s.size.toDouble()).put("color", s.color).put("color2", s.color2)
    private fun styleOf(o: JSONObject) = NumberStyle(NumberFace.valueOf(o.getString("face")), o.getDouble("size").toFloat(), o.getInt("color"), o.optInt("color2", o.getInt("color")))

    fun toJson(d: FaceDesign): JSONObject = JSONObject()
        .put("v", 1)
        .put("time", styleJson(d.time)).put("date", styleJson(d.date)).put("stats", styleJson(d.stats))
        .put("statAlign", d.statAlign.name).put("timeStacked", d.timeStacked).put("colon", d.colon)
        .put("layers", JSONArray().also { a ->
            d.layers.forEach { l ->
                a.put(JSONObject()
                    .put("id", l.id).put("kind", l.kind.name).put("x", l.x.toDouble()).put("y", l.y.toDouble())
                    .put("scale", l.scale.toDouble()).put("rotation", l.rotation.toDouble()).put("opacity", l.opacity.toDouble())
                    .put("visible", l.visible).put("color", l.color).put("color2", l.color2)
                    .put("size", l.size.toDouble()).put("height", l.height.toDouble()).put("stroke", l.stroke.toDouble())
                    .put("sweep", l.sweep.toDouble()).put("shape", l.shape.name).put("icon", l.icon.name)
                    .put("text", l.text).put("face", l.face.name).put("image", l.image ?: JSONObject.NULL)
                    .put("live", l.live?.name ?: JSONObject.NULL).put("group", l.group ?: JSONObject.NULL))
            }
        })

    fun fromJson(o: JSONObject): FaceDesign {
        val arr = o.getJSONArray("layers")
        val layers = (0 until arr.length()).map { i ->
            val j = arr.getJSONObject(i)
            fun f(k: String, def: Float) = j.optDouble(k, def.toDouble()).toFloat()
            Layer(
                id = j.getLong("id"), kind = LayerKind.valueOf(j.getString("kind")),
                x = f("x", C), y = f("y", C), scale = f("scale", 1f), rotation = f("rotation", 0f), opacity = f("opacity", 1f),
                visible = j.optBoolean("visible", true), color = j.optInt("color", -1), color2 = j.optInt("color2", -1),
                size = f("size", 60f), height = f("height", 40f), stroke = f("stroke", 0f), sweep = f("sweep", 270f),
                shape = ShapeKind.valueOf(j.optString("shape", "Circle")), icon = IconKind.valueOf(j.optString("icon", "Heart")),
                text = j.optString("text", ""), face = NumberFace.valueOf(j.optString("face", "Regular")),
                image = if (j.isNull("image")) null else j.getString("image"),
                live = if (j.isNull("live")) null else LiveKind.valueOf(j.getString("live")),
                group = if (j.isNull("group")) null else j.getLong("group"),
            )
        }
        layers.maxOfOrNull { it.id }?.let { nextId = max(nextId, it) }
        return FaceDesign(
            layers = layers,
            time = styleOf(o.getJSONObject("time")), date = styleOf(o.getJSONObject("date")), stats = styleOf(o.getJSONObject("stats")),
            statAlign = StatAlign.valueOf(o.optString("statAlign", "Centre")),
            timeStacked = o.optBoolean("timeStacked", false), colon = o.optBoolean("colon", true),
        )
    }
}
