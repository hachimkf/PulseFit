package com.pulsefit.app.watch

import java.io.ByteArrayOutputStream

/**
 * Builds complete MoYoung/Jieli face files ("type 146" store faces) for the TECNO Watch Neo, so PulseFit can
 * install faces with its own digit fonts, background and layout over command 0x74.
 *
 * File layout, decoded from a store face (all little-endian):
 * ```
 * 0x000  u8 api_ver (0x23) · u8 func_ver (1) · FF FF
 * 0x004  u32 thumbnail offset · u16 thumb w · u16 thumb h (280×280)
 * 0x00C  u16 font table offset (0x10) · u16 element table offset (0x15E)
 * 0x010  4 digit fonts: [01 01 <font#>] then 10 × (u32 offset, u16 w, u16 h) for glyphs 0–9
 * 0x15E  element table: [01 23 <u32 image-region size> …], background (0x21C, 466×466), date, battery,
 *        heart rate, kcal, steps, time ([01 02 hTensFont hUnitsFont mTensFont mUnitsFont] + 4 × (x, y)) …
 * 0x21C  images: background, fonts 0–1, a 29×24 image, fonts 2–3 — then the thumbnail last
 * ```
 * Every image is a Jieli RLE bitmap with alpha ([JieliImage]). Positions are top-left pixels on the 466×466 screen.
 */
object MoYoungFaceFile {
    const val SIZE = 466
    const val THUMB = 280

    /** One digit font: ten same-size glyphs, '0'..'9', as ARGB. */
    class Font(val w: Int, val h: Int, val glyphs: List<IntArray>) {
        init { require(glyphs.size == 10 && glyphs.all { it.size == w * h }) }
    }

    data class Pos(val x: Int, val y: Int)

    /**
     * Where the watch draws each live value. Fonts: 0 date, 1 stats (heart rate, steps, kcal, battery),
     * 2 minutes, 3 hours. A value placed at [HIDDEN] goes in the top-left corner, outside the round screen.
     */
    data class Layout(
        val hourTens: Pos, val hourUnits: Pos,
        val minuteTens: Pos, val minuteUnits: Pos,
        val monthTens: Pos = HIDDEN, val monthUnits: Pos = HIDDEN,
        val dayTens: Pos = HIDDEN, val dayUnits: Pos = HIDDEN,
        val heartRate: Pos = HIDDEN, val steps: Pos = HIDDEN, val kcal: Pos = HIDDEN, val battery: Pos = HIDDEN,
        /** 0 left, 1 right, 2 centre (Active uses 2, confirmed on the watch) — for heart rate, steps, kcal, battery. */
        val statAlign: Int? = null,
    )

    val HIDDEN = Pos(0, 0)

    // Header + font table + element table of a type-146 face, with no artwork (540 bytes).
    private val TEMPLATE: ByteArray = hex(
        "2301ffff00000000180118011000 5e01" +
            "010100" + "00".repeat(80) + "010101" + "00".repeat(80) + "010102" + "00".repeat(80) + "010103" + "00".repeat(80) +
            "0000" +
            "0123c0710100010001000100000000001c020000d201d201010d00002f008d0053008d00010f000094008d00b8008d00011501028a002801" +
            "0123b0e900001d00180001060100dd002c0000000000000000000000000000000000000001090100d7007201000000000000000000010701" +
            "026d00dd0000000000000000000000000000000000000001020303020211019e0067019e001101ff006401ff000000000000000000000000" +
            "000000000000010200000800000004000001c0000000",
    )

    private const val IMAGES = 0x21C

