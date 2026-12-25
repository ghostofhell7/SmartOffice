package com.dokumenku.app

import android.graphics.pdf.PdfDocument
import android.text.StaticLayout
import android.text.TextPaint
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
const val S = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"

fun unzip(b: ByteArray): LinkedHashMap<String, ByteArray> {
    val out = LinkedHashMap<String, ByteArray>()
    ZipInputStream(ByteArrayInputStream(b)).use { z ->
        while (true) { val e = z.nextEntry ?: break; out[e.name] = z.readBytes() }
    }
    return out
}
fun zip(m: Map<String, ByteArray>): ByteArray {
    val o = ByteArrayOutputStream()
    ZipOutputStream(o).use { z -> m.forEach { (n, d) -> z.putNextEntry(ZipEntry(n)); z.write(d); z.closeEntry() } }
    return o.toByteArray()
}
fun xml(b: ByteArray): org.w3c.dom.Document =
    DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(ByteArrayInputStream(b))
fun org.w3c.dom.Document.bytes(): ByteArray {
    val o = ByteArrayOutputStream()
    TransformerFactory.newInstance().newTransformer().transform(DOMSource(this), StreamResult(o))
    return o.toByteArray()
}
fun Element.all(ns: String, n: String): List<Element> =
    getElementsByTagNameNS(ns, n).let { l -> (0 until l.length).map { l.item(it) as Element } }
fun Element.add(ns: String, n: String, before: org.w3c.dom.Node? = null): Element {
    val e = ownerDocument.createElementNS(ns, (prefix?.let { "$it:" } ?: "") + n)
    insertBefore(e, before)
    return e
}
fun Element.child(n: String) = all(W, n).firstOrNull { it.parentNode == this }

/** Edit DOCX langsung pada XML asli, sehingga gaya, tabel, dan gambar tetap ada. */
class Docx(bytes: ByteArray) {
    private val files = unzip(bytes)
    private val doc = xml(files.getValue("word/document.xml"))
    var paragraphs = doc.documentElement.all(W, "p")
        private set
    fun has(i: Int, tag: String) = paragraphs[i].all(W, "r").any { it.child("rPr")?.child(tag) != null }
    fun alignment(i: Int) = paragraphs[i].child("pPr")?.child("jc")?.getAttributeNS(W, "val") ?: "left"
    fun align(i: Int, value: String) {
        val p = paragraphs[i]
        val pr = p.child("pPr") ?: p.add(W, "pPr", p.firstChild)
        pr.child("jc")?.let { pr.removeChild(it) }
        val after = listOf("textDirection", "textAlignment", "textboxTightWrap", "outlineLvl", "divId", "cnfStyle", "rPr", "sectPr", "pPrChange")
        var next = pr.firstChild
        while (next != null && next.localName !in after) next = next.nextSibling
        pr.add(W, "jc", next).setAttributeNS(W, "w:val", value)
    }
    fun insertAfter(i: Int, value: String) {
        val p = paragraphs[i]
        val n = doc.createElementNS(W, "w:p")
        p.parentNode.insertBefore(n, p.nextSibling)
        p.child("pPr")?.let { old ->
            val copy = old.cloneNode(true) as Element
            copy.child("sectPr")?.let { copy.removeChild(it) }
            n.appendChild(copy)
        }
        val run = n.add(W, "r")
        p.all(W, "r").lastOrNull()?.child("rPr")?.let { run.appendChild(it.cloneNode(true)) }
        val t = run.add(W, "t")
        t.textContent = value
        t.setAttributeNS("http://www.w3.org/XML/1998/namespace", "xml:space", "preserve")
        paragraphs = doc.documentElement.all(W, "p")
    }

    fun text(i: Int) = paragraphs[i].all(W, "t").joinToString("") { it.textContent }
    fun setText(i: Int, value: String) {
        val p = paragraphs[i]
        val t = p.all(W, "t").ifEmpty { listOf((p.all(W, "r").firstOrNull() ?: p.add(W, "r")).add(W, "t")) }
        t.forEachIndexed { n, e -> e.textContent = if (n == 0) value else "" }
        t[0].setAttributeNS("http://www.w3.org/XML/1998/namespace", "xml:space", "preserve")
    }
    /** tag: b, i, strike, u */
    fun toggle(i: Int, tag: String) {
        val runs = paragraphs[i].all(W, "r").ifEmpty { listOf(paragraphs[i].add(W, "r")) }
        val on = runs.any { it.child("rPr")?.child(tag) != null }
        runs.forEach { r ->
            val pr = r.child("rPr") ?: r.add(W, "rPr", r.firstChild)
            val old = pr.child(tag)
            if (on) old?.let { pr.removeChild(it) }
            else if (old == null) {
                // urutan elemen di rPr diatur skema Word
                val order = ("rStyle rFonts b bCs i iCs caps smallCaps strike dstrike outline shadow emboss imprint " +
                    "noProof snapToGrid vanish webHidden color spacing w kern position sz szCs highlight u effect " +
                    "bdr shd fitText vertAlign rtl cs em lang eastAsianLayout specVanish oMath").split(" ")
                var next = pr.firstChild
                while (next != null && order.indexOf(next.localName) <= order.indexOf(tag)) next = next.nextSibling
                val e = pr.add(W, tag, next)
                val value = mapOf("u" to "single", "highlight" to "yellow", "color" to "C00000")[tag]
                if (value != null) e.setAttributeNS(W, "w:val", value)
            }
        }
    }
    fun save(): ByteArray { files["word/document.xml"] = doc.bytes(); return zip(files) }
}

