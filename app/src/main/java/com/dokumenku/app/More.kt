package com.dokumenku.app

import android.graphics.Bitmap
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import org.w3c.dom.Element
import java.io.ByteArrayOutputStream

// ---------- Word: tabel dan gambar ----------
private fun Docx.insertXml(after: Int, body: String) {
    val ns = "xmlns:w=\"$W\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" " +
        "xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" " +
        "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
        "xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\""
    val p = paragraphs[after]
    val next = p.nextSibling
    val nodes = xml("<x $ns>$body</x>".toByteArray()).documentElement.childNodes
    for (i in 0 until nodes.length) p.parentNode.insertBefore(doc.importNode(nodes.item(i), true), next)
    refresh()
}

fun Docx.insertTable(after: Int) {
    val borders = listOf("top", "left", "bottom", "right", "insideH", "insideV")
        .joinToString("") { "<w:$it w:val=\"single\" w:sz=\"4\" w:color=\"808080\"/>" }
    val row = "<w:tr>" + "<w:tc><w:p/></w:tc>".repeat(3) + "</w:tr>"
    insertXml(after, "<w:tbl><w:tblPr><w:tblW w:w=\"5000\" w:type=\"pct\"/><w:tblBorders>$borders</w:tblBorders></w:tblPr>" +
        "<w:tblGrid>" + "<w:gridCol w:w=\"3000\"/>".repeat(3) + "</w:tblGrid>" + row.repeat(3) + "</w:tbl><w:p/>")
}

fun Docx.insertImage(after: Int, image: Bitmap) {
    var n = 1
    while ("word/media/app$n.png" in files) n++
    files["word/media/app$n.png"] = ByteArrayOutputStream().also { image.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    val relPath = "word/_rels/document.xml.rels"
    val rel = "<Relationship Id=\"rIdApp$n\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/app$n.png\"/>"
    val old = files[relPath]?.let { String(it) }
        ?: "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"></Relationships>"
    files[relPath] = old.replace(Regex("<Relationships([^>]*?)/>"), "<Relationships$1></Relationships>")
        .replace("</Relationships>", "$rel</Relationships>").toByteArray()
    val types = String(files.getValue("[Content_Types].xml"))
    if ("Extension=\"png\"" !in types) files["[Content_Types].xml"] =
        types.replace("</Types>", "<Default Extension=\"png\" ContentType=\"image/png\"/></Types>").toByteArray()
    val cx = 5029200L
    val cy = cx * image.height / image.width
    val size = "cx=\"$cx\" cy=\"$cy\""
    insertXml(after, "<w:p><w:r><w:drawing><wp:inline><wp:extent $size/><wp:docPr id=\"${1000 + n}\" name=\"Gambar $n\"/>" +
        "<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><pic:pic>" +
        "<pic:nvPicPr><pic:cNvPr id=\"${1000 + n}\" name=\"app$n.png\"/><pic:cNvPicPr/></pic:nvPicPr>" +
        "<pic:blipFill><a:blip r:embed=\"rIdApp$n\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>" +
        "<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext $size/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr>" +
        "</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>")
}

// ---------- Excel: baris dan urutkan ----------
private fun Xlsx.checkSimple(s: Int) = require(
    listOf("mergeCell", "conditionalFormatting", "tablePart", "dataValidation", "hyperlink")
        .none { docs[s].documentElement.all(S, it).isNotEmpty() }
) { "Sheet berisi sel gabungan, tabel, atau aturan khusus; belum didukung" }

private fun renumber(row: Element, n: Int) {
    row.setAttribute("r", "$n")
    row.all(S, "c").forEach { c -> c.setAttribute("r", c.getAttribute("r").takeWhile { it.isLetter() } + n) }
}

/** delta = 1 menyisipkan baris di posisi `at`, delta = -1 menghapusnya. */
fun Xlsx.shiftRows(s: Int, at: Int, delta: Int) {
    checkSimple(s)
    val formulas = docs.flatMap { it.documentElement.all(S, "f") }
    require(formulas.none { f -> f.hasAttribute("t") || f.textContent.any { it == '!' || it == '"' } }) {
        "Rumus antar-sheet, bersama, atau berisi teks belum didukung"
    }
    val ref = Regex("(?<![A-Za-z_])(\\$?[A-Z]{1,3}\\$?)(\\d+)(?::(\\$?[A-Z]{1,3}\\$?)(\\d+))?(?![\\dA-Za-z_(])")
    val updated = docs[s].documentElement.all(S, "f").map { f ->
        f to ref.replace(f.textContent) { m ->
            val (c1, r1, c2, r2) = m.destructured
            val a = r1.toInt()
            val b = r2.toIntOrNull()
            if (delta < 0) require(!(a == at && (b == null || b == at))) { "Baris ini dipakai oleh rumus" }
            val start = if (a > at || (delta > 0 && a == at)) a + delta else a
            val end = b?.let { if (it >= at) it + delta else it }
            "$c1$start" + if (end != null) ":$c2$end" else ""
        }
    }
    updated.forEach { (f, text) -> f.textContent = text }
    val data = docs[s].documentElement.all(S, "sheetData").first()
    data.all(S, "row").forEach { row ->
        val n = row.getAttribute("r").toInt()
        if (delta < 0 && n == at) data.removeChild(row)
        else if (n >= at) renumber(row, n + delta)
    }
}

/** Urutkan baris 2 dst. berdasarkan kolom; baris 1 dianggap judul. */
fun Xlsx.sortRows(s: Int, column: Int, ascending: Boolean) {
    checkSimple(s)
    require(docs.all { it.documentElement.all(S, "f").isEmpty() }) { "Urutkan belum mendukung file berisi rumus" }
    val values = cells(s)
    val data = docs[s].documentElement.all(S, "sheetData").first()
    val rows = data.all(S, "row").filter { it.getAttribute("r").toInt() > 1 }
    val (filled, empty) = rows.map { it to (values["${colName(column)}${it.getAttribute("r")}"] ?: "") }
        .partition { it.second.isNotEmpty() }
    val order = Comparator<Pair<Element, String>> { x, y ->
        val a = x.second.toDoubleOrNull()
        val b = y.second.toDoubleOrNull()
        if (a != null && b != null) a.compareTo(b) else if (a != null) -1 else if (b != null) 1
        else x.second.compareTo(y.second, ignoreCase = true)
    }
    val sorted = filled.sortedWith(if (ascending) order else order.reversed()) + empty
    rows.forEach { data.removeChild(it) }
    sorted.forEachIndexed { i, (row, _) -> renumber(row, i + 2); data.appendChild(row) }
}

// ---------- PDF: kata sandi ----------
fun lockPdf(bytes: ByteArray, password: String): ByteArray = PDDocument.load(bytes).use { d ->
    d.protect(StandardProtectionPolicy(password, password, AccessPermission()).apply { encryptionKeyLength = 128 })
    ByteArrayOutputStream().also { d.save(it) }.toByteArray()
}
