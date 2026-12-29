package ua.monosync.core

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.Locale
import java.util.TreeMap
import java.util.zip.Deflater

/** Just enough of a PDF writer for a report: text in two embedded fonts, boxes and lines. */
class Pdf(regular: ByteArray, bold: ByteArray) {
    private class Ttf(val bytes: ByteArray) {
        private val b = ByteBuffer.wrap(bytes)
        private val tables = (0 until b.getShort(4)).associate { i -> String(bytes, 12 + i * 16, 4) to b.getInt(12 + i * 16 + 8) }
        private fun u16(at: Int) = b.getShort(at).toInt() and 0xFFFF
        private val head = tables.getValue("head")
        private val hhea = tables.getValue("hhea")
        private val hmtx = tables.getValue("hmtx")
        private val unit = u16(head + 18)
        val box = List(4) { b.getShort(head + 36 + it * 2) * 1000 / unit }
        val ascent = b.getShort(hhea + 4) * 1000 / unit
        val descent = b.getShort(hhea + 6) * 1000 / unit
        private val metrics = u16(hhea + 34)
        val used = TreeMap<Int, Int>()

        private val map: Int = tables.getValue("cmap").let { c -> (0 until u16(c + 2)).map { c + b.getInt(c + 4 + it * 8 + 4) }.first { u16(it) == 4 } }
        private fun glyph(c: Int): Int {
            val n = u16(map + 6)
            for (i in 0 until n step 2) {
                if (u16(map + 14 + i) < c) continue
                val start = u16(map + 16 + n + i)
                if (start > c) return 0
                val delta = u16(map + 16 + 2 * n + i)
                val at = map + 16 + 3 * n + i
                val range = u16(at)
                return if (range == 0) (c + delta) and 0xFFFF else u16(at + range + (c - start) * 2).let { if (it == 0) 0 else (it + delta) and 0xFFFF }
            }
            return 0
        }

        fun glyphs(s: String): List<Int> = s.mapNotNull { c ->
            val g = glyph(c.code).takeIf { it > 0 } ?: (if (c.isWhitespace()) glyph(32) else 0)
            g.takeIf { it > 0 }?.also { used.putIfAbsent(it, if (c.isWhitespace()) 32 else c.code) }
        }

        fun width(g: Int) = u16(hmtx + minOf(g, metrics - 1) * 4) * 1000 / unit
    }

    private val fonts = listOf(Ttf(regular), Ttf(bold))
    private val pages = ArrayList<StringBuilder>()
    private val now get() = pages.last()

    private fun n(v: Float) = String.format(Locale.US, "%.2f", v)
    private fun rgb(c: Int) = listOf(16, 8, 0).joinToString(" ") { n((c shr it and 255) / 255f) }

    fun page() { pages += StringBuilder() }

    fun width(s: String, size: Float, bold: Boolean = false) = fonts[if (bold) 1 else 0].let { f -> f.glyphs(s).sumOf { f.width(it) } * size / 1000 }

    fun text(s: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false) {
        val f = if (bold) 1 else 0
        val hex = fonts[f].glyphs(s).joinToString("") { "%04X".format(it) }
        if (hex.isNotEmpty()) now.append("BT /F$f ${n(size)} Tf ${rgb(color)} rg ${n(x)} ${n(HEIGHT - y)} Td <$hex> Tj ET\n")
    }

    fun right(s: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false) = text(s, x - width(s, size, bold), y, size, color, bold)

    fun cut(s: String, size: Float, room: Float): String {
        if (width(s, size) <= room) return s
        var t = s
        while (t.isNotEmpty() && width("$t…", size) > room) t = t.dropLast(1)
        return t.trimEnd() + "…"
    }

    fun fit(s: String, size: Float, room: Float, bold: Boolean) = minOf(size, size * room / width(s, size, bold).coerceAtLeast(1f))

    fun box(x: Float, y: Float, w: Float, h: Float, color: Int, r: Float) {
        val q = minOf(r, w / 2, h / 2)
        val k = q * 0.45f
        val t = HEIGHT - y
        val b = t - h
        now.append(rgb(color)).append(" rg ").append(
            listOf(
                "${n(x + q)} ${n(t)} m ${n(x + w - q)} ${n(t)} l ${n(x + w - k)} ${n(t)} ${n(x + w)} ${n(t - k)} ${n(x + w)} ${n(t - q)} c",
                "${n(x + w)} ${n(b + q)} l ${n(x + w)} ${n(b + k)} ${n(x + w - k)} ${n(b)} ${n(x + w - q)} ${n(b)} c",
                "${n(x + q)} ${n(b)} l ${n(x + k)} ${n(b)} ${n(x)} ${n(b + k)} ${n(x)} ${n(b + q)} c",
                "${n(x)} ${n(t - q)} l ${n(x)} ${n(t - k)} ${n(x + k)} ${n(t)} ${n(x + q)} ${n(t)} c f\n",
            ).joinToString(" "),
        )
    }

