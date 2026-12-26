package com.dokumenku.app

import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
        enableEdgeToEdge()
        PDFBoxResourceLoader.init(applicationContext)
        setContent {
            val dark = isSystemInDarkTheme()
            val colors = if (dark) darkColorScheme(primary = Accent, background = Color.Black, surface = Color.Black,
                surfaceContainer = Color(0xFF161616), secondaryContainer = Color(0xFF1F3D2B))
            else lightColorScheme(primary = Accent, surface = Color.White, background = Color.White,
                surfaceContainer = Color(0xFFF4F4F4), secondaryContainer = Color(0xFFD7F0E1))
            MaterialTheme(colors) { Surface(Modifier.fillMaxSize()) { App() } }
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
        if (uri != null) run { addRecent(ctx, uri); openNew(withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() } }) }
    }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) run { openNew(withContext(Dispatchers.IO) { imagesToPdf(ctx, uris) }) }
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
        if (type == "docx") docx = Docx(b) else if (type == "xlsx") xlsx = Xlsx(b)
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

    BackHandler(enabled = tab == 1) { tab = 0 }
    if (tab == 1 && file != null) {
        val accent = when (type) { "docx" -> Color(0xFF2B579A); "xlsx" -> Color(0xFF2E7D4F); else -> Color(0xFF3A3A3C) }
        var menu by remember { mutableStateOf("Beranda") }
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().background(accent).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn("←", color = Color.White) { tab = 0 }
                Text("Dokumen.$type", Modifier.weight(1f), color = Color.White)
                Btn("Simpan", color = Color.White) { export(type) }
            }
            Row(Modifier.fillMaxWidth().background(accent)) {
                listOf("File", "Beranda").forEach { m ->
                    Btn(m, color = if (menu == m) accent else Color.White,
                        modifier = if (menu == m) Modifier.background(MaterialTheme.colorScheme.surface) else Modifier) { menu = m }
                }
            }
            val history2: @Composable () -> Unit = {
                Btn("↶", enabled = history.canUndo) { restore(history.undo(current())) }
                Btn("↷", enabled = history.canRedo) { restore(history.redo(current())) }
            }
            if (menu == "File") Tools {
                listOf("docx", "xlsx", "pdf").forEach { t -> Btn("Ekspor ${t.uppercase()}") { export(t) } }
                Text("Antar-format hanya teks", Modifier.padding(8.dp))
            }
            key(file) {
                val tools = menu == "Beranda"
                docx?.let { DocxEditor(it, list, tools, history2, ::record) { revision++ } }
                xlsx?.let { XlsxEditor(it, sheet, { n -> sheet = n }, tools, history2, ::record, { revision++ }) { new -> record(null); restore(new) } }
                if (type == "pdf") PdfOrganizer(file!!, tools, history2) { new -> record(null); restore(new) }
            }
        }
    } else {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            val resume: (() -> Unit)? = if (file != null) ({ tab = 1 }) else if (draft.exists()) ({
                run { openNew(withContext(Dispatchers.IO) { draft.readBytes() }) }
            }) else null
            Home(resume, { open.launch(arrayOf("*/*")) }, { uri ->
                run {
                    openNew(withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(Uri.parse(uri))!!.use { it.readBytes() } })
                }
            }, { photos.launch(arrayOf("image/*")) }) { kind, lines ->
                openNew(if (kind == "docx") writeDocx(lines) else writeXlsx(lines))
            }
        }
    }
}

@Composable
fun PdfViewer(bytes: ByteArray) {
    val ctx = LocalContext.current
    var zoom by remember { mutableFloatStateOf(1f) }
    val pdf = remember(bytes) {
        runCatching {
            val f = File.createTempFile("view", ".pdf", ctx.cacheDir).apply { writeBytes(bytes) }
            PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)).also { f.delete() }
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
                            it.eraseColor(AColor.WHITE)
                            p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }.asImageBitmap()
                    }
                }
                Image(image, "Halaman ${i + 1}", Modifier.width(width).padding(bottom = 8.dp), contentScale = ContentScale.FillWidth)
            }
        }
    }
}
