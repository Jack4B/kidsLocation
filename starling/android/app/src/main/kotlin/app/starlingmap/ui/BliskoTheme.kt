package app.starlingmap.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import app.starlingmap.R

// The colours of app/css/tokens.css, so native screens and the web app match.
// Every role a screen uses is named here: one left out falls back to
// Material's own purple.
private val Light = lightColorScheme(
    primary = Color(0xFF087A62),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9F3EA),
    onPrimaryContainer = Color(0xFF0B4A3D),
    secondary = Color(0xFF087A62),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9F3EA),
    onSecondaryContainer = Color(0xFF0B4A3D),
    tertiary = Color(0xFF95500A),
    background = Color(0xFFEEF3F1),
    onBackground = Color(0xFF10201B),
    surface = Color.White,
    onSurface = Color(0xFF10201B),
    surfaceVariant = Color(0xFFF0F4F2),
    onSurfaceVariant = Color(0xFF52625C),
    surfaceContainerHighest = Color(0xFFE3EAE7),
    outline = Color(0xFF8A9690),
    outlineVariant = Color(0xFFE3EAE7),
    error = Color(0xFFC62B22),
    onError = Color.White,
    errorContainer = Color(0xFFFBE3E1),
    onErrorContainer = Color(0xFF10201B),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF46DCB7),
    onPrimary = Color(0xFF04231C),
    primaryContainer = Color(0xFF173C37),
    onPrimaryContainer = Color(0xFFB9F3E3),
    secondary = Color(0xFF46DCB7),
    onSecondary = Color(0xFF04231C),
    secondaryContainer = Color(0xFF173C37),
    onSecondaryContainer = Color(0xFFB9F3E3),
    tertiary = Color(0xFFFFB95E),
    background = Color(0xFF0F131D),
    onBackground = Color(0xFFF3F6FB),
    surface = Color(0xFF1B2130),
    onSurface = Color(0xFFF3F6FB),
    surfaceVariant = Color(0xFF252C3E),
    onSurfaceVariant = Color(0xFFA5B0C6),
    surfaceContainerHighest = Color(0xFF2A3246),
    outline = Color(0xFF666F8A),
    outlineVariant = Color(0xFF2A3246),
    error = Color(0xFFFF7A6E),
    onError = Color(0xFF2A0705),
    errorContainer = Color(0xFF3A1C1C),
    onErrorContainer = Color(0xFFF3F6FB),
)

// The web app's two families (both OFL, licences in app/vendor/fonts).
@OptIn(ExperimentalTextApi::class)
private fun family(res: Int) = FontFamily(
    listOf(400, 500, 600, 700).map { w ->
        Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    },
)

private val Body = family(R.font.figtree)
private val Head = family(R.font.bricolage_grotesque)

private val Type = Typography().run {
    copy(
        displaySmall = displaySmall.copy(fontFamily = Head, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 38.sp),
        headlineMedium = headlineMedium.copy(fontFamily = Head, fontWeight = FontWeight.Bold),
        headlineSmall = headlineSmall.copy(fontFamily = Head, fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontFamily = Head, fontWeight = FontWeight.Bold, fontSize = 20.sp),
        titleMedium = titleMedium.copy(fontFamily = Head, fontWeight = FontWeight.Bold, fontSize = 18.sp, letterSpacing = 0.sp),
        titleSmall = titleSmall.copy(fontFamily = Body, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        bodyLarge = bodyLarge.copy(fontFamily = Body, fontWeight = FontWeight.Medium, lineHeight = 21.sp, letterSpacing = 0.sp),
        bodyMedium = bodyMedium.copy(fontFamily = Body, lineHeight = 19.sp, letterSpacing = 0.sp),
        bodySmall = bodySmall.copy(fontFamily = Body, fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.sp),
        labelLarge = labelLarge.copy(fontFamily = Body, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        labelMedium = labelMedium.copy(fontFamily = Body, fontSize = 13.sp, letterSpacing = 0.sp),
        labelSmall = labelSmall.copy(fontFamily = Body, fontSize = 12.sp, letterSpacing = 0.sp),
    )
}

// The gradients of the approved look (2026-12-23). Accent and SOS carry text, the
// rest only ever sit behind a white icon.
internal object Look {
    private fun two(a: Long, b: Long) = Brush.linearGradient(listOf(Color(a), Color(b)))

    val accent: Brush
        @Composable get() = if (dark) two(0xFF46DCB7, 0xFF2BB8D6) else two(0xFF087A62, 0xFF0F9478)
    val dark: Boolean
        @Composable get() = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val sos = two(0xFFE8483B, 0xFFC9251D)
    val blue = two(0xFF4FD6FF, 0xFF2786F0)
    val green = two(0xFF3FE0B6, 0xFF0A9A7A)
    val violet = two(0xFFB9A6FF, 0xFF7A5CF5)
    val orange = two(0xFFFFC44D, 0xFFFF8A1F)
    val red = two(0xFFFF8F7A, 0xFFE8433A)
    val pink = two(0xFFFFA6C9, 0xFFEE5A94)
    val slate = two(0xFFA9B8D0, 0xFF6F80A0)

    // A person's own colour, the same hue as their pin on the map.
    fun person(hue: Int): Color = Color.hsl(hue.mod(360).toFloat(), 0.88f, 0.68f)
    fun face(hue: Int): Brush = Brush.linearGradient(listOf(Color.hsl(hue.mod(360).toFloat(), 0.95f, 0.86f), person(hue)))
}

// The soft light at the top of every screen.
@Composable
internal fun Modifier.glow(): Modifier {
    val c = MaterialTheme.colorScheme.primary.copy(alpha = 0.26f)
    return drawBehind {
        val r = 300.dp.toPx()
        val at = Offset(size.width * 0.32f, -40.dp.toPx())
        drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), center = at, radius = r), radius = r, center = at)
    }
}

// theme: "auto", "light" or "dark", the app's own setting.
// bars: a screen of its own also sets its clock and battery icons to match.
@Composable
fun BliskoTheme(theme: String = "auto", bars: Boolean = false, content: @Composable () -> Unit) {
    val dark = when (theme) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val activity = LocalActivity.current
    if (bars && activity != null) {
        SideEffect {
            WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, content = content)
}
