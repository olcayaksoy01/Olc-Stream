package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import com.olcayaksoy01.olcstream.R
import com.olcayaksoy01.olcstream.core.Palette
import com.olcayaksoy01.olcstream.data.Look
import com.olcayaksoy01.olcstream.data.Settings
import com.olcayaksoy01.olcstream.data.TextStyle
import com.olcayaksoy01.olcstream.data.ThemeMode

/** Menü renkleri, iPhone sürümündekilerle aynı. */
enum class Tint(val id: String, val title: String, val light: Long, val dark: Long) {
    Purple("mor", tr("Mor"), 0xFF7B3FF2, 0xFFA98CFF), Blue("mavi", tr("Mavi"), 0xFF0A66E0, 0xFF5AB0FF), Red("kirmizi", tr("Kırmızı"), 0xFFD0182B, 0xFFFF6B74),
    Green("yesil", tr("Yeşil"), 0xFF0B7D43, 0xFF3FDC85), Orange("turuncu", tr("Turuncu"), 0xFFB84A00, 0xFFFFA040), Pink("pembe", tr("Pembe"), 0xFFCB1478, 0xFFFF77BE),
    Gold("altin", tr("Altın"), 0xFF8A6100, 0xFFF5CC4A), Turquoise("turkuaz", tr("Turkuaz"), 0xFF007A78, 0xFF3FE0D4), Navy("lacivert", tr("Lacivert"), 0xFF1B3A9E, 0xFF8FA8FF),
    Burgundy("bordo", tr("Bordo"), 0xFF8E0F2E, 0xFFFF7A99), Lilac("lila", tr("Lila"), 0xFF7A4BC8, 0xFFD3B5FF), Silver("gumus", tr("Gümüş"), 0xFF5A6272, 0xFFC9CFDB),
    Black("siyah", tr("Siyah"), 0xFF1C1C1E, 0xFFF2F2F7), Cyan("camgobegi", tr("Camgöbeği"), 0xFF00788C, 0xFF4FD8EB), Slate("arduvaz", tr("Arduvaz mavisi"), 0xFF475A78, 0xFF9DB2D3), Mono("siyahBeyaz", tr("Siyah beyaz"), 0xFF1C1C1E, 0xFFF2F2F7);

    companion object {
        /** Renk seçilmediyse simgenin rengi. */
        fun of(id: String, icon: String = "") = entries.firstOrNull { it.id == id } ?: entries.firstOrNull { it.id == icon } ?: Purple
    }
}

@Composable
fun Settings.isDark() = when (theme) {
    // Televizyonlar karanlık odada kullanılır, açıkça seçilmedikçe koyu gelir.
    ThemeMode.System -> isSystemInDarkTheme() || (isTv ?: LocalContext.current.isTelevision())
    ThemeMode.Night -> rememberSeconds().let { java.time.LocalTime.now().hour }.let { it >= 23 || it < 6 }
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
}

/** Carbon dışındaki temalar gece moduna bakmaz. */
@Composable
fun Settings.isDark(look: Look) = Palette.find(look.palette).let { if (it.background == null) isDark() else !it.isLight }

val LocalLook = staticCompositionLocalOf { Look() }
private val Rounded = FontFamily(
    Font(R.font.yuvarlak, FontWeight.Normal), Font(R.font.yuvarlak_orta, FontWeight.Medium), Font(R.font.yuvarlak_yari, FontWeight.SemiBold), Font(R.font.yuvarlak_kalin, FontWeight.Bold))

@Composable
fun OlcTheme(settings: Settings, look: Look, isDark: Boolean = settings.isDark(look), content: @Composable () -> Unit) {
    // Koyu sayfa isteyen ana sayfa tasarımı Açık temanın renklerini kullanamaz.
    val palette = Palette.find(look.palette).takeIf { it.background != null && it.isLight != isDark }
    val tint = palette?.accent?.takeIf { settings.color.isEmpty() }?.let { Color(it) } ?: Tint.of(settings.color, look.icon).let { Color(if (isDark) it.dark else it.light) }
    val onTint = if (tint.luminance() > 0.35f) Color(0xFF111114) else Color.White
    val plain = if (isDark) darkColorScheme(
        primary = tint, onPrimary = onTint, secondary = tint, primaryContainer = tint.copy(alpha = 0.22f), onPrimaryContainer = Color.White,
        secondaryContainer = tint.copy(alpha = 0.22f), onSecondaryContainer = Color.White,
        background = Color.Black, onBackground = Color.White, surface = Color.Black, onSurface = Color.White,
        surfaceContainer = Color(0xFF1C1C1E), surfaceContainerLow = Color(0xFF151517), surfaceContainerHigh = Color(0xFF2A2A2D), surfaceContainerHighest = Color(0xFF343438),
        surfaceVariant = Color(0xFF2A2A2D), onSurfaceVariant = Color(0xFFA9A9B2), outline = Color(0xFF54545C), outlineVariant = Color(0xFF333338),
    ) else lightColorScheme(
        primary = tint, onPrimary = onTint, secondary = tint, primaryContainer = tint.copy(alpha = 0.14f), onPrimaryContainer = Color(0xFF111114),
        secondaryContainer = tint.copy(alpha = 0.14f), onSecondaryContainer = Color(0xFF111114),
        background = Color(0xFFF2F2F7), onBackground = Color(0xFF111114), surface = Color(0xFFF2F2F7), onSurface = Color(0xFF111114),
        surfaceContainer = Color.White, surfaceContainerLow = Color.White, surfaceContainerHigh = Color(0xFFE6E6EC), surfaceContainerHighest = Color(0xFFDCDCE3),
        surfaceVariant = Color(0xFFE6E6EC), onSurfaceVariant = Color(0xFF5E5E68), outline = Color(0xFFA0A0AA), outlineVariant = Color(0xFFD8D8DF),
    )
    val colors = if (palette == null) plain else {
        val (ground, card, raised) = listOf(palette.background!!, palette.card, palette.raised).map { Color(it) }
        val edge = androidx.compose.ui.graphics.lerp(raised, plain.onSurface, 0.1f)
        plain.copy(
            background = ground, surface = ground, surfaceContainer = card, surfaceContainerLow = androidx.compose.ui.graphics.lerp(ground, card, 0.6f), surfaceContainerHigh = raised,
            surfaceContainerHighest = edge, surfaceVariant = raised, outlineVariant = edge, onSurfaceVariant = androidx.compose.ui.graphics.lerp(plain.onSurface, raised, 0.36f))
    }
    val family = when (look.text) { TextStyle.Standard -> FontFamily.Default; TextStyle.Rounded -> Rounded; TextStyle.Serif -> FontFamily.Serif; TextStyle.Mono -> FontFamily.Monospace }
    val typography = remember(look.text) {
        Typography().run {
            copy(
                bodyLarge = bodyLarge.copy(fontFamily = family), bodyMedium = bodyMedium.copy(fontFamily = family), bodySmall = bodySmall.copy(fontFamily = family),
                labelLarge = labelLarge.copy(fontFamily = family), labelMedium = labelMedium.copy(fontFamily = family), labelSmall = labelSmall.copy(fontFamily = family),
                titleLarge = titleLarge.copy(fontFamily = family), titleMedium = titleMedium.copy(fontFamily = family), titleSmall = titleSmall.copy(fontFamily = family), headlineSmall = headlineSmall.copy(fontFamily = family))
        }
    }
    val density = LocalDensity.current
    MaterialTheme(colors, typography = typography) {
        CompositionLocalProvider(LocalLook provides look, LocalDensity provides Density(density.density, density.fontScale * look.scale.factor), content = content)
    }
}
