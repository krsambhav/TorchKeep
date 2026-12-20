package com.captaintorch.vault.ui

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.graphics.drawable.ColorDrawable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.captaintorch.vault.R

// ── Choices ──────────────────────────────────────────────────────────────────

enum class ThemeChoice(val label: String, val dark: Boolean = false) {
    SYSTEM("System"),
    LIGHT("Light"), BEIGE("Beige"), CLASSIC("Classic"),
    DARK("Dark", true), EMBER("Ember", true), BLACK("Black", true);

    companion object {
        val lights = listOf(LIGHT, BEIGE, CLASSIC)
        val darks = listOf(DARK, EMBER, BLACK)
    }
}

/** Accent as used on light themes and on dark themes. DEFAULT keeps the theme's own accent. */
enum class AccentChoice(val label: String, val light: Color, val dark: Color) {
    DEFAULT("Theme colour", Color(0xFF2E4A7A), Color(0xFF9DBBF2)),
    BLUE("Blue", Color(0xFF2563EB), Color(0xFF7AA9FF)),
    INDIGO("Indigo", Color(0xFF4F46E5), Color(0xFF9AA2FB)),
    VIOLET("Violet", Color(0xFF7C3AED), Color(0xFFB49CFB)),
    ROSE("Rose", Color(0xFFC81E5B), Color(0xFFFB8FB2)),
    ORANGE("Orange", Color(0xFFC2410C), Color(0xFFFF9A62)),
    GRAPHITE("Graphite", Color(0xFF3F3F46), Color(0xFFD4D4D8)),
}

enum class FontChoice(val label: String) { JAKARTA("Plus Jakarta Sans"), INTER("Inter"), PHONE("Phone font") }

enum class TextSize(val label: String, val scale: Float) { SMALL("Small", 0.93f), NORMAL("Default", 1f), LARGE("Large", 1.12f) }

/** Look of the app. Only display preferences live here, never card data. */
class Appearance(private val prefs: SharedPreferences, existingUser: Boolean = false) {
    constructor(context: Context) : this(
        context.getSharedPreferences("ui", Context.MODE_PRIVATE),
        // A vault from an older version means this isn't a fresh install
        existingUser = java.io.File(context.filesDir, "vault.key").exists() || java.io.File(context.filesDir, "vault2.key").exists() || java.io.File(context.filesDir, "vault.bin").exists(),
    )

    private inline fun <reified T : Enum<T>> read(key: String, fallback: T): T =
        prefs.getString(key, null)?.let { n -> enumValues<T>().find { it.name == n } } ?: fallback

    private fun save(key: String, value: Enum<*>) = prefs.edit().putString(key, value.name).apply()

    /** Versions before the theme picker stored only a light/dark switch: those users keep the pair of themes they know. */
    init {
        if (!prefs.contains("theme") && prefs.contains("dark")) {
            prefs.edit()
                .putString("theme", (if (prefs.getBoolean("dark", false)) ThemeChoice.EMBER else ThemeChoice.CLASSIC).name)
                .putString("theme_light", ThemeChoice.CLASSIC.name).putString("theme_dark", ThemeChoice.EMBER.name)
                .apply()
        } else if (!prefs.contains("theme") && existingUser) {
            // Never touched the old switch: keep following the phone, with the original themes
            prefs.edit()
                .putString("theme", ThemeChoice.SYSTEM.name)
                .putString("theme_light", ThemeChoice.CLASSIC.name).putString("theme_dark", ThemeChoice.EMBER.name)
                .apply()
        }
    }

    var theme by mutableStateOf(read("theme", ThemeChoice.SYSTEM))
        private set
    /** Used while [theme] is SYSTEM, and by the quick light/dark button. */
    var light by mutableStateOf(read("theme_light", ThemeChoice.LIGHT))
        private set
    var dark by mutableStateOf(read("theme_dark", ThemeChoice.DARK))
        private set
    var accent by mutableStateOf(read("accent", AccentChoice.DEFAULT))
        private set
    var font by mutableStateOf(read("font", FontChoice.JAKARTA))
        private set
    var size by mutableStateOf(read("text_size", TextSize.NORMAL))
        private set

