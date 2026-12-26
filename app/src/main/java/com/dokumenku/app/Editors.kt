package com.dokumenku.app

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.ByteArrayOutputStream
import java.io.File

@Composable
fun Btn(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, on: Boolean = false,
        color: Color = Color.Unspecified, onClick: () -> Unit) {
    TextButton(onClick, if (on) modifier.background(MaterialTheme.colorScheme.secondaryContainer) else modifier,
        enabled = enabled, contentPadding = PaddingValues(horizontal = 12.dp)) {
        Text(label, color = if (color == Color.Unspecified) Color.Unspecified else color)
    }
}

@Composable
fun Pick(label: String, options: List<Pair<String, String>>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Btn("$label ▾") { open = true }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            options.forEach { (name, v) -> DropdownMenuItem(text = { Text(name) }, onClick = { open = false; onPick(v) }) }
        }
    }
}

private val colors = listOf("Hitam" to "000000", "Merah" to "C00000", "Biru" to "0070C0", "Hijau" to "00B050", "Oranye" to "ED7D31", "Putih" to "FFFFFF")
fun hex(v: String?) = v?.toLongOrNull(16)?.let { Color(0xFF000000 or it) }

@Composable
fun Tools(content: @Composable () -> Unit) {
    Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) { content() }
    }
}

