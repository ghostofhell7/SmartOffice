package com.dokumenku.app

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.util.Matrix

fun watermark(d: PDDocument, pages: Set<Int>, text: String) = pages.forEach { i ->
    val page = d.getPage(i)
    val box = page.cropBox
    PDPageContentStream(d, page, PDPageContentStream.AppendMode.APPEND, true, true).use { c ->
        c.beginText()
        c.setFont(PDType1Font.HELVETICA_BOLD, 48f)
        c.setNonStrokingColor(190, 190, 190)
        c.setTextMatrix(Matrix.getRotateInstance(Math.PI / 4, box.lowerLeftX + box.width * 0.2f, box.lowerLeftY + box.height * 0.3f))
        c.showText(text)
        c.endText()
    }
}

fun stamp(d: PDDocument, pages: Set<Int>, signature: Bitmap) {
    val image = LosslessFactory.createFromImage(d, signature)
    pages.forEach { i ->
        val page = d.getPage(i)
        val box = page.cropBox
        val w = 150f
        PDPageContentStream(d, page, PDPageContentStream.AppendMode.APPEND, true, true).use { c ->
            c.drawImage(image, box.upperRightX - w - 36, box.lowerLeftY + 48, w, w * signature.height / signature.width)
        }
    }
}

@Composable
fun SignDialog(close: () -> Unit, done: (Bitmap) -> Unit) {
    val strokes = remember { mutableStateListOf<Pair<Offset, Offset>>() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    AlertDialog(onDismissRequest = close, title = { Text("Gambar tanda tangan") },
        text = {
            Canvas(Modifier.fillMaxWidth().height(160.dp).background(Color.White).border(1.dp, Color.Gray)
                .onSizeChanged { size = it }
                .pointerInput(Unit) {
                    detectDragGestures { change, drag -> change.consume(); strokes.add(change.position - drag to change.position) }
                }) {
                strokes.forEach { drawLine(Color.Black, it.first, it.second, 6f) }
            }
        },
        confirmButton = {
            TextButton(enabled = strokes.isNotEmpty(), onClick = {
                val bitmap = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bitmap)
                val paint = android.graphics.Paint().apply { color = android.graphics.Color.BLACK; strokeWidth = 6f; isAntiAlias = true }
                strokes.forEach { canvas.drawLine(it.first.x, it.first.y, it.second.x, it.second.y, paint) }
                done(bitmap)
            }) { Text("Tempel") }
        },
        dismissButton = { TextButton(onClick = { strokes.clear() }) { Text("Ulangi") } })
}