    fun resolved(systemDark: Boolean): ThemeChoice =
        if (theme == ThemeChoice.SYSTEM) (if (systemDark) dark else light) else theme

    fun pickTheme(t: ThemeChoice) {
        theme = t; save("theme", t)
        if (t in ThemeChoice.lights) pickLight(t)
        if (t in ThemeChoice.darks) pickDark(t)
    }
    fun pickLight(t: ThemeChoice) { light = t; save("theme_light", t) }
    fun pickDark(t: ThemeChoice) { dark = t; save("theme_dark", t) }
    fun pickAccent(a: AccentChoice) { accent = a; save("accent", a) }
    fun pickFont(f: FontChoice) { font = f; save("font", f) }
    fun pickSize(s: TextSize) { size = s; save("text_size", s) }

    /** Quick button: jumps between the light and dark theme picked last. */
    fun toggle(systemDark: Boolean) = pickTheme(if (resolved(systemDark).dark) light else dark)
}

val LocalAppearance = staticCompositionLocalOf<Appearance> { error("no appearance") }

// ── Palettes ─────────────────────────────────────────────────────────────────

/** Colours the Material scheme has no slot for. */
@Immutable
data class VaultExtras(
    val fill: Color,        // quiet control background
    val fillStrong: Color,  // selected control background
    val fieldFocus: Color,
    val heroBg: Color,      // balance card / gift card header
    val heroText: Color,
    val heroWarn: Color,    // "expires soon" on the hero card
    val warn: Color,        // "expires soon" on normal surfaces
    val dark: Boolean,
)

@Immutable
class Palette(
    val choice: ThemeChoice,
    val bg: Color, val surface: Color, val elevated: Color, val field: Color, val fieldFocus: Color,
    val fill: Color, val fillStrong: Color, val text: Color, val muted: Color, val separator: Color,
    val danger: Color, val dangerBg: Color, val warn: Color,
    val ownAccent: Color, val heroBg: Color = surface, val heroText: Color = text, val heroWarn: Color = warn,
) {
    val dark get() = choice.dark
    fun accent(a: AccentChoice) = if (a == AccentChoice.DEFAULT) ownAccent else if (dark) a.dark else a.light
    val onAccent get() = if (dark) Color(0xFF12100E) else Color.White
}

object Palettes {
    private fun black(a: Float) = Color.Black.copy(alpha = a)
    private fun white(a: Float) = Color.White.copy(alpha = a)
    private fun warm(a: Float) = Color(0xFF463414).copy(alpha = a)