@Composable
fun ColumnScope.DocxEditor(d: Docx, list: LazyListState, tools: Boolean, history: @Composable () -> Unit,
                           record: (String?) -> Unit, changed: () -> Unit) {
    var version by remember { mutableIntStateOf(0) }
    var sel by remember { mutableIntStateOf(0) }
    var focus by remember { mutableIntStateOf(-1) }
    var finding by remember { mutableStateOf(false) }
    var find by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf("") }
    var zoom by remember { mutableFloatStateOf(1f) }
    fun edit(action: () -> Unit) { record(null); action(); version++; changed() }
    val ctx = LocalContext.current
    val picture = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            val image = decode(ctx, uri)
            edit { d.insertImage(sel, image) }
        } catch (e: Exception) { Toast.makeText(ctx, "Gagal: ${e.message}", Toast.LENGTH_LONG).show() }
    }

    if (tools) Tools {
        history()
        version.let { _ ->
            listOf("B" to "b", "I" to "i", "U" to "u", "S" to "strike").forEach { (label, tag) ->
                Btn(label, on = d.paragraphs.isNotEmpty() && d.has(sel, tag)) { edit { d.toggle(sel, tag) } }
            }
            listOf("Kiri" to "left", "Tengah" to "center", "Kanan" to "right", "Rata" to "both").forEach { (label, a) ->
                Btn(label, on = d.paragraphs.isNotEmpty() && d.alignment(sel) == a) { edit { d.align(sel, a) } }
            }
        }
        if (d.paragraphs.isNotEmpty()) {
            Pick("Ukuran", listOf("9", "10", "11", "12", "14", "16", "18", "24", "32", "48").map { it to it }) { v ->
                edit { d.runProp(sel, "sz", mapOf("val" to "${v.toInt() * 2}")) }
            }
            Pick("Font", listOf("Calibri", "Arial", "Times New Roman", "Courier New").map { it to it }) { v ->
                edit { d.runProp(sel, "rFonts", mapOf("ascii" to v, "hAnsi" to v, "cs" to v)) }
            }
            Pick("Warna", colors) { v -> edit { d.runProp(sel, "color", mapOf("val" to v)) } }
            Pick("Stabilo", listOf("Kuning" to "yellow", "Hijau" to "green", "Biru muda" to "cyan", "Tanpa" to "")) { v ->
                edit { d.runProp(sel, "highlight", if (v.isEmpty()) null else mapOf("val" to v)) }
            }
            Pick("Gaya", listOf("Judul 1" to "32", "Judul 2" to "26", "Normal" to "")) { v ->
                edit {
                    d.runProp(sel, "b", if (v.isEmpty()) null else emptyMap())
                    d.runProp(sel, "sz", if (v.isEmpty()) null else mapOf("val" to v))
                }
            }
            Btn("• Poin", on = d.listId(sel) == "901") { edit { d.toggleList(sel, true) } }
            Btn("1. Nomor", on = d.listId(sel) == "902") { edit { d.toggleList(sel, false) } }
            Btn("⇤") { edit { d.indent(sel, -1) } }
            Btn("⇥") { edit { d.indent(sel, 1) } }
        }
        if (d.paragraphs.isNotEmpty()) {
            Pick("x²", listOf("Superskrip" to "superscript", "Subskrip" to "subscript", "Normal" to "")) { v ->
                edit { d.runProp(sel, "vertAlign", if (v.isEmpty()) null else mapOf("val" to v)) }
            }
            Pick("Spasi", listOf("1.0", "1.15", "1.5", "2.0").map { it to it }) { v -> edit { d.lineSpacing(sel, v.toFloat()) } }
            Btn("Halaman baru") { edit { d.insertXml(sel, "<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>") } }
            Btn("Gandakan") { edit { d.duplicate(sel) } }
            Btn("Hapus ¶") {
                try { edit { d.delete(sel); sel = minOf(sel, d.paragraphs.size - 1) } }
                catch (e: IllegalArgumentException) { Toast.makeText(ctx, e.message, Toast.LENGTH_LONG).show() }
            }
        }
        Btn("▦ Tabel", enabled = d.paragraphs.isNotEmpty()) { edit { d.insertTable(sel) } }
        Btn("🖼 Gambar", enabled = d.paragraphs.isNotEmpty()) { picture.launch(arrayOf("image/*")) }
        Btn("🔍", on = finding) { finding = !finding }
    }
    if (finding) Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(find, { find = it }, Modifier.weight(1f), label = { Text("Cari") }, singleLine = true)
        OutlinedTextField(replace, { replace = it }, Modifier.weight(1f), label = { Text("Ganti") }, singleLine = true)
        Btn("Ganti semua", enabled = find.isNotEmpty()) {
            edit { d.paragraphs.indices.forEach { if (find in d.text(it)) d.setText(it, d.text(it).replace(find, replace)) } }
        }
    }
    LazyColumn(Modifier.weight(1f).fillMaxWidth().background(Color(0xFFE9E8E6)).padding(horizontal = 12.dp), state = list) {
        item { Spacer(Modifier.height(12.dp).fillMaxWidth()) }
        items(version.let { d.paragraphs.size }) { i ->
            var text by remember(version) { mutableStateOf(d.text(i)) }
            val requester = remember { FocusRequester() }
            val style = remember(version) {
                TextStyle(
                    color = hex(d.runValue(i, "color")) ?: Color.Black,
                    fontFamily = d.runValue(i, "rFonts", "ascii").let { if (it == "Times New Roman") FontFamily.Serif else if (it == "Courier New") FontFamily.Monospace else FontFamily.SansSerif },
                    background = when (d.runValue(i, "highlight")) { "yellow" -> Color.Yellow; "green" -> Color.Green; "cyan" -> Color.Cyan; else -> Color.Unspecified },
                    fontWeight = if (d.has(i, "b")) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (d.has(i, "i")) FontStyle.Italic else FontStyle.Normal,
                    textDecoration = TextDecoration.combine(listOfNotNull(
                        if (d.has(i, "u")) TextDecoration.Underline else null,
                        if (d.has(i, "strike")) TextDecoration.LineThrough else null)),
                    textAlign = when (d.alignment(i)) { "center" -> TextAlign.Center; "right", "end" -> TextAlign.End; "both" -> TextAlign.Justify; else -> TextAlign.Start })
            }
            if (d.paragraphs[i].getElementsByTagNameNS(W, "drawing").length > 0)
                Text("🖼 Gambar", Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 24.dp), color = Color.Gray)
            BasicTextField(text, { new ->
                if (new != text) {
                    record("p$i")
                    if ('\n' in new) {
                        d.setText(i, new.substringBefore('\n'))
                        d.insertAfter(i, new.substringAfter('\n').replace("\n", " "))
                        sel = i + 1; focus = i + 1; version++
                    } else d.setText(i, new)
                    changed()
                }
                text = new.substringBefore('\n')
            }, Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 24.dp, vertical = 4.dp)
                .focusRequester(requester).onFocusChanged { if (it.isFocused) sel = i },
                textStyle = style.copy(fontSize = ((d.runValue(i, "sz")?.toFloatOrNull()?.div(2) ?: 11f) * 1.35f * zoom).sp),
                decorationBox = { field ->
                    Row {
                        d.listId(i)?.let { Text(if (it == "902") "№  " else "•  ", color = Color.Black) }
                        field()
                    }
                })
            LaunchedEffect(focus, version) { if (focus == i) { requester.requestFocus(); focus = -1 } }
        }
        item { Spacer(Modifier.fillMaxWidth().height(200.dp).background(Color.White)) }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val words = remember(version, sel) { d.paragraphs.indices.sumOf { d.text(it).split(Regex("\\s+")).count { w -> w.isNotEmpty() } } }
        Text("$words kata", Modifier.weight(1f).padding(start = 12.dp))
        Btn("−") { zoom = (zoom - 0.25f).coerceAtLeast(0.75f) }
        Text("${(zoom * 100).toInt()}%")
        Btn("+") { zoom = (zoom + 0.25f).coerceAtMost(2f) }
    }
}

