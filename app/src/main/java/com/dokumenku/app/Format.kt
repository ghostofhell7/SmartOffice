package com.dokumenku.app

import org.w3c.dom.Element

private fun Element.kids() = (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }
private fun Element.kid(n: String) = kids().firstOrNull { it.localName == n }

// ---------- Word ----------
private val runOrder = ("rStyle rFonts b bCs i iCs caps smallCaps strike dstrike outline shadow emboss imprint noProof snapToGrid " +
    "vanish webHidden color spacing w kern position sz szCs highlight u effect bdr shd fitText vertAlign rtl cs em lang").split(" ")

fun Docx.runValue(i: Int, tag: String, attr: String = "val"): String? =
    paragraphs[i].all(W, "r").firstNotNullOfOrNull { it.child("rPr")?.child(tag) }?.getAttributeNS(W, attr)

/** Set properti huruf untuk seluruh paragraf; attrs null berarti dihapus. */
fun Docx.runProp(i: Int, tag: String, attrs: Map<String, String>?) {
    paragraphs[i].all(W, "r").ifEmpty { listOf(paragraphs[i].add(W, "r")) }.forEach { r ->
        val pr = r.child("rPr") ?: r.add(W, "rPr", r.firstChild)
        pr.child(tag)?.let { pr.removeChild(it) }
        if (attrs != null) {
            val next = pr.kids().firstOrNull { runOrder.indexOf(it.localName) > runOrder.indexOf(tag) }
            val e = pr.add(W, tag, next)
            attrs.forEach { (k, v) -> e.setAttributeNS(W, "w:$k", v) }
        }
    }
}

private fun Docx.paraProp(i: Int, tag: String, before: List<String>): Element {
    val p = paragraphs[i]
    val pr = p.child("pPr") ?: p.add(W, "pPr", p.firstChild)
    return pr.child(tag) ?: pr.add(W, tag, pr.kids().firstOrNull { it.localName !in before })
}

fun Docx.listId(i: Int) = paragraphs[i].child("pPr")?.kid("numPr")?.kid("numId")?.getAttributeNS(W, "val")

fun Docx.indent(i: Int, step: Int) {
    val e = paraProp(i, "ind", ("pStyle keepNext keepLines pageBreakBefore framePr widowControl numPr suppressLineNumbers pBdr shd tabs " +
        "suppressAutoHyphens kinsoku wordWrap overflowPunct topLinePunct autoSpaceDE autoSpaceDN bidi adjustRightInd snapToGrid spacing").split(" "))
    val now = e.getAttributeNS(W, "left").toIntOrNull() ?: 0
    e.setAttributeNS(W, "w:left", "${(now + step * 720).coerceIn(0, 5760)}")
}

/** bullet = true untuk poin, false untuk nomor. Ditekan lagi untuk mematikan. */
fun Docx.toggleList(i: Int, bullet: Boolean) {
    val id = if (bullet) "901" else "902"
    if (listId(i) == id) {
        val pr = paragraphs[i].child("pPr")!!
        pr.removeChild(pr.kid("numPr")!!)
        return
    }
    ensureNumbering()
    val num = paraProp(i, "numPr", "pStyle keepNext keepLines pageBreakBefore framePr widowControl".split(" "))
    while (num.firstChild != null) num.removeChild(num.firstChild)
    num.add(W, "ilvl").setAttributeNS(W, "w:val", "0")
    num.add(W, "numId").setAttributeNS(W, "w:val", id)
}

