package com.dokumenku.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PDFBoxResourceLoader.init(applicationContext)
        setContent {
            val dark = isSystemInDarkTheme()
            val colors = if (Build.VERSION.SDK_INT >= 31) {
                if (dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
            } else if (dark) darkColorScheme() else lightColorScheme()
            MaterialTheme(colors) { App() }
        }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var file by remember { mutableStateOf<ByteArray?>(null) }
    var type by remember { mutableStateOf("") }
    var docx by remember { mutableStateOf<Docx?>(null) }
    var xlsx by remember { mutableStateOf<Xlsx?>(null) }
    var pending by remember { mutableStateOf<ByteArray?>(null) }

    val history = remember { History() }
    var revision by remember { mutableIntStateOf(0) }
    var sheet by remember { mutableIntStateOf(0) }
    var list by remember { mutableStateOf(LazyListState()) }
    val draft = remember { File(ctx.filesDir, "autosave.bin") }

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()
    fun run(block: suspend () -> Unit) {
        scope.launch { try { block() } catch (e: Exception) { toast("Gagal: ${e.message}") } }
    }
    fun load(b: ByteArray) = run {
        val k = withContext(Dispatchers.IO) { kind(b) }
        require(k != "?") { "Format tidak didukung" }
        docx = if (k == "docx") Docx(b) else null
        xlsx = if (k == "xlsx") Xlsx(b) else null
        file = b; type = k; tab = 1
        revision++
    }
    fun openNew(b: ByteArray) {
        history.clear(); sheet = 0; list = LazyListState()
        load(b)
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run { openNew(withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() } }) }
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val data = pending
        if (uri != null && data != null) run {
            withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(data) } }
            toast("Tersimpan")
        }
    }
    fun current() = docx?.save() ?: xlsx?.save() ?: file!!
    fun record(group: String?) = history.record(group) { current() }
    LaunchedEffect(revision) {
        if (revision == 0) return@LaunchedEffect
        delay(1500)
        try {
            val data = current()
            withContext(Dispatchers.IO) {
                val tmp = File.createTempFile("autosave", ".tmp", ctx.filesDir)
                tmp.writeBytes(data)
                if (!tmp.renameTo(draft)) throw java.io.IOException("gagal mengganti draf")
            }
        } catch (e: java.io.IOException) { toast("Autosave gagal: ${e.message}") }
    }
    fun restore(b: ByteArray) {
        if (type == "docx") docx = Docx(b) else xlsx = Xlsx(b)
        file = b
        revision++
    }
    fun export(to: String) = run {
        val src = current()
        pending = withContext(Dispatchers.IO) {
            if (to == type) src else toLines(src).let {
                when (to) { "docx" -> writeDocx(it); "xlsx" -> writeXlsx(it); else -> writePdf(it) }
            }
        }
        create.launch("dokumen.$to")
    }

    Scaffold(bottomBar = {
        NavigationBar {
            listOf("🏠" to "Beranda", "📝" to "Editor", "🔄" to "Konversi").forEachIndexed { i, (icon, label) ->
                NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Text(icon) }, label = { Text(label) })
            }
        }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                tab == 0 -> {
                    Text("DokumenKu", style = MaterialTheme.typography.headlineLarge)
                    if (file != null || draft.exists()) {
                        FilledTonalButton(onClick = {
                            if (file != null) tab = 1 else run { openNew(withContext(Dispatchers.IO) { draft.readBytes() }) }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Lanjutkan dokumen terakhir") }
                    }
                    ElevatedCard(onClick = { open.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                        Text("📂 Buka DOCX, XLSX, atau PDF", Modifier.padding(24.dp))
                    }
                    OutlinedCard(onClick = { openNew(writeDocx(listOf("Judul", ""))) }, modifier = Modifier.fillMaxWidth()) {
                        Text("📄 Dokumen Word baru", Modifier.padding(24.dp))
                    }
                    OutlinedCard(onClick = { openNew(writeXlsx(listOf("Item\tJumlah"))) }, modifier = Modifier.fillMaxWidth()) {
                        Text("📊 Spreadsheet baru", Modifier.padding(24.dp))
                    }
                }
                file == null -> Text("Belum ada dokumen. Buka atau buat dari Beranda.")
                tab == 2 -> {
                    Text("Ekspor sebagai", style = MaterialTheme.typography.titleLarge)
                    listOf("docx", "xlsx", "pdf").forEach { t ->
                        Button(onClick = { export(t) }, modifier = Modifier.fillMaxWidth()) { Text(t.uppercase()) }
                    }
                    Text("Konversi antar-format hanya membawa teks. Gaya, gambar, dan tata letak tidak ikut.")
                }
                else -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { export(type) }) { Text("Simpan") }
                        if (type != "pdf") {
                            OutlinedButton(onClick = { restore(history.undo(current())) }, enabled = history.canUndo) { Text("Undo") }
                            OutlinedButton(onClick = { restore(history.redo(current())) }, enabled = history.canRedo) { Text("Redo") }
                        }
                    }
                    key(file) {
                        docx?.let { DocxEditor(it, list, ::record) { revision++ } }
                        xlsx?.let { XlsxEditor(it, sheet, { n -> sheet = n }, ::record) { revision++ } }
                        if (type == "pdf") PdfViewer(file!!)
                    }
                }
            }
        }
    }
}