    fun build(background: IntArray, thumbnail: IntArray, fonts: List<Font>, layout: Layout, extra: IntArray = IntArray(29 * 24)): ByteArray {
        require(fonts.size == 4 && background.size == SIZE * SIZE && thumbnail.size == THUMB * THUMB)
        val t = TEMPLATE.copyOf()
        check(t.size == IMAGES) { "template is ${t.size} bytes" }
        val img = ByteArrayOutputStream()
        fun add(argb: IntArray, w: Int, h: Int): Int {
            val at = IMAGES + img.size()
            img.write(JieliImage.encode(argb, w, h))
            return at
        }
        fun fontTable(n: Int) {
            val f = fonts[n]
            val base = 0x10 + n * 83 + 3
            f.glyphs.forEachIndexed { i, g ->
                val o = base + i * 8
                le32(t, o, add(g, f.w, f.h)); le16(t, o + 4, f.w); le16(t, o + 6, f.h)
            }
        }
        add(background, SIZE, SIZE) // 0x21C, as the element table says
        fontTable(0)
        fontTable(1)
        le32(t, 0x198, add(extra, 29, 24))
        fontTable(2)
        fontTable(3)
        val thumbAt = IMAGES + img.size()
        le32(t, 0x160, thumbAt - IMAGES)
        le32(t, 0x04, thumbAt)
        img.write(JieliImage.encode(thumbnail, THUMB, THUMB))

        fun pos(at: Int, p: Pos) { le16(t, at, p.x); le16(t, at + 2, p.y) }
        pos(0x17A, layout.monthTens); pos(0x17E, layout.monthUnits)
        pos(0x186, layout.dayTens); pos(0x18A, layout.dayUnits)
        fun stat(alignAt: Int, p: Pos) {
            // Hidden values are left-aligned so they stay inside the corner the round screen doesn't show.
            if (p == HIDDEN) t[alignAt] = 0 else layout.statAlign?.let { t[alignAt] = it.toByte() }
            pos(alignAt + 1, p)
        }
        stat(0x191, layout.battery)
        stat(0x1A3, layout.heartRate)
        stat(0x1BD, layout.kcal)
        stat(0x1CE, layout.steps)
        pos(0x1EB, layout.hourTens); pos(0x1EF, layout.hourUnits)
        pos(0x1F3, layout.minuteTens); pos(0x1F7, layout.minuteUnits)
        return t + img.toByteArray()
    }

    // ───────────── analog faces (real watch-drawn hands) ─────────────

    /**
     * A hand drawn pointing at 12 o'clock. The watch rotates it around the screen centre ([PIVOT], [PIVOT]);
     * [pivotY] is the row of the image that sits on the centre.
     */
    class Hand(val argb: IntArray, val w: Int, val h: Int, val pivotY: Int) {
        val x get() = PIVOT - w / 2
        val y get() = PIVOT - pivotY
    }

    /** A fixed image drawn above the hands (centre cap). */
    class Sprite(val argb: IntArray, val w: Int, val h: Int, val x: Int, val y: Int)

    /** Day of month in [font] at two digit positions. */
    class DayDigits(val font: Font, val tens: Pos, val units: Pos)

    /** Seven same-size weekday images, Sunday first, drawn at [pos]. */
    class Weekday(val images: List<IntArray>, val w: Int, val h: Int, val pos: Pos) {
        init { require(images.size == 7 && images.all { it.size == w * h }) }
    }

    const val PIVOT = 233

    /**
     * Analog face, laid out as store analog faces are (decoded from "Simple Timeless"):
     * header · font table · element table [01 23 region+background] [01 0F day] [01 04 weekday]
     * [01 0A 00/01/02 hour/minute/second hand: x y off w h pivotX pivotY] [01 00 cap] 00 00 ·
     * a 16-byte placeholder image · background · other images · thumbnail last.
     */
    fun buildAnalog(
        background: IntArray, thumbnail: IntArray,
        hour: Hand, minute: Hand, second: Hand?,
        cap: Sprite? = null, day: DayDigits? = null, weekday: Weekday? = null,
    ): ByteArray = buildAnalogUnchecked(background, thumbnail, hour, minute, second, cap, day, weekday)
        .also { synchronized(untested) { untested.add(System.identityHashCode(it)) } }

