package io.github.yangwa85.watertick

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

@Composable
fun WaterBackdrop(modifier: Modifier = Modifier) {
    val background = MaterialTheme.colorScheme.background
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val pale = MaterialTheme.colorScheme.primaryContainer
    val mint = MaterialTheme.colorScheme.secondaryContainer
    val line = MaterialTheme.colorScheme.outlineVariant

    Canvas(modifier = modifier.fillMaxSize()) {
        // 顶到底的极浅水色渐变，给近乎纯白的底色一点纵深
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    background,
                    lerp(background, pale, 0.55f),
                ),
            ),
        )

        drawCircle(
            color = pale.copy(alpha = 0.32f),
            radius = size.width * 0.62f,
            center = Offset(size.width * 1.03f, size.height * 0.04f),
        )
        drawCircle(
            color = mint.copy(alpha = 0.3f),
            radius = size.width * 0.42f,
            center = Offset(size.width * 0.02f, size.height * 0.72f),
        )

        drawArc(
            color = secondary.copy(alpha = 0.1f),
            startAngle = 195f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = Offset(size.width * 0.6f, -size.width * 0.22f),
            size = Size(size.width * 0.7f, size.width * 0.7f),
            style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round),
        )
        drawArc(
            color = line.copy(alpha = 0.7f),
            startAngle = 185f,
            sweepAngle = 120f,
            useCenter = false,
            topLeft = Offset(-size.width * 0.24f, size.height * 0.5f),
            size = Size(size.width * 0.58f, size.width * 0.58f),
            style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}