@Composable
fun ColumnScope.XlsxEditor(x: Xlsx, sheet: Int, onSheet: (Int) -> Unit, tools: Boolean, history: @Composable () -> Unit,
                           record: (String?) -> Unit, changed: () -> Unit, replace: (ByteArray) -> Unit) {
    var version by remember { mutableIntStateOf(0) }
    var selected by remember(sheet) { mutableStateOf("A1") }
    var zoom by remember { mutableFloatStateOf(1f) }
    val cells = remember(sheet, version) { x.cells(sheet) }
    val looks = remember(sheet, version) { x.looks(sheet) }
    var value by remember(selected, version) { mutableStateOf(cells[selected] ?: "") }
    val rows = (cells.keys.maxOfOrNull { rowIndex(it) } ?: 0) + 30
    val cols = maxOf((cells.keys.maxOfOrNull { colIndex(it) } ?: 0) + 2, 8)
    val side = rememberScrollState()
    val green = Color(0xFF2E7D4F)
    fun put(v: String) {
        if (v != (cells[selected] ?: "")) { record(null); x.set(sheet, selected, v); version++; changed() }
    }
    val widths = remember(sheet, version) { x.widths(sheet) }
    var frozen by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    fun modify(action: () -> Unit) {
        record(null)
        try { action(); version++; changed() }
        catch (e: Exception) { Toast.makeText(ctx, e.message, Toast.LENGTH_LONG).show() }
    }
    if (tools) Tools {
        history()
        Btn("B") { modify { x.style(sheet, selected, "b") } }
        Btn("I") { modify { x.style(sheet, selected, "i") } }
        Pick("Warna", colors) { v -> modify { x.style(sheet, selected, "color", v) } }
        Pick("Isi", listOf("Kuning" to "FFF2CC", "Hijau" to "C6EFCE", "Biru" to "DDEBF7", "Merah" to "FFC7CE", "Putih" to "FFFFFF")) { v -> modify { x.style(sheet, selected, "fill", v) } }
        Pick("Rata", listOf("Kiri" to "left", "Tengah" to "center", "Kanan" to "right")) { v -> modify { x.style(sheet, selected, "align", v) } }
        Pick("Format", listOf("Umum" to "0", "Rupiah" to "170", "Ribuan" to "4", "Persen" to "10")) { v -> modify { x.style(sheet, selected, "format", v) } }
        Pick("fx Rumus", listOf("SUM", "AVERAGE", "MIN", "MAX", "COUNT", "IF", "ROUND").map { it to it }) { v -> value = "=$v(" }
        Btn("▣ Border") { modify { x.style(sheet, selected, "border") } }
        Btn("↔ Lebar +") { modify { x.widen(sheet, colIndex(selected), 4) } }
        Btn("↔ Lebar −") { modify { x.widen(sheet, colIndex(selected), -4) } }
        Btn("+ Sheet") {
            try { replace(x.addSheet()) }
            catch (e: Exception) { Toast.makeText(ctx, e.message, Toast.LENGTH_LONG).show() }
        }
        Btn("+ Baris") { modify { x.shiftRows(sheet, rowIndex(selected), 1) } }
        Btn("− Baris") { modify { x.shiftRows(sheet, rowIndex(selected), -1) } }
        Btn("Urut A→Z") { modify { x.sortRows(sheet, colIndex(selected), true) } }
        Btn("Urut Z→A") { modify { x.sortRows(sheet, colIndex(selected), false) } }
        Btn("Bekukan judul", on = frozen) { frozen = !frozen }
        Btn("Σ Jumlah") {
            val col = selected.takeWhile { it.isLetter() }
            var top = rowIndex(selected) - 1
            while (top > 0 && evaluate(cells["$col$top"] ?: "", cells).toDoubleOrNull() != null) top--
            if (top < rowIndex(selected) - 1) put("=SUM($col${top + 1}:$col${rowIndex(selected) - 1})")
        }
        Btn("Hapus isi") { put("") }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(selected, Modifier.width(52.dp).padding(start = 8.dp))
        Text("fx", Modifier.padding(end = 8.dp))
        BasicTextField(value, { value = it }, Modifier.weight(1f), singleLine = true,
            textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp))
        Btn("✓") { put(value) }
    }
    @Composable
    fun line(r: Int) = Row(Modifier.horizontalScroll(side)) {
        for (c in 0..cols) {
            val ref = "${colName(c)}$r"
            val header = r == 0 || c == 0
            val active = if (r == 0) colName(c) == selected.takeWhile { it.isLetter() }
                else if (c == 0) r == rowIndex(selected) else ref == selected
            val look = looks[ref] ?: Look()
            Text(if (r == 0) colName(c) else if (c == 0) "$r" else display(evaluate(cells[ref] ?: "", cells), look.format),
                Modifier.width(((if (c == 0) 40f else (widths[c]?.times(7f) ?: 88f)) * zoom).dp).height((32 * zoom).dp)
                    .background(if (!header) hex(look.fill) ?: Color.White else if (active) Color(0xFFBDBDBD) else Color(0xFFF1F1F1))
                    .border(if (active && !header) 2.dp else if (look.border) 1.dp else 0.5.dp,
                        if (active && !header) green else if (look.border) Color.Black else Color(0xFFD0D0D0))
                    .clickable(enabled = !header) { selected = ref }.padding(4.dp),
                color = hex(look.color) ?: Color.Black, fontSize = (13 * zoom).sp,
                fontWeight = if (look.bold) FontWeight.Bold else null, fontStyle = if (look.italic) FontStyle.Italic else null,
                textAlign = when (look.align) { "center" -> TextAlign.Center; "right" -> TextAlign.End; else -> TextAlign.Start }, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    line(0)
    if (frozen) line(1)
    LazyColumn(Modifier.weight(1f)) { items(if (frozen) rows - 1 else rows) { line(it + if (frozen) 2 else 1) } }
    Tools {
        x.sheets.indices.forEach { Btn("Sheet${it + 1}", on = sheet == it) { onSheet(it) } }
        Btn("−") { zoom = (zoom - 0.25f).coerceAtLeast(0.75f) }
        Text("${(zoom * 100).toInt()}%")
        Btn("+") { zoom = (zoom + 0.25f).coerceAtMost(2f) }
    }
}

private fun change(bytes: ByteArray, action: (PDDocument) -> Unit): ByteArray =
    PDDocument.load(bytes).use { doc -> action(doc); ByteArrayOutputStream().also { doc.save(it) }.toByteArray() }

@Composable
fun ColumnScope.PdfOrganizer(bytes: ByteArray, tools: Boolean, history: @Composable () -> Unit, update: (ByteArray) -> Unit) {
    val ctx = LocalContext.current
    var reading by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<Int>()) }
    var signing by remember { mutableStateOf(false) }
    var marking by remember { mutableStateOf(false) }
    var mark by remember { mutableStateOf("RAHASIA") }
    var locking by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    val pdf = remember {
        runCatching {
            val f = File.createTempFile("thumb", ".pdf", ctx.cacheDir).apply { writeBytes(bytes) }
            PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)).also { f.delete() }
        }.getOrNull()
    }
    DisposableEffect(Unit) { onDispose { pdf?.close() } }
    if (pdf == null) { Text("PDF tidak bisa dibuka (rusak atau berpassword)."); return }
    fun safe(action: () -> Unit) {
        try { action() } catch (e: Exception) { Toast.makeText(ctx, "Gagal: ${e.message}", Toast.LENGTH_LONG).show() }
    }
    val extract = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) safe {
            val part = change(bytes) { d -> for (i in d.numberOfPages - 1 downTo 0) if (i !in selected) d.removePage(i) }
            ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(part) }
        }
    }
    val merge = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) safe {
            PDDocument.load(ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }).use { other ->
                update(change(bytes) { PDFMergerUtility().appendDocument(it, other) })
            }
        }
    }
    fun move(step: Int) = safe {
        val from = selected.single()
        val to = from + step
        if (to in 0 until pdf.pageCount) update(change(bytes) { d ->
            val page = d.getPage(from)
            val target = d.getPage(to)
            d.pages.remove(page)
            if (step < 0) d.pages.insertBefore(page, target) else d.pages.insertAfter(page, target)
        })
    }
    if (signing) SignDialog({ signing = false }) { bitmap ->
        signing = false
        safe { update(change(bytes) { stamp(it, selected, bitmap) }) }
    }
    if (marking) AlertDialog(onDismissRequest = { marking = false }, title = { Text("Watermark") },
        text = { OutlinedTextField(mark, { mark = it.take(30) }, singleLine = true) },
        confirmButton = { TextButton(onClick = {
            marking = false
            safe { update(change(bytes) { watermark(it, selected, mark) }) }
        }) { Text("Terapkan") } })
    val locked = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null && password.isNotEmpty()) safe {
            val data = lockPdf(bytes, password)
            ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(data) }
            password = ""
        }
    }
    if (locking) AlertDialog(onDismissRequest = { locking = false }, title = { Text("Kata sandi PDF") },
        text = { OutlinedTextField(password, { password = it }, singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation()) },
        confirmButton = { TextButton(enabled = password.length in 4..32, onClick = {
            locking = false
            locked.launch("terkunci.pdf")
        }) { Text("Simpan salinan") } })
    if (tools) Tools {
        history()
        Btn("🔒 Kunci") { locking = true }
        Btn("✍ Tanda tangan", enabled = selected.isNotEmpty()) { signing = true }
        Btn("Watermark", enabled = selected.isNotEmpty()) { marking = true }
        Btn(if (reading) "Halaman" else "Baca") { reading = !reading }
        Btn("Pilih semua") { selected = (0 until pdf.pageCount).toSet() }
        Btn("Sisipkan PDF") { merge.launch(arrayOf("application/pdf")) }
        Btn("Putar", enabled = selected.isNotEmpty()) {
            safe { update(change(bytes) { d -> selected.forEach { d.getPage(it).rotation = (d.getPage(it).rotation + 90) % 360 } }) }
        }
        Btn("Ekstrak", enabled = selected.isNotEmpty()) { extract.launch("halaman.pdf") }
        Btn("◀ Geser", enabled = selected.size == 1) { move(-1) }
        Btn("Geser ▶", enabled = selected.size == 1) { move(1) }
        Btn("🗑 Hapus", enabled = selected.isNotEmpty() && selected.size < pdf.pageCount) {
            safe { update(change(bytes) { d -> selected.sortedDescending().forEach { d.removePage(it) } }) }
        }
    }
    if (reading) Box(Modifier.weight(1f)) { Column { PdfViewer(bytes) } }
    else LazyVerticalGrid(GridCells.Adaptive(140.dp), Modifier.weight(1f).fillMaxWidth().background(Color(0xFF2C2C2E)),
        contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(pdf.pageCount) { i ->
            val image = remember {
                pdf.openPage(i).use { p ->
                    Bitmap.createBitmap(300, maxOf(1, 300 * p.height / p.width), Bitmap.Config.ARGB_8888).also {
                        it.eraseColor(android.graphics.Color.WHITE)
                        p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }.asImageBitmap()
                }
            }
            Column(Modifier.clickable { selected = if (i in selected) selected - i else selected + i }, horizontalAlignment = Alignment.CenterHorizontally) {
                Image(image, "Halaman ${i + 1}", Modifier.fillMaxWidth()
                    .border(if (i in selected) 4.dp else 0.dp, if (i in selected) Color(0xFFB388FF) else Color.Transparent),
                    contentScale = ContentScale.FillWidth)
                Text("${i + 1}", color = Color.White)
            }
        }
    }
}