@Composable
fun DocxEditor(d: Docx, list: LazyListState, record: (String?) -> Unit, changed: () -> Unit) {
    var version by remember { mutableIntStateOf(0) }
    var sel by remember { mutableIntStateOf(0) }
    var find by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf("") }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf("B" to "b", "I" to "i", "U" to "u", "S" to "strike").forEach { (label, tag) ->
            FilledTonalButton(onClick = { record(null); d.toggle(sel, tag); changed() }) { Text(label) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(find, { find = it }, Modifier.weight(1f), label = { Text("Cari") }, singleLine = true)
        OutlinedTextField(replace, { replace = it }, Modifier.weight(1f), label = { Text("Ganti") }, singleLine = true)
        TextButton(onClick = {
            if (find.isNotEmpty() && d.paragraphs.indices.any { find in d.text(it) }) {
                record(null)
                d.paragraphs.indices.forEach { i ->
                if (find in d.text(i)) d.setText(i, d.text(i).replace(find, replace))
            }
                version++
                changed()
            }
        }) { Text("OK") }
    }
    LazyColumn(state = list) {
        items(d.paragraphs.size) { i ->
            var text by remember(version) { mutableStateOf(d.text(i)) }
            OutlinedTextField(text, {
                if (it != text) { record("p$i"); d.setText(i, it); changed() }
                text = it; sel = i
            }, Modifier.fillMaxWidth(),
                label = { Text(if (sel == i) "Paragraf ${i + 1} (dipilih)" else "Paragraf ${i + 1}") })
            TextButton(onClick = { sel = i }) { Text("Pilih untuk diformat") }
        }
    }
}

@Composable
fun XlsxEditor(x: Xlsx, sheet: Int, onSheet: (Int) -> Unit, record: (String?) -> Unit, changed: () -> Unit) {
    var version by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<String?>(null) }
    val cells = remember(sheet, version) { x.cells(sheet) }
    val rows = (cells.keys.maxOfOrNull { rowIndex(it) } ?: 0) + 5
    val cols = (cells.keys.maxOfOrNull { colIndex(it) } ?: 0) + 2
    val side = rememberScrollState()
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        x.sheets.indices.forEach { i -> FilterChip(sheet == i, { onSheet(i) }, { Text("Sheet ${i + 1}") }) }
    }
    @Composable
    fun line(r: Int) = Row(Modifier.horizontalScroll(side)) {
        for (c in 0..cols) {
            val ref = "${colName(c)}$r"
            val label = if (r == 0) colName(c) else if (c == 0) "$r" else evaluate(cells[ref] ?: "", cells)
            Text(label, Modifier.width(if (c == 0) 40.dp else 100.dp).height(40.dp)
                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                .clickable(enabled = r > 0 && c > 0) { editing = ref }.padding(8.dp),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    line(0)
    LazyColumn { items(rows) { line(it + 1) } }
    editing?.let { ref ->
        var value by remember(ref) { mutableStateOf(cells[ref] ?: "") }
        AlertDialog(onDismissRequest = { editing = null },
            title = { Text(ref) },
            text = { OutlinedTextField(value, { value = it }) },
            confirmButton = { TextButton(onClick = { if (value != (cells[ref] ?: "")) { record(null); x.set(sheet, ref, value); changed() }
                version++; editing = null }) { Text("Simpan sel") } })
    }
}

@Composable
fun PdfViewer(bytes: ByteArray) {
    val ctx = LocalContext.current
    var zoom by remember { mutableFloatStateOf(1f) }
    val pdf = remember(bytes) {
        runCatching {
            val f = File(ctx.cacheDir, "view.pdf").apply { writeBytes(bytes) }
            PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY))
        }.getOrNull()
    }
    DisposableEffect(pdf) { onDispose { pdf?.close() } }
    if (pdf == null) { Text("PDF tidak bisa dibuka (rusak atau berpassword)."); return }
    Row {
        TextButton(onClick = { zoom = (zoom - 0.25f).coerceAtLeast(1f) }) { Text("Perkecil") }
        TextButton(onClick = { zoom = (zoom + 0.25f).coerceAtMost(3f) }) { Text("Perbesar") }
    }
    BoxWithConstraints {
        val width = maxWidth * zoom
        LazyColumn(Modifier.horizontalScroll(rememberScrollState()).width(width)) {
            items(pdf.pageCount) { i ->
                val image = remember(i) {
                    pdf.openPage(i).use { p ->
                        Bitmap.createBitmap(1200, 1200 * p.height / p.width, Bitmap.Config.ARGB_8888).also {
                            it.eraseColor(Color.WHITE)
                            p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }.asImageBitmap()
                    }
                }
                Image(image, "Halaman ${i + 1}", Modifier.width(width).padding(bottom = 8.dp), contentScale = ContentScale.FillWidth)
            }
        }
    }
}
