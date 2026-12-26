package com.dokumenku.app

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color as UiColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.ByteArrayOutputStream

val Accent = UiColor(0xFF1E9E54)

/** Daftar file terakhir, disimpan sebagai baris "uri<TAB>nama". */
fun recents(ctx: Context): List<Pair<String, String>> =
    ctx.getSharedPreferences("app", 0).getString("recents", "")!!.lines().filter { '\t' in it }
        .map { it.substringBefore('\t') to it.substringAfter('\t') }

fun addRecent(ctx: Context, uri: Uri) {
    runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    val name = runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: "Dokumen"
    val all = listOf(uri.toString() to name) + recents(ctx).filter { it.first != uri.toString() }
    ctx.getSharedPreferences("app", 0).edit()
        .putString("recents", all.take(20).joinToString("\n") { "${it.first}\t${it.second.replace('\n', ' ')}" }).apply()
}

fun decode(ctx: Context, uri: Uri): Bitmap =
    if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        d.setTargetSampleSize(maxOf(1, maxOf(info.size.width, info.size.height) / 1600))
    } else ctx.contentResolver.openInputStream(uri)!!.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 })!!
    }

fun imagesToPdf(ctx: Context, uris: List<Uri>): ByteArray {
    val pdf = PdfDocument()
    uris.forEachIndexed { i, uri ->
        val img = decode(ctx, uri)
        val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, i + 1).create())
        val k = minOf(555f / img.width, 802f / img.height)
        val w = img.width * k; val h = img.height * k
        page.canvas.drawBitmap(img, null, RectF((595 - w) / 2, (842 - h) / 2, (595 + w) / 2, (842 + h) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        pdf.finishPage(page)
        img.recycle()
    }
    return ByteArrayOutputStream().also { pdf.writeTo(it); pdf.close() }.toByteArray()
}

private val templates = listOf(
    Triple("Surat resmi", "docx", listOf("[Kota], [Tanggal]", "", "Perihal: ", "", "Kepada Yth.", "[Nama penerima]", "", "Dengan hormat,", "", "[Isi surat]", "", "Hormat saya,", "", "", "[Nama]")),
    Triple("Notulen rapat", "docx", listOf("NOTULEN RAPAT", "Tanggal: ", "Peserta: ", "", "Agenda:", "1. ", "", "Keputusan:", "1. ", "", "Tindak lanjut:")),
    Triple("Anggaran bulanan", "xlsx", listOf("Kategori\tJumlah", "Pemasukan\t0", "Makan\t0", "Transportasi\t0", "Tagihan\t0", "Total pengeluaran\t=SUM(B3:B5)"))
)

@Composable
fun Place(icon: ImageVector, title: String, subtitle: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.padding(end = 24.dp).size(32.dp), tint = if (icon == Ic.cloud || icon == Ic.edit) Accent else MaterialTheme.colorScheme.onSurfaceVariant)
        Column {
            Text(title, fontSize = 17.sp)
            if (subtitle != null) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        }
    }
}

@Composable
fun ColumnScope.Home(resume: (() -> Unit)?, pick: () -> Unit, openUri: (String) -> Unit, images: () -> Unit,
                     create: (String, List<String>) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var page by remember { mutableIntStateOf(2) }
    var menu by remember { mutableStateOf(false) }
    Surface(tonalElevation = 3.dp) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                Text("A", color = UiColor.White, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(listOf("Terbaru", "Alat", "Buka")[page], fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("Smart Office by Andrian", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box {
                TextButton(onClick = { menu = true }) { Icon(Ic.plus, "Baru", Modifier.size(30.dp), tint = Accent) }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    (listOf(Triple("Word kosong", "docx", listOf("")), Triple("Excel kosong", "xlsx", listOf(""))) + templates).forEach { t ->
                        DropdownMenuItem(text = { Text(t.first) }, onClick = { menu = false; create(t.second, t.third) })
                    }
                }
            }
        }
    }
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
        when (page) {
            0 -> {
                if (resume != null) Place(Ic.edit, "Lanjutkan draf", "Autosave terakhir", resume)
                val list = recents(ctx)
                if (list.isEmpty()) Text("Belum ada file. Buka dokumen dari tab Buka.", Modifier.padding(20.dp))
                list.forEach { (uri, name) -> Place(if (name.endsWith(".pdf", true)) Ic.image else Ic.edit, name) { openUri(uri) } }
            }
            1 -> Place(Ic.image, "Gambar ke PDF", "Gabungkan foto atau hasil pindaian", images)
            else -> {
                Text("Lokasi", Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Place(Ic.clock, "Terbaru") { page = 0 }
                Place(Ic.phone, "Perangkat ini", "DOCX, XLSX, PDF", pick)
                Place(Ic.cloud, "Telusuri", "Google Drive, kartu SD, dan lainnya", pick)
            }
        }
    }
    NavigationBar {
        listOf(Ic.clock to "Terbaru", Ic.tools to "Alat", Ic.folder to "Buka").forEachIndexed { i, (icon, label) ->
            NavigationBarItem(selected = page == i, onClick = { page = i }, icon = { Icon(icon, label) }, label = { Text(label) },
                colors = NavigationBarItemDefaults.colors(selectedIconColor = Accent, selectedTextColor = Accent, indicatorColor = UiColor.Transparent))
        }
    }
}