    /**
     * Files with hands have never been verified on a real watch, and one sent a TECNO Watch Neo into a reboot
     * loop (1.4.0). [MoYoungFaceUpload.installFaceFile] refuses them until the format is checked against a store face.
     */
    private val untested = mutableSetOf<Int>()
    fun isUntested(file: ByteArray): Boolean = synchronized(untested) { System.identityHashCode(file) in untested }

    private fun buildAnalogUnchecked(
        background: IntArray, thumbnail: IntArray,
        hour: Hand, minute: Hand, second: Hand?,
        cap: Sprite?, day: DayDigits?, weekday: Weekday?,
    ): ByteArray {
        require(background.size == SIZE * SIZE && thumbnail.size == THUMB * THUMB)
        val fonts = listOfNotNull(day?.font)
        val head = ByteArrayOutputStream()
        // Sizes first, so every offset is known before writing.
        val fontBytes = fonts.size * 83 + 2
        val elemBytes = 26 + (if (day != null) 12 else 0) + (if (weekday != null) 7 + 56 else 0) +
            19 * (if (second != null) 3 else 2) + (if (cap != null) 14 else 0) + 2
        val elemAt = 0x10 + fontBytes
        // Images start on a 4-byte boundary (as in store faces); zero padding after the table's 00 00 end mark.
        val placeholderAt = (elemAt + elemBytes + 3) and 3.inv()
        val bgAt = placeholderAt + PLACEHOLDER.size

        val img = ByteArrayOutputStream()
        fun add(argb: IntArray, w: Int, h: Int): Int { val at = bgAt + img.size(); img.write(JieliImage.encode(argb, w, h)); return at }
        add(background, SIZE, SIZE)
        val glyphAt = fonts.map { f -> f.glyphs.map { add(it, f.w, f.h) } }
        val weekAt = weekday?.images?.map { add(it, weekday.w, weekday.h) }
        val handAt = listOfNotNull(hour, minute, second).map { add(it.argb, it.w, it.h) }
        val capAt = cap?.let { add(it.argb, it.w, it.h) }
        val thumbAt = bgAt + img.size()
        img.write(JieliImage.encode(thumbnail, THUMB, THUMB))

        fun u8(v: Int) = head.write(v and 0xFF)
        fun u16(v: Int) { u8(v); u8(v shr 8) }
        fun u32(v: Int) { u16(v and 0xFFFF); u16(v ushr 16) }
        // Header.
        u8(0x23); u8(0x01); u8(0xFF); u8(0xFF); u32(thumbAt); u16(THUMB); u16(THUMB); u16(0x10); u16(elemAt)
        // Fonts.
        fonts.forEachIndexed { n, f ->
            u8(1); u8(1); u8(n)
            glyphAt[n].forEach { o -> u32(o); u16(f.w); u16(f.h) }
        }
        u16(0)
        check(head.size() == elemAt)
        // Elements.
        u8(1); u8(0x23); u32(thumbAt - bgAt); u16(1); u16(1); u16(1); u16(1); u16(0); u16(0); u32(bgAt); u16(SIZE); u16(SIZE)
        if (day != null) { u8(1); u8(0x0F); u8(0); u8(0); u16(day.tens.x); u16(day.tens.y); u16(day.units.x); u16(day.units.y) }
        if (weekday != null) {
            u8(1); u8(0x04); u8(1); u16(weekday.pos.x); u16(weekday.pos.y)
            weekAt!!.forEach { o -> u32(o); u16(weekday.w); u16(weekday.h) }
        }
        listOfNotNull(hour, minute, second).forEachIndexed { i, h ->
            u8(1); u8(0x0A); u8(i); u16(h.x); u16(h.y); u32(handAt[i]); u16(h.w); u16(h.h); u16(PIVOT); u16(PIVOT)
        }
        if (cap != null) { u8(1); u8(0x00); u16(cap.x); u16(cap.y); u32(capAt!!); u16(cap.w); u16(cap.h) }
        u16(0)
        while (head.size() < placeholderAt) u8(0)
        check(head.size() == placeholderAt) { "element table ${head.size()} != $placeholderAt" }
        head.write(PLACEHOLDER)
        return head.toByteArray() + img.toByteArray()
    }