    private val Light = Palette(
        ThemeChoice.LIGHT, Color.White, Color(0xFFF5F5F7), Color.White, Color(0xFFF0F0F3), Color(0xFFE6E6EA),
        black(0.05f), black(0.095f), Color(0xFF17171A), Color(0xFF63636B), black(0.08f),
        Color(0xFFC73636), Color(0xFFFDEEEE), Color(0xFFB4470F), AccentChoice.DEFAULT.light,
    )
    private val Beige = Palette(
        ThemeChoice.BEIGE, Color(0xFFF6F1E6), Color(0xFFEEE7D8), Color(0xFFFBF7EE), Color(0xFFEAE2D1), Color(0xFFE0D7C3),
        warm(0.07f), warm(0.13f), Color(0xFF2A251E), Color(0xFF665C4E), warm(0.12f),
        Color(0xFFB23A2C), Color(0xFFF5DDD4), Color(0xFF9A3D0C), AccentChoice.DEFAULT.light,
    )
    /** captaintorch.in's cream page, navy cards and headings. */
    private val Classic = Palette(
        ThemeChoice.CLASSIC, Color(0xFFFBF7F3), Color.White, Color.White, Color(0xFFF3EEE9), Color(0xFFE9E2DB),
        Color(0xFF2E4A7A).copy(alpha = 0.07f), Color(0xFF2E4A7A).copy(alpha = 0.14f), Color(0xFF111827), Color(0xFF4B5563),
        black(0.08f), Color(0xFFC62222), Color(0xFFFEF2F2), Color(0xFFC2410C), Color(0xFF2E4A7A),
        heroBg = Color(0xFF2E4A7A), heroText = Color.White, heroWarn = Color(0xFFFDBA74),
    )
    private val Dark = Palette(
        ThemeChoice.DARK, Color(0xFF19191C), Color(0xFF222226), Color(0xFF2A2A2F), Color(0xFF2A2A30), Color(0xFF36363D),
        white(0.07f), white(0.14f), Color(0xFFECECEF), Color(0xFFA8A8B2), white(0.09f),
        Color(0xFFF07A7A), Color(0xFF3A2224), Color(0xFFFDBA74), AccentChoice.DEFAULT.dark,
    )
    /** Warm dark theme from the site's deep orange and brown shades. */
    private val Ember = Palette(
        ThemeChoice.EMBER, Color(0xFF17110D), Color(0xFF221913), Color(0xFF2A1F18), Color(0xFF2A1F18), Color(0xFF38291F),
        Color(0xFFFFE6D2).copy(alpha = 0.07f), Color(0xFFFFE6D2).copy(alpha = 0.14f), Color(0xFFFAF5F0), Color(0xFFC9B8A8),
        Color(0xFFFFE6D2).copy(alpha = 0.10f), Color(0xFFF87171), Color(0xFF43201C), Color(0xFFFDBA74), Color(0xFFFB923C),
    )
    private val Black = Palette(
        ThemeChoice.BLACK, Color.Black, Color(0xFF101012), Color(0xFF1A1A1D), Color(0xFF18181B), Color(0xFF242428),
        white(0.08f), white(0.16f), Color(0xFFF2F2F4), Color(0xFFA1A1AB), white(0.10f),
        Color(0xFFF07A7A), Color(0xFF2E1517), Color(0xFFFDBA74), AccentChoice.DEFAULT.dark,
    )

    fun of(t: ThemeChoice): Palette = when (t) {
        ThemeChoice.BEIGE -> Beige
        ThemeChoice.CLASSIC -> Classic
        ThemeChoice.DARK -> Dark
        ThemeChoice.EMBER -> Ember
        ThemeChoice.BLACK -> Black
        else -> Light
    }
}

private fun scheme(p: Palette, accentChoice: AccentChoice): ColorScheme {
    val accent = p.accent(accentChoice)
    val selected = p.fillStrong.compositeOver(p.bg)
    return (if (p.dark) darkColorScheme() else lightColorScheme()).copy(
        primary = accent, onPrimary = p.onAccent, primaryContainer = selected, onPrimaryContainer = p.text,
        inversePrimary = p.accent(accentChoice),
        secondary = accent, onSecondary = p.onAccent, secondaryContainer = selected, onSecondaryContainer = p.text,
        tertiary = p.warn, onTertiary = p.onAccent, tertiaryContainer = selected, onTertiaryContainer = p.text,
        background = p.bg, onBackground = p.text, surface = p.bg, onSurface = p.text,
        surfaceVariant = p.field, onSurfaceVariant = p.muted, surfaceTint = Color.Transparent,
        inverseSurface = if (p.dark) Color(0xFFECECEF) else Color(0xFF232327),
        inverseOnSurface = if (p.dark) Color(0xFF19191C) else Color(0xFFF4F4F6),
        error = p.danger, onError = if (p.dark) Color(0xFF2B0B0B) else Color.White,
        errorContainer = p.dangerBg, onErrorContainer = if (p.dark) Color(0xFFFFD9D6) else Color(0xFF7C1D1D),
        outline = p.separator.compositeOver(p.bg), outlineVariant = p.separator, scrim = Color.Black,
        surfaceBright = p.elevated, surfaceDim = p.bg, surfaceContainerLowest = p.bg, surfaceContainerLow = p.surface,
        surfaceContainer = p.surface, surfaceContainerHigh = p.elevated, surfaceContainerHighest = p.field,
    )
}