private fun Docx.ensureNumbering() {
    val path = "word/numbering.xml"
    val existed = path in files
    val d = xml(files[path] ?: "<w:numbering xmlns:w=\"$W\"/>".toByteArray())
    val root = d.documentElement
    if (root.all(W, "num").any { it.getAttributeNS(W, "numId") == "901" }) return
    fun lvl(id: Int, fmt: String, text: String) = "<w:abstractNum w:abstractNumId=\"$id\"><w:lvl w:ilvl=\"0\"><w:start w:val=\"1\"/>" +
        "<w:numFmt w:val=\"$fmt\"/><w:lvlText w:val=\"$text\"/><w:pPr><w:ind w:left=\"720\" w:hanging=\"360\"/></w:pPr></w:lvl></w:abstractNum>"
    val extra = xml(("<w:numbering xmlns:w=\"$W\">" + lvl(901, "bullet", "•") + lvl(902, "decimal", "%1.") +
        "<w:num w:numId=\"901\"><w:abstractNumId w:val=\"901\"/></w:num><w:num w:numId=\"902\"><w:abstractNumId w:val=\"902\"/></w:num></w:numbering>").toByteArray())
    val firstNum = root.kid("num")
    extra.documentElement.kids().forEach { root.insertBefore(d.importNode(it, true), if (it.localName == "abstractNum") firstNum else null) }
    files[path] = d.bytes()
    if (!existed) register("word/_rels/document.xml.rels", "numbering", "numbering.xml", "/$path",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml", files)
}

private fun register(rels: String, type: String, target: String, part: String, contentType: String, files: MutableMap<String, ByteArray>) {
    val old = files[rels]?.let { String(it) } ?: "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"></Relationships>"
    val rel = "<Relationship Id=\"rIdSO$type\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/$type\" Target=\"$target\"/>"
    files[rels] = old.replace(Regex("<Relationships([^>]*?)/>"), "<Relationships$1></Relationships>")
        .replace("</Relationships>", "$rel</Relationships>").toByteArray()
    files["[Content_Types].xml"] = String(files.getValue("[Content_Types].xml"))
        .replace("</Types>", "<Override PartName=\"$part\" ContentType=\"$contentType\"/></Types>").toByteArray()
}

// ---------- Excel ----------
data class Look(val bold: Boolean = false, val italic: Boolean = false, val color: String? = null,
                val fill: String? = null, val align: String? = null, val format: Int = 0, val border: Boolean = false)

private fun Xlsx.styleSheet(): org.w3c.dom.Document = styles ?: run {
    val path = "xl/styles.xml"
    if (path !in files) {
        files[path] = ("<styleSheet xmlns=\"$S\"><fonts count=\"1\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>" +
            "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills>" +
            "<borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf/></cellStyleXfs>" +
            "<cellXfs count=\"1\"><xf xfId=\"0\"/></cellXfs></styleSheet>").toByteArray()
        register("xl/_rels/workbook.xml.rels", "styles", "styles.xml", "/$path",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml", files)
    }
    xml(files.getValue(path)).also { styles = it }
}

private fun org.w3c.dom.Document.list(n: String) = documentElement.kid(n)!!.kids()
private fun Xlsx.cell(s: Int, ref: String) = docs[s].documentElement.all(S, "c").firstOrNull { it.getAttribute("r") == ref }

fun Xlsx.looks(s: Int): Map<String, Look> {
    if ("xl/styles.xml" !in files) return emptyMap()
    val st = styleSheet()
    val xfs = st.list("cellXfs"); val fonts = st.list("fonts"); val fills = st.list("fills")
    fun rgb(e: Element?) = e?.getAttribute("rgb")?.takeLast(6)?.takeIf { it.length == 6 }
    return docs[s].documentElement.all(S, "c").filter { it.hasAttribute("s") }.associate { c ->
        val xf = xfs.getOrNull(c.getAttribute("s").toInt())
        val font = xf?.getAttribute("fontId")?.toIntOrNull()?.let { fonts.getOrNull(it) }
        val fill = xf?.getAttribute("fillId")?.toIntOrNull()?.let { fills.getOrNull(it) }
        c.getAttribute("r") to Look(font?.kid("b") != null, font?.kid("i") != null, rgb(font?.kid("color")),
            rgb(fill?.kid("patternFill")?.kid("fgColor")), xf?.kid("alignment")?.getAttribute("horizontal"),
            xf?.getAttribute("numFmtId")?.toIntOrNull() ?: 0,
            (xf?.getAttribute("borderId")?.toIntOrNull() ?: 0) > 0)
    }
}

private fun append(parent: Element, child: Element): Int {
    parent.appendChild(child)
    parent.setAttribute("count", "${parent.kids().size}")
    return parent.kids().size - 1
}

/** kind: b, i, color, fill, align, format */
fun Xlsx.style(s: Int, ref: String, kind: String, value: String = "") {
    if (cell(s, ref) == null) set(s, ref, "")
    val c = cell(s, ref)!!
    val st = styleSheet()
    val root = st.documentElement
    val xf = st.list("cellXfs")[c.getAttribute("s").toIntOrNull() ?: 0].cloneNode(true) as Element
    when (kind) {
        "b", "i", "color" -> {
            val font = st.list("fonts")[xf.getAttribute("fontId").toIntOrNull() ?: 0].cloneNode(true) as Element
            val old = font.kid(kind)
            old?.let { font.removeChild(it) }
            if (kind == "color") font.add(S, "color").setAttribute("rgb", "FF$value") else if (old == null) font.add(S, kind)
            xf.setAttribute("fontId", "${append(root.kid("fonts")!!, font)}")
            xf.setAttribute("applyFont", "1")
        }
        "fill" -> {
            val fill = root.kid("fills")!!.add(S, "fill")
            val pattern = fill.add(S, "patternFill")
            pattern.setAttribute("patternType", "solid")
            pattern.add(S, "fgColor").setAttribute("rgb", "FF$value")
            xf.setAttribute("fillId", "${append(root.kid("fills")!!, fill)}")
            xf.setAttribute("applyFill", "1")
        }
        "border" -> {
            val borders = root.kid("borders")!!
            val border = borders.add(S, "border")
            listOf("left", "right", "top", "bottom").forEach { border.add(S, it).setAttribute("style", "thin") }
            xf.setAttribute("borderId", "${append(borders, border)}")
            xf.setAttribute("applyBorder", "1")
        }
        "align" -> {
            val a = xf.kid("alignment") ?: xf.add(S, "alignment", xf.firstChild)
            a.setAttribute("horizontal", value)
            xf.setAttribute("applyAlignment", "1")
        }
        "format" -> {
            if (value == "170") {
                val formats = root.kid("numFmts") ?: root.add(S, "numFmts", root.firstChild)
                if (formats.kids().none { it.getAttribute("numFmtId") == "170" }) {
                    val f = formats.add(S, "numFmt")
                    f.setAttribute("numFmtId", "170"); f.setAttribute("formatCode", "\"Rp\" #,##0")
                    formats.setAttribute("count", "${formats.kids().size}")
                }
            }
            xf.setAttribute("numFmtId", value)
            xf.setAttribute("applyNumberFormat", "1")
        }
    }
    c.setAttribute("s", "${append(root.kid("cellXfs")!!, xf)}")
}

fun display(v: String, format: Int): String {
    val n = v.toDoubleOrNull() ?: return v
    val id = java.util.Locale("id", "ID")
    return when (format) {
        170 -> "Rp " + String.format(id, "%,.0f", n)
        4 -> String.format(id, "%,.2f", n)
        10 -> String.format(id, "%.2f%%", n * 100)
        else -> v.removeSuffix(".0")
    }
}

// ---------- Rumus ----------
fun evaluate(v: String, cells: Map<String, String>, depth: Int = 0): String {
    if (!v.startsWith("=")) return v
    if (depth > 20) return "#SIKLUS"
    return try {
        val r = Formula(v.drop(1), cells, depth).run()
        if (r is Boolean) r.toString().uppercase() else r.toString().removeSuffix(".0")
    } catch (e: Exception) { "#ERROR" }
}

private class Formula(src: String, val cells: Map<String, String>, val depth: Int) {
    private val t = Regex("\"[^\"]*\"|[A-Za-z]+\\d*|\\d+(\\.\\d+)?|<=|>=|<>|\\S").findAll(src.replace("$", "")).map { it.value }.toList()
    private var i = 0
    private fun peek() = t.getOrNull(i) ?: ""
    private fun next() = t[i++]
    private fun num(x: Any) = when (x) { is Double -> x; is Boolean -> if (x) 1.0 else 0.0; else -> x.toString().ifEmpty { "0" }.toDouble() }
    fun run(): Any = compare().also { require(i == t.size) }
    private fun compare(): Any {
        val a = sum()
        if (peek() !in listOf("=", "<>", "<", ">", "<=", ">=")) return a
        val op = next()
        val b = sum()
        val c = if (a is String && b is String) a.compareTo(b, true) else num(a).compareTo(num(b))
        return when (op) { "=" -> c == 0; "<>" -> c != 0; "<" -> c < 0; ">" -> c > 0; "<=" -> c <= 0; else -> c >= 0 }
    }
    private fun sum(): Any {
        var a = product()
        while (peek() == "+" || peek() == "-") a = if (next() == "+") num(a) + num(product()) else num(a) - num(product())
        return a
    }
    private fun product(): Any {
        var a = power()
        while (peek() == "*" || peek() == "/") a = if (next() == "*") num(a) * num(power())
            else num(a) / num(power()).also { require(it != 0.0) }
        return a
    }
    private fun power(): Any {
        var a = unary()
        while (peek() == "^") { next(); a = Math.pow(num(a), num(unary())) }
        return a
    }
    private fun unary(): Any = if (peek() == "-") { next(); -num(unary()) } else atom()
    private fun value(ref: String): Any {
        val s = evaluate(cells[ref] ?: "", cells, depth + 1)
        require(!s.startsWith("#"))
        return s.toDoubleOrNull() ?: s
    }
    private fun atom(): Any {
        val x = next()
        if (x == "(") return compare().also { require(next() == ")") }
        if (x.startsWith("\"")) return x.trim('"')
        x.toDoubleOrNull()?.let { return it }
        if (peek() != "(") return value(x.uppercase())
        next()
        val args = mutableListOf<Any>()
        while (peek() != ")") {
            if (t.getOrNull(i + 1) == ":") {
                val a = next().uppercase(); next(); val b = next().uppercase()
                for (c in colIndex(a)..colIndex(b)) for (r in rowIndex(a)..rowIndex(b)) {
                    val ref = "${colName(c)}$r"
                    if (!cells[ref].isNullOrEmpty()) args.add(value(ref))
                }
            } else args.add(compare())
            if (peek() == "," || peek() == ";") next()
        }
        next()
        val n = args.filterIsInstance<Double>()
        return when (x.uppercase()) {
            "SUM" -> n.sum()
            "AVERAGE" -> n.average().also { require(n.isNotEmpty()) }
            "MIN" -> n.minOrNull() ?: 0.0
            "MAX" -> n.maxOrNull() ?: 0.0
            "COUNT" -> n.size.toDouble()
            "IF" -> if (num(args[0]) != 0.0) args[1] else args.getOrElse(2) { false }
            "ROUND" -> Math.pow(10.0, num(args[1])).let { Math.round(num(args[0]) * it) / it }
            else -> error("Fungsi belum didukung")
        }
    }
}
