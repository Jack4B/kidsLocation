package app.starlingmap.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import app.starlingmap.R

// The colours of app/css/tokens.css, so native screens and the web app match.
// Every role a screen uses is named here: one left out falls back to
// Material's own purple.
private val Light = lightColorScheme(
    primary = Color(0xFF0B7A64),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6EFE8),
    onPrimaryContainer = Color(0xFF0B4A3D),
    secondary = Color(0xFF0B7A64),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD6EFE8),
    onSecondaryContainer = Color(0xFF0B4A3D),
    tertiary = Color(0xFF95500A),
    background = Color(0xFFF1F4F2),
    onBackground = Color(0xFF14201C),
    surface = Color.White,
    onSurface = Color(0xFF14201C),
    surfaceVariant = Color(0xFFE8EDEA),
    onSurfaceVariant = Color(0xFF4B5A54),
    surfaceContainerHighest = Color(0xFFDCE3DF),
    outline = Color(0xFF8A9690),
    outlineVariant = Color(0xFFD3DBD7),
    error = Color(0xFFC62B22),
    onError = Color.White,
    errorContainer = Color(0xFFFBE3E1),
    onErrorContainer = Color(0xFF14201C),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF45D9B5),
    onPrimary = Color(0xFF06251D),
    primaryContainer = Color(0xFF17372F),
    onPrimaryContainer = Color(0xFFB9F3E3),
    secondary = Color(0xFF45D9B5),
    onSecondary = Color(0xFF06251D),
    secondaryContainer = Color(0xFF17372F),
    onSecondaryContainer = Color(0xFFB9F3E3),
    tertiary = Color(0xFFF0B35A),
    background = Color(0xFF12141C),
    onBackground = Color(0xFFEEF1F6),
    surface = Color(0xFF1C2030),
    onSurface = Color(0xFFEEF1F6),
    surfaceVariant = Color(0xFF272C41),
    onSurfaceVariant = Color(0xFFA9B1C4),
    surfaceContainerHighest = Color(0xFF30364C),
    outline = Color(0xFF666F8A),
    outlineVariant = Color(0xFF30364C),
    error = Color(0xFFFF7A6E),
    onError = Color(0xFF2A0705),
    errorContainer = Color(0xFF3A1C1C),
    onErrorContainer = Color(0xFFEEF1F6),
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
        headlineMedium = headlineMedium.copy(fontFamily = Head, fontWeight = FontWeight.Bold),
        headlineSmall = headlineSmall.copy(fontFamily = Head, fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontFamily = Head, fontWeight = FontWeight.Bold, fontSize = 20.sp),
        titleMedium = titleMedium.copy(fontFamily = Head, fontWeight = FontWeight.Bold, fontSize = 17.sp, letterSpacing = 0.sp),
        titleSmall = titleSmall.copy(fontFamily = Body, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        bodyLarge = bodyLarge.copy(fontFamily = Body, fontWeight = FontWeight.Medium, lineHeight = 21.sp, letterSpacing = 0.sp),
        bodyMedium = bodyMedium.copy(fontFamily = Body, lineHeight = 19.sp, letterSpacing = 0.sp),
        bodySmall = bodySmall.copy(fontFamily = Body, fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.sp),
        labelLarge = labelLarge.copy(fontFamily = Body, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        labelMedium = labelMedium.copy(fontFamily = Body, fontSize = 13.sp, letterSpacing = 0.sp),
        labelSmall = labelSmall.copy(fontFamily = Body, fontSize = 12.sp, letterSpacing = 0.sp),
    )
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