fun colIndex(ref: String) = ref.takeWhile { it.isLetter() }.fold(0) { a, c -> a * 26 + (c.uppercaseChar() - 'A' + 1) }
fun colName(n: Int): String = if (n <= 0) "" else colName((n - 1) / 26) + ('A' + (n - 1) % 26)
fun rowIndex(ref: String) = ref.dropWhile { it.isLetter() }.toInt()

class Xlsx(bytes: ByteArray) {
    private val files = unzip(bytes)
    val sheets = files.keys.filter { it.matches(Regex("xl/worksheets/sheet\\d+\\.xml")) }
        .sortedBy { it.filter(Char::isDigit).toInt() }
    private val docs = sheets.map { xml(files.getValue(it)) }
    private val shared = files["xl/sharedStrings.xml"]?.let { b ->
        xml(b).documentElement.all(S, "si").map { si -> si.all(S, "t").joinToString("") { it.textContent } }
    } ?: emptyList()

    fun cells(s: Int): Map<String, String> = docs[s].documentElement.all(S, "c").associate { c ->
        val f = c.all(S, "f").firstOrNull()?.textContent
        val v = c.all(S, "v").firstOrNull()?.textContent ?: ""
        c.getAttribute("r") to when {
            !f.isNullOrEmpty() -> "=$f"
            c.getAttribute("t") == "s" -> shared.getOrElse(v.toIntOrNull() ?: -1) { "" }
            c.getAttribute("t") == "inlineStr" -> c.all(S, "t").joinToString("") { it.textContent }
            else -> v
        }
    }
    fun set(s: Int, ref: String, value: String) {
        val data = docs[s].documentElement.all(S, "sheetData").first()
        val r = rowIndex(ref)
        val rows = data.all(S, "row")
        val row = rows.firstOrNull { it.getAttribute("r").toInt() == r }
            ?: data.add(S, "row", rows.firstOrNull { it.getAttribute("r").toInt() > r }).apply { setAttribute("r", "$r") }
        val cs = row.all(S, "c")
        val c = cs.firstOrNull { it.getAttribute("r") == ref }
            ?: row.add(S, "c", cs.firstOrNull { colIndex(it.getAttribute("r")) > colIndex(ref) }).apply { setAttribute("r", ref) }
        while (c.firstChild != null) c.removeChild(c.firstChild)
        c.removeAttribute("t")
        when {
            value.startsWith("=") -> c.add(S, "f").textContent = value.drop(1)
            value.toDoubleOrNull()?.isFinite() == true -> c.add(S, "v").textContent = value
            value.isNotEmpty() -> { c.setAttribute("t", "inlineStr"); c.add(S, "is").add(S, "t").textContent = value }
        }
    }
    fun save(): ByteArray {
        docs.forEachIndexed { i, d ->
            // buang cache hasil formula agar Excel menghitung ulang
            d.documentElement.all(S, "c").filter { it.all(S, "f").isNotEmpty() }.forEach { c ->
                c.all(S, "v").forEach { c.removeChild(it) }; c.removeAttribute("t")
            }
            files[sheets[i]] = d.bytes()
        }
        if (files.remove("xl/calcChain.xml") != null) {
            for (n in listOf("[Content_Types].xml", "xl/_rels/workbook.xml.rels"))
                files[n] = String(files.getValue(n)).replace(Regex("<(Override|Relationship)\\b[^>]*calcChain[^>]*/>"), "").toByteArray()
        }
        return zip(files)
    }
}

fun evaluate(v: String, cells: Map<String, String>): String {
    val m = Regex("=(SUM|AVERAGE|MIN|MAX)\\(([A-Z]+)(\\d+):([A-Z]+)(\\d+)\\)", RegexOption.IGNORE_CASE).matchEntire(v) ?: return v
    val (fn, c1, r1, c2, r2) = m.destructured
    val nums = cells.filterKeys { colIndex(it) in colIndex(c1)..colIndex(c2) && rowIndex(it) in r1.toInt()..r2.toInt() }
        .values.mapNotNull { it.toDoubleOrNull() }
    if (nums.isEmpty()) return "0"
    return when (fn.uppercase()) { "SUM" -> nums.sum(); "AVERAGE" -> nums.average(); "MIN" -> nums.min(); else -> nums.max() }.toString()
}