val LocalVaultExtras = staticCompositionLocalOf<VaultExtras> { error("no theme") }

// ── Type: 400 for text, 500 for labels, 600 for titles; never heavier ─────────

@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int) = FontFamily(
    listOf(400, 500, 600).map { w ->
        Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    },
)

private val Jakarta = variable(R.font.plus_jakarta_sans)
private val Inter = variable(R.font.inter)

fun FontChoice.family(): FontFamily = when (this) {
    FontChoice.JAKARTA -> Jakarta
    FontChoice.INTER -> Inter
    FontChoice.PHONE -> FontFamily.Default
}

private fun typography(family: FontFamily, scale: Float): Typography {
    fun t(size: Float, line: Float, weight: FontWeight = FontWeight.Normal, tracking: Float = 0f) = TextStyle(
        fontFamily = family, fontWeight = weight, fontSize = (size * scale).sp, lineHeight = (line * scale).sp,
        letterSpacing = tracking.em, fontFeatureSettings = "tnum",
    )
    val medium = FontWeight.Medium
    val semi = FontWeight.SemiBold
    return Typography(
        displayLarge = t(44f, 52f, semi, -0.02f), displayMedium = t(36f, 44f, semi, -0.02f), displaySmall = t(32f, 40f, semi, -0.02f),
        headlineLarge = t(30f, 38f, semi, -0.015f), headlineMedium = t(27f, 34f, semi, -0.015f), headlineSmall = t(22f, 29f, semi, -0.01f),
        titleLarge = t(19f, 26f, semi, -0.01f), titleMedium = t(16f, 22f, semi, -0.005f), titleSmall = t(14.5f, 20f, medium),
        bodyLarge = t(15.5f, 22f), bodyMedium = t(14f, 20f), bodySmall = t(12.5f, 18f),
        labelLarge = t(14f, 20f, medium), labelMedium = t(12.5f, 17f, medium), labelSmall = t(11.5f, 15f, medium),
    )
}

// ── Motion: one family of curves and springs for the whole app ────────────────

object Motion {
    /** Strong ease-out for anything entering, leaving or answering a tap. */
    val out = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
    val reveal = CubicBezierEasing(0.22f, 0.68f, 0.32f, 1f)
    fun <T> std(ms: Int = 220) = tween<T>(ms, easing = out)
    /** Pages sliding in and out. */
    val page = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
    fun <T> panel() = spring<T>(dampingRatio = 0.9f, stiffness = 380f)
    fun <T> quick() = spring<T>(dampingRatio = 0.9f, stiffness = 820f)
}

@Composable
fun VaultTheme(appearance: Appearance, content: @Composable () -> Unit) {
    val palette = Palettes.of(appearance.resolved(isSystemInDarkTheme()))
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.setBackgroundDrawable(ColorDrawable(palette.bg.toArgb()))
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !palette.dark
                isAppearanceLightNavigationBars = !palette.dark
            }
        }
    }
    val colors = remember(palette, appearance.accent) { scheme(palette, appearance.accent) }
    val type = remember(appearance.font, appearance.size) { typography(appearance.font.family(), appearance.size.scale) }
    val extras = remember(palette) {
        VaultExtras(palette.fill, palette.fillStrong, palette.fieldFocus, palette.heroBg, palette.heroText, palette.heroWarn, palette.warn, palette.dark)
    }
    CompositionLocalProvider(LocalVaultExtras provides extras, LocalAppearance provides appearance) {
        MaterialTheme(
            colorScheme = colors, typography = type,
            shapes = Shapes(
                extraSmall = RoundedCornerShape(12.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp),
                large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(22.dp),
            ),
            content = content,
        )
    }
}
