package dev.klaiber.cirrus.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** A field of sample points. The highlighted point and its crosshair share coordinates. */
@Composable
internal fun FieldBand(title: String, chapter: String) {
    var sample by remember { mutableIntStateOf(0) }
    val ink = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.tertiary
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color = ink)
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("FIELDNOTE", style = MaterialTheme.typography.labelMedium, color = ink)
            Spacer(Modifier.weight(1f))
            Text(chapter, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Canvas(Modifier.fillMaxWidth().height(104.dp).clickable(onClickLabel = "Resample field") { sample = (sample + 1) % 8 }) {
            val density = 1.dp.toPx()
            val cols = (size.width / (6f * density)).toInt().coerceIn(24, 120)
            fun position(col: Int, row: Int): Offset {
                val x = col.toFloat() / cols
                val y = row / 12f
                val crest = sin(x * 7.6f - y * 1.65f + sample * 0.7854f) * 0.15f + cos(x * 14f + y * 2f) * 0.055f
                return Offset(size.width * (0.01f + x * 0.98f), size.height * (0.27f + y * 0.46f + crest))
            }
            for (row in 0..12) for (col in 0..cols) {
                val depth = row / 12f
                drawCircle(ink.copy(alpha = 0.22f + depth * 0.65f), density * (0.6f + depth * 0.7f), position(col, row))
            }
            val focus = position(cols * (3 + (sample * 3 + 6) % 7) / 12, 5)
            drawLine(accent, Offset(focus.x, 0f), Offset(focus.x, size.height), density)
            drawCircle(accent, 4f * density, focus)
        }
        Text(title, style = MaterialTheme.typography.displaySmall, color = ink, modifier = Modifier.padding(vertical = 14.dp))
        HorizontalDivider()
    }
}
