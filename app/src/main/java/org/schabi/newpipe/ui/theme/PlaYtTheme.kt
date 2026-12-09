package org.schabi.newpipe.ui.theme

import android.content.Context
import android.util.TypedValue
import androidx.annotation.AttrRes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.schabi.newpipe.R
import org.schabi.newpipe.util.ThemeHelper
import com.google.android.material.R as M

/** Inter, bundled in res/font, so Compose text matches the XML screens. */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold)
)

/** PlaYt "Clean" type scale. Sizes in sp follow the system font size setting. */
val PlaYtTypography: Typography = Typography().let { base ->
    fun TextStyle.inter(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0) = copy(
        fontFamily = Inter, fontSize = size.sp, lineHeight = line.sp,
        fontWeight = weight, letterSpacing = tracking.em
    )
    Typography(
        displaySmall = base.displaySmall.inter(32, 40, FontWeight.Bold, -0.02),
        headlineMedium = base.headlineMedium.inter(26, 32, FontWeight.Bold, -0.02),
        headlineSmall = base.headlineSmall.inter(22, 28, FontWeight.SemiBold, -0.01),
        titleLarge = base.titleLarge.inter(20, 26, FontWeight.SemiBold, -0.01),
        titleMedium = base.titleMedium.inter(18, 24, FontWeight.SemiBold, -0.01),
        titleSmall = base.titleSmall.inter(15, 20, FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.inter(16, 24, FontWeight.Normal),
        bodyMedium = base.bodyMedium.inter(14, 20, FontWeight.Normal),
        bodySmall = base.bodySmall.inter(13, 18, FontWeight.Normal),
        labelLarge = base.labelLarge.inter(14, 20, FontWeight.SemiBold),
        labelMedium = base.labelMedium.inter(12, 16, FontWeight.SemiBold),
        labelSmall = base.labelSmall.inter(12, 16, FontWeight.Medium, 0.02)
    )
}

val PlaYtShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/**
 * The app theme for Compose. Colours are read from the current XML theme (light, dark, black,
 * or wallpaper colours when enabled), so Compose and View screens always agree.
 */
@Composable
fun PlaYtTheme(context: Context, content: @Composable () -> Unit) {
    val colorScheme = remember(context) { colorSchemeFromTheme(context) }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = PlaYtTypography,
        shapes = PlaYtShapes,
        content = content
    )
}

fun colorSchemeFromTheme(context: Context): ColorScheme {
    fun c(@AttrRes attr: Int): Color {
        val tv = TypedValue()
        return if (context.theme.resolveAttribute(attr, tv, true)) {
            Color(ThemeHelper.resolveColorFromAttr(context, attr))
        } else {
            Color.Unspecified
        }
    }
    val base = if (ThemeHelper.isLightThemeSelected(context)) lightColorScheme() else darkColorScheme()
    fun Color.or(fallback: Color) = if (this == Color.Unspecified) fallback else this
    return base.copy(
        primary = c(androidx.appcompat.R.attr.colorPrimary).or(base.primary),
        onPrimary = c(M.attr.colorOnPrimary).or(base.onPrimary),
        primaryContainer = c(M.attr.colorPrimaryContainer).or(base.primaryContainer),
        onPrimaryContainer = c(M.attr.colorOnPrimaryContainer).or(base.onPrimaryContainer),
        secondary = c(M.attr.colorSecondary).or(base.secondary),
        onSecondary = c(M.attr.colorOnSecondary).or(base.onSecondary),
        secondaryContainer = c(M.attr.colorSecondaryContainer).or(base.secondaryContainer),
        onSecondaryContainer = c(M.attr.colorOnSecondaryContainer).or(base.onSecondaryContainer),
        tertiary = c(M.attr.colorTertiary).or(base.tertiary),
        onTertiary = c(M.attr.colorOnTertiary).or(base.onTertiary),
        background = c(M.attr.colorSurface).or(base.background),
        onBackground = c(M.attr.colorOnSurface).or(base.onBackground),
        surface = c(M.attr.colorSurface).or(base.surface),
        onSurface = c(M.attr.colorOnSurface).or(base.onSurface),
        surfaceVariant = c(M.attr.colorSurfaceVariant).or(base.surfaceVariant),
        onSurfaceVariant = c(M.attr.colorOnSurfaceVariant).or(base.onSurfaceVariant),
        surfaceContainerLowest = c(M.attr.colorSurfaceContainerLowest).or(base.surfaceContainerLowest),
        surfaceContainerLow = c(M.attr.colorSurfaceContainerLow).or(base.surfaceContainerLow),
        surfaceContainer = c(M.attr.colorSurfaceContainer).or(base.surfaceContainer),
        surfaceContainerHigh = c(M.attr.colorSurfaceContainerHigh).or(base.surfaceContainerHigh),
        surfaceContainerHighest = c(M.attr.colorSurfaceContainerHighest).or(base.surfaceContainerHighest),
        surfaceBright = c(M.attr.colorSurfaceBright).or(base.surfaceBright),
        surfaceDim = c(M.attr.colorSurfaceDim).or(base.surfaceDim),
        outline = c(M.attr.colorOutline).or(base.outline),
        outlineVariant = c(M.attr.colorOutlineVariant).or(base.outlineVariant),
        error = c(androidx.appcompat.R.attr.colorError).or(base.error),
        onError = c(M.attr.colorOnError).or(base.onError)
    )
}
