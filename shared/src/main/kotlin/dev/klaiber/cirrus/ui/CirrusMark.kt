package dev.klaiber.cirrus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

// Keep the two contours separate so the gap survives a monochrome tint. The launcher
// resources, desktop bundles and banner use these same paths via docs/artwork/icons.cjs.
private const val CLOUD = "M2 40 C2 31.7 9 24.7 18.2 25.7 C20.4 17.5 27.8 12 36 12 C46.2 12 54.2 19.9 54.6 30 C57.5 30.8 60 32.6 62 35 C39 28 24.5 51.8 6.7 45.4 C3.5 44.3 2 42.8 2 40 Z"
private const val HORIZON = "M3.3 48.8 C24.3 55.5 40.1 32.4 62 37.9 C44.4 38.6 39.9 52.3 18.8 52.3 C12.8 52.3 7 51 3.3 48.8 Z"
private val Sky = Color(0xFF091D35)
private val Snow = Color(0xFFFFFBF6)
private val Sunset = Color(0xFFFF915D)

internal val CirrusMark by lazy {
    ImageVector.Builder("Cirrus", 24.dp, 24.dp, 64f, 64f).apply {
        addPath(PathParser().parsePathString(CLOUD).toNodes(), fill = SolidColor(Snow))
        addPath(PathParser().parsePathString(HORIZON).toNodes(), fill = SolidColor(Sunset))
    }.build()
}

@Composable
internal fun CirrusBadge() {
    Box(
        modifier = Modifier.size(72.dp).background(Sky, RoundedCornerShape(18.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(CirrusMark, contentDescription = null, modifier = Modifier.size(54.dp), tint = Color.Unspecified)
    }
}
