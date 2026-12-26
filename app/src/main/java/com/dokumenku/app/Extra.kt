package com.dokumenku.app

import org.w3c.dom.Element

private fun Element.elements() = (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }

// ---------- Word ----------
fun Docx.lineSpacing(i: Int, lines: Float) {
    val p = paragraphs[i]
    val pr = p.child("pPr") ?: p.add(W, "pPr", p.firstChild)
    val e = pr.child("spacing") ?: run {
        val before = ("pStyle keepNext keepLines pageBreakBefore framePr widowControl numPr suppressLineNumbers pBdr shd tabs " +
            "suppressAutoHyphens kinsoku wordWrap overflowPunct topLinePunct autoSpaceDE autoSpaceDN bidi adjustRightInd snapToGrid").split(" ")
        pr.add(W, "spacing", pr.elements().firstOrNull { it.localName !in before })
    }
    e.setAttributeNS(W, "w:line", "${(lines * 240).toInt()}")
    e.setAttributeNS(W, "w:lineRule", "auto")
}

fun Docx.duplicate(i: Int) {
    val p = paragraphs[i]
    val copy = p.cloneNode(true) as Element
    copy.child("pPr")?.let { pr -> pr.child("sectPr")?.let { pr.removeChild(it) } }
    p.parentNode.insertBefore(copy, p.nextSibling)
    refresh()
}

fun Docx.delete(i: Int) {
    val p = paragraphs[i]
    val siblings = (p.parentNode as Element).elements().count { it.localName == "p" }
    require(paragraphs.size > 1 && siblings > 1 && p.child("pPr")?.child("sectPr") == null) { "Paragraf ini tidak bisa dihapus" }
    p.parentNode.removeChild(p)
    refresh()
}

// ---------- Excel ----------
fun Xlsx.widths(s: Int): Map<Int, Float> = docs[s].documentElement.all(S, "col").flatMap { c ->
    val w = c.getAttribute("width").toFloatOrNull() ?: return@flatMap emptyList()
    (c.getAttribute("min").toInt()..minOf(c.getAttribute("max").toInt(), 200)).map { it to w }
}.toMap()

fun Xlsx.widen(s: Int, column: Int, step: Int) {
    val root = docs[s].documentElement
    val width = ((widths(s)[column] ?: 12f) + step).coerceIn(4f, 60f)
    val cols = root.all(S, "cols").firstOrNull() ?: root.add(S, "cols", root.all(S, "sheetData").first())
    val old = cols.all(S, "col").firstOrNull { column in it.getAttribute("min").toInt()..it.getAttribute("max").toInt() }
    // pecah rentang lama agar hanya satu kolom yang berubah
    fun piece(from: Int, to: Int, source: Element?): Element? {
        if (from > to) return null
        val e = (source?.cloneNode(true) as Element?) ?: docs[s].createElementNS(S, cols.tagName.removeSuffix("s"))
        e.setAttribute("min", "$from"); e.setAttribute("max", "$to")
        return e
    }
    val target = piece(column, column, old)!!
    target.setAttribute("width", "$width"); target.setAttribute("customWidth", "1")
    val parts = listOfNotNull(old?.let { piece(it.getAttribute("min").toInt(), column - 1, it) }, target,
        old?.let { piece(column + 1, it.getAttribute("max").toInt(), it) })
    val next = if (old != null) old.nextSibling else cols.all(S, "col").firstOrNull { it.getAttribute("min").toInt() > column }
    old?.let { cols.removeChild(it) }
    parts.forEach { cols.insertBefore(it, next) }
}

/** Mengembalikan isi file baru yang sudah ditambah satu sheet kosong. */
fun Xlsx.addSheet(): ByteArray {
    val f = unzip(save())
    var n = 1
    while ("xl/worksheets/sheet$n.xml" in f) n++
    val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    val book = xml(f.getValue("xl/workbook.xml"))
    val list = book.documentElement.all(S, "sheets").first()
    val old = list.all(S, "sheet")
    var k = n
    while (old.any { it.getAttribute("name").equals("Sheet$k", true) }) k++
    val e = list.add(S, "sheet")
    e.setAttribute("name", "Sheet$k")
    e.setAttribute("sheetId", "${(old.maxOfOrNull { it.getAttribute("sheetId").toInt() } ?: 0) + 1}")
    e.setAttributeNS(rel, "r:id", "rIdSheetSO$n")
    f["xl/workbook.xml"] = book.bytes()
    f["xl/worksheets/sheet$n.xml"] = "<worksheet xmlns=\"$S\"><sheetData/></worksheet>".toByteArray()
    f["xl/_rels/workbook.xml.rels"] = String(f.getValue("xl/_rels/workbook.xml.rels")).replace("</Relationships>",
        "<Relationship Id=\"rIdSheetSO$n\" Type=\"$rel/worksheet\" Target=\"worksheets/sheet$n.xml\"/></Relationships>").toByteArray()
    f["[Content_Types].xml"] = String(f.getValue("[Content_Types].xml")).replace("</Types>",
        "<Override PartName=\"/xl/worksheets/sheet$n.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/></Types>").toByteArray()
    return zip(f)
}