    fun line(x: Float, y: Float, to: Float, color: Int) {
        now.append("${rgb(color)} RG 0.7 w ${n(x)} ${n(HEIGHT - y)} m ${n(to)} ${n(HEIGHT - y)} l S\n")
    }

    fun done(): ByteArray {
        val out = ByteArrayOutputStream()
        val at = TreeMap<Int, Int>()
        fun put(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
        fun obj(id: Int, body: String) { at[id] = out.size(); put("$id 0 obj\n$body\nendobj\n") }
        fun stream(id: Int, data: ByteArray, more: String = "") {
            val z = ByteArrayOutputStream()
            Deflater().run { setInput(data); finish(); val buf = ByteArray(1 shl 14); while (!finished()) z.write(buf, 0, deflate(buf)); end() }
            at[id] = out.size()
            put("$id 0 obj\n<</Length ${z.size()}/Filter/FlateDecode$more>>stream\n"); out.write(z.toByteArray()); put("\nendstream\nendobj\n")
        }
        put("%PDF-1.5\n%\u00e2\u00e3\u00cf\u00d3\n")
        obj(1, "<</Type/Catalog/Pages 2 0 R>>")
        val first = 3 + fonts.size * 5
        obj(2, "<</Type/Pages/Count ${pages.size}/Kids[${pages.indices.joinToString(" ") { "${first + it * 2} 0 R" }}]>>")
        fonts.forEachIndexed { i, f ->
            val id = 3 + i * 5
            obj(id, "<</Type/Font/Subtype/Type0/BaseFont/Report$i/Encoding/Identity-H/DescendantFonts[${id + 1} 0 R]/ToUnicode ${id + 4} 0 R>>")
            obj(id + 1, "<</Type/Font/Subtype/CIDFontType2/BaseFont/Report$i/CIDSystemInfo<</Registry(Adobe)/Ordering(Identity)/Supplement 0>>/FontDescriptor ${id + 2} 0 R/CIDToGIDMap/Identity/W[${f.used.keys.joinToString(" ") { "$it[${f.width(it)}]" }}]>>")
            obj(id + 2, "<</Type/FontDescriptor/FontName/Report$i/Flags 4/FontBBox[${f.box.joinToString(" ")}]/ItalicAngle 0/Ascent ${f.ascent}/Descent ${f.descent}/CapHeight 700/StemV 80/FontFile2 ${id + 3} 0 R>>")
            stream(id + 3, f.bytes, "/Length1 ${f.bytes.size}")
            val chars = f.used.entries.chunked(100).joinToString("\n") { l -> "${l.size} beginbfchar\n" + l.joinToString("\n") { "<%04X> <%04X>".format(it.key, it.value) } + "\nendbfchar" }
            stream(id + 4, "/CIDInit /ProcSet findresource begin 12 dict begin begincmap /CMapName /U def /CMapType 2 def 1 begincodespacerange <0000> <FFFF> endcodespacerange\n$chars\nendcmap end end".toByteArray())
        }
        pages.forEachIndexed { i, p ->
            obj(first + i * 2, "<</Type/Page/Parent 2 0 R/MediaBox[0 0 ${n(WIDTH)} ${n(HEIGHT)}]/Resources<</Font<<${fonts.indices.joinToString("") { "/F$it ${3 + it * 5} 0 R" }}>>>>/Contents ${first + i * 2 + 1} 0 R>>")
            stream(first + i * 2 + 1, p.toString().toByteArray(Charsets.ISO_8859_1))
        }
        val xref = out.size()
        put("xref\n0 ${at.size + 1}\n0000000000 65535 f \n" + at.values.joinToString("") { "%010d 00000 n \n".format(it) } + "trailer<</Size ${at.size + 1}/Root 1 0 R>>\nstartxref\n$xref\n%%EOF")
        return out.toByteArray()
    }

    companion object {
        const val WIDTH = 595.28f
        const val HEIGHT = 841.89f
    }
}
