package com.vishva.scanner

import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random

// Vishvamitra built Trishanku a second heaven: the app lives in that night sky.
val Night = Color(0xFF0B1026)
val NightRaised = Color(0xFF161C3D)
val Line = Color(0xFF2A3160)
val Gold = Color(0xFFE8B04B)
val Starlight = Color(0xFFE8E9F3)
val Dusk = Color(0xFFA3A9CC)

private val scheme = darkColorScheme(
    primary = Gold,
    onPrimary = Color(0xFF2A1A00),
    secondary = Color(0xFFA9B4FF),
    background = Night,
    onBackground = Starlight,
    surface = Night,
    onSurface = Starlight,
    surfaceVariant = NightRaised,
    onSurfaceVariant = Dusk,
    surfaceContainer = NightRaised,
    surfaceContainerHigh = NightRaised,
    surfaceContainerHighest = Color(0xFF1E2550),
    outline = Line,
    outlineVariant = Line,
    error = Color(0xFFFF8A80),
)

private val serif = FontFamily.Serif
private val base = Typography()
private val type = base.copy(
    displayMedium = base.displayMedium.copy(fontFamily = serif, fontWeight = FontWeight.Medium, letterSpacing = 2.sp),
    headlineMedium = base.headlineMedium.copy(fontFamily = serif, fontWeight = FontWeight.Medium),
    headlineSmall = base.headlineSmall.copy(fontFamily = serif, fontWeight = FontWeight.Medium),
    titleLarge = base.titleLarge.copy(fontFamily = serif),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp),
)

@Composable
fun VishvaTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme, typography = type) {
    // Text outside a Surface would otherwise default to black on the night background.
    CompositionLocalProvider(LocalContentColor provides Starlight, content = content)
}

/** Static star background. Fixed seed so stars don't jump between screens; no animation. */
@Composable
fun StarField(modifier: Modifier = Modifier, count: Int = 140) {
    val stars = remember(count) { Random(7).let { r -> List(count) { Triple(r.nextFloat(), r.nextFloat(), r.nextFloat()) } } }
    Canvas(modifier) {
        for ((x, y, s) in stars) {
            drawCircle(
                Starlight.copy(alpha = 0.15f + 0.55f * s * s),
                radius = 0.6.dp.toPx() + s * 1.1.dp.toPx(),
                center = Offset(x * size.width, y * size.height),
            )
        }
    }
}

/** Seven stars joined into a constellation: the app's mark. Decorative, so it has no semantics. */
@Composable
fun Constellation(modifier: Modifier = Modifier) {
    val pts = remember {
        listOf(0.08f to 0.62f, 0.27f to 0.40f, 0.45f to 0.52f, 0.60f to 0.22f, 0.78f to 0.35f, 0.92f to 0.14f, 0.70f to 0.70f)
    }
    val links = remember { listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 4 to 5, 2 to 6, 6 to 4) }
    Canvas(modifier) {
        fun p(i: Int) = Offset(pts[i].first * size.width, pts[i].second * size.height)
        for ((a, b) in links) drawLine(Gold.copy(alpha = 0.45f), p(a), p(b), strokeWidth = 1.dp.toPx())
        pts.indices.forEach { i ->
            drawCircle(Gold.copy(alpha = 0.25f), radius = 7.dp.toPx(), center = p(i))
            drawCircle(Gold, radius = 2.5.dp.toPx(), center = p(i))
        }
    }
}
