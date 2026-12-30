package dev.klaiber.cirrus.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

val Pill = RoundedCornerShape(6.dp)
val ContainerShape = RoundedCornerShape(6.dp)
val LargeContainerShape = RoundedCornerShape(10.dp)
internal val CirrusShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(4.dp),
    medium = ContainerShape,
    large = LargeContainerShape,
    extraLarge = RoundedCornerShape(12.dp),
)