// ---------- Konversi: semua format -> baris teks (sel dipisah TAB) ----------
fun toLines(b: ByteArray): List<String> = when (kind(b)) {
    "pdf" -> PDDocument.load(b).use { PDFTextStripper().apply { sortByPosition = true }.getText(it).lines() }
    "docx" -> Docx(b).let { d -> d.paragraphs.indices.map { d.text(it) } }
    "xlsx" -> Xlsx(b).let { x ->
        x.sheets.indices.flatMap { s ->
            val c = x.cells(s)
            c.keys.groupBy { rowIndex(it) }.toSortedMap().values.map { refs ->
                val byCol = refs.associateBy { colIndex(it) }
                (1..byCol.keys.max()).joinToString("\t") { i -> byCol[i]?.let { evaluate(c.getValue(it), c) } ?: "" }
            }
        }
    }
    else -> error("Format tidak didukung")
}
fun kind(b: ByteArray): String {
    if (b.size > 4 && String(b, 0, 4) == "%PDF") return "pdf"
    val names = unzip(b).keys
    return if ("word/document.xml" in names) "docx" else if ("xl/workbook.xml" in names) "xlsx" else "?"
}

private fun esc(s: String) = s.filter { it >= ' ' || it == '\t' }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
private const val PKG = "http://schemas.openxmlformats.org/package/2006"
private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
private const val CT = "application/vnd.openxmlformats-officedocument"
private fun rels(type: String, target: String) =
    "<Relationships xmlns=\"$PKG/relationships\"><Relationship Id=\"rId1\" Type=\"$REL/$type\" Target=\"$target\"/></Relationships>"
private fun types(vararg parts: Pair<String, String>) =
    "<Types xmlns=\"$PKG/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
        parts.joinToString("") { "<Override PartName=\"${it.first}\" ContentType=\"$CT.${it.second}+xml\"/>" } + "</Types>"
private fun pack(vararg f: Pair<String, String>) = zip(f.associate { it.first to it.second.toByteArray() })

fun writeDocx(lines: List<String>) = pack(
    "[Content_Types].xml" to types("/word/document.xml" to "wordprocessingml.document.main"),
    "_rels/.rels" to rels("officeDocument", "word/document.xml"),
    "word/document.xml" to "<w:document xmlns:w=\"$W\"><w:body>" + lines.joinToString("") { l ->
        "<w:p><w:r>" + l.split('\t').joinToString("<w:tab/>") { "<w:t xml:space=\"preserve\">${esc(it)}</w:t>" } + "</w:r></w:p>"
    } + "</w:body></w:document>")

fun writeXlsx(lines: List<String>): ByteArray {
    val rows = lines.mapIndexed { r, l ->
        "<row r=\"${r + 1}\">" + l.split(Regex("\t| {2,}")).mapIndexed { c, v ->
            val ref = "${colName(c + 1)}${r + 1}"
            if (v.startsWith("=SUM(")) "<c r=\"$ref\"><f>${esc(v.drop(1))}</f></c>"
            else if (v.toDoubleOrNull()?.isFinite() == true) "<c r=\"$ref\"><v>$v</v></c>"
            else "<c r=\"$ref\" t=\"inlineStr\"><is><t>${esc(v)}</t></is></c>"
        }.joinToString("") + "</row>"
    }.joinToString("")
    return pack(
        "[Content_Types].xml" to types("/xl/workbook.xml" to "spreadsheetml.sheet.main", "/xl/worksheets/sheet1.xml" to "spreadsheetml.worksheet"),
        "_rels/.rels" to rels("officeDocument", "xl/workbook.xml"),
        "xl/workbook.xml" to "<workbook xmlns=\"$S\" xmlns:r=\"$REL\"><sheets><sheet name=\"Sheet1\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
        "xl/_rels/workbook.xml.rels" to rels("worksheet", "worksheets/sheet1.xml"),
        "xl/worksheets/sheet1.xml" to "<worksheet xmlns=\"$S\"><sheetData>$rows</sheetData></worksheet>")
}

/** PDF berisi teks asli (bisa dipilih), bukan gambar. */
fun writePdf(lines: List<String>): ByteArray {
    val pdf = PdfDocument()
    val paint = TextPaint().apply { textSize = 11f; isAntiAlias = true }
    var n = 1
    fun newPage() = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, n++).create())
    var page = newPage(); var y = 40f
    // potong paragraf panjang agar tidak terpotong di batas halaman
    lines.flatMap { it.replace("\t", "    ").chunked(1500).ifEmpty { listOf("") } }.forEach { l ->
        val layout = StaticLayout.Builder.obtain(l, 0, l.length, paint, 515).build()
        if (y + layout.height > 802 && y > 40f) { pdf.finishPage(page); page = newPage(); y = 40f }
        page.canvas.save(); page.canvas.translate(40f, y); layout.draw(page.canvas); page.canvas.restore()
        y += layout.height + 4
    }
    pdf.finishPage(page)
    return ByteArrayOutputStream().also { pdf.writeTo(it); pdf.close() }.toByteArray()
}