    /** Tiny image every store face carries just before the background. */
    private val PLACEHOLDER = hex("01020000 08000000 04000001 c0000000")

    private fun le16(b: ByteArray, at: Int, v: Int) { b[at] = v.toByte(); b[at + 1] = (v shr 8).toByte() }
    private fun le32(b: ByteArray, at: Int, v: Int) { for (i in 0 until 4) b[at + i] = (v shr (8 * i)).toByte() }
    private fun hex(s: String): ByteArray = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}

/**
 * Jieli bitmap with alpha, as used inside face files: `01 02 00 00`, u32 payload size, then one u32 per 8×8 block
 * (`offset | length << 22 | raw << 31`, offset from the end of the 8-byte header), then block data. Blocks run left
 * to right, top to bottom; pixels inside a block snake (even rows →, odd rows ←). Pixels are RGB565 LE + alpha
 * (straight, not premultiplied). Block data is RLE: `0x80|n, px` repeats px n times, `n, px×n` is literal; a block
 * whose RLE would not be shorter is stored raw (64 pixels). The whole image is padded to 4 bytes.
 */
object JieliImage {
    fun encode(argb: IntArray, w: Int, h: Int): ByteArray {
        val bw = (w + 7) / 8
        val bh = (h + 7) / 8
        val table = ByteArray(bw * bh * 4)
        val data = ByteArrayOutputStream()
        val seq = IntArray(64)
        val rle = ByteArrayOutputStream()
        val lit = ArrayList<Int>(64)
        fun px(x: Int, y: Int): Int {
            val c = argb[y * w + x]
            val a = c ushr 24
            if (a == 0) return 0
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            return (((r shr 3) shl 11) or ((g shr 2) shl 5) or (b shr 3)) or (a shl 16)
        }
        fun put(o: ByteArrayOutputStream, p: Int) { o.write(p and 0xFF); o.write((p shr 8) and 0xFF); o.write(p ushr 16) }
        var bi = 0
        for (by in 0 until bh) for (bx in 0 until bw) {
            var n = 0
            for (r in 0 until 8) for (k in 0 until 8) {
                val c = if (r % 2 == 0) k else 7 - k
                val x = bx * 8 + c; val y = by * 8 + r
                seq[n++] = if (x < w && y < h) px(x, y) else 0
            }
            rle.reset(); lit.clear()
            fun flush() {
                if (lit.isEmpty()) return
                rle.write(lit.size); lit.forEach { put(rle, it) }; lit.clear()
            }
            var i = 0
            while (i < 64) {
                var j = i
                while (j < 64 && seq[j] == seq[i]) j++
                if (j - i >= 2) { flush(); rle.write(0x80 or (j - i)); put(rle, seq[i]); i = j } else { lit.add(seq[i]); i++ }
            }
            flush()
            val raw = rle.size() >= 192
            val blk = if (raw) ByteArrayOutputStream().also { o -> seq.forEach { put(o, it) } }.toByteArray() else rle.toByteArray()
            val v = (table.size + data.size()) or (blk.size shl 22) or (if (raw) 1 shl 31 else 0)
            for (q in 0 until 4) table[bi * 4 + q] = (v shr (8 * q)).toByte()
            data.write(blk); bi++
        }
        val payload = table.size + data.size()
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(1, 2, 0, 0))
        for (q in 0 until 4) out.write((payload shr (8 * q)) and 0xFF)
        out.write(table); out.write(data.toByteArray())
        while (out.size() % 4 != 0) out.write(0)
        return out.toByteArray()
    }
}
