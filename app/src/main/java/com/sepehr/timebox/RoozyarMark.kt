package com.sepehr.timebox

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The warm sun color from the app icon. Use sparingly, next to the indigo and teal palette. */
val RoozyarSun = Color(0xFFFFCF5C)

/** The app icon drawn in code: a sun rising over three time blocks. Same geometry as the launcher icon (108 unit grid). */
@Composable
fun RoozyarMark(modifier: Modifier = Modifier, size: Dp = 44.dp) {
    Canvas(modifier.size(size)) {
        val u = this.size.minDimension / 108f
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(Color(0xFF5373DB), Color(0xFF2E48A6))),
            cornerRadius = CornerRadius(28f * u, 28f * u)
        )
        drawArc(
            color = RoozyarSun,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(36f * u, 29f * u),
            size = Size(36f * u, 36f * u)
        )
        val radius = CornerRadius(3.5f * u, 3.5f * u)
        drawRoundRect(Color.White, Offset(31f * u, 51f * u), Size(46f * u, 7f * u), radius)
        drawRoundRect(Color(0xFFC9D5F7), Offset(31f * u, 62f * u), Size(27f * u, 7f * u), radius)
        drawRoundRect(Color(0xFF5FD0BE), Offset(50f * u, 73f * u), Size(27f * u, 7f * u), radius)
    }
}
