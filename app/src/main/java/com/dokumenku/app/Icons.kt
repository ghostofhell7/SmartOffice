package com.dokumenku.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private fun icon(path: String) = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
    .addPath(PathParser().parsePathString(path).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()

object Ic {
    val clock = icon("M12 3a9 9 0 1 0 0.01 0z M12 7v5h4")
    val phone = icon("M8 2h8a1 1 0 0 1 1 1v18a1 1 0 0 1 -1 1h-8a1 1 0 0 1 -1 -1v-18a1 1 0 0 1 1 -1z M11 19h2")
    val cloud = icon("M7 18a4 4 0 0 1 0 -8a5 5 0 0 1 9.5 -1a4.5 4.5 0 0 1 0.5 9z")
    val folder = icon("M3 6a1 1 0 0 1 1 -1h5l2 2h9a1 1 0 0 1 1 1v10a1 1 0 0 1 -1 1h-16a1 1 0 0 1 -1 -1z")
    val tools = icon("M4 4h6v6h-6z M14 4h6v6h-6z M4 14h6v6h-6z M14 14h6v6h-6z")
    val plus = icon("M12 4v16 M4 12h16")
    val image = icon("M4 5h16v14h-16z M4 17l5 -5l4 4l3 -3l4 4 M15 9h0.01")
    val edit = icon("M4 20l1 -4l11 -11l3 3l-11 11z")
}
