package dev.klaiber.cirrus.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

private object Neutral {
    val N0 = Color(0xFFF4F3F1)
    val N50 = Color(0xFFEDEBE9)
    val N100 = Color(0xFFE2DFDB)
    val N150 = Color(0xFFDAD7D3)
    val N200 = Color(0xFFCFCCC8)
    val N300 = Color(0xFFB9B6B1)
    val N400 = Color(0xFF9C9A96)
    val N500 = Color(0xFF777571)
    val N600 = Color(0xFF514F4C)
    val N700 = Color(0xFF3D3C3A)
    val N800 = Color(0xFF2C2B2A)
    val N850 = Color(0xFF222120)
    val N900 = Color(0xFF1B1B1A)
    val N925 = Color(0xFF171716)
    val N950 = Color(0xFF141414)
    val N1000 = Color(0xFF0D0D0D)
}

private val Red600 = Color(0xFFDC2626)
private val Red300 = Color(0xFFFCA5A5)

internal val LightColors = lightColorScheme(
    primary = Neutral.N950,
    onPrimary = Neutral.N0,
    primaryContainer = Neutral.N100,
    onPrimaryContainer = Neutral.N900,
    secondary = Color(0xFF185BA4),
    onSecondary = Neutral.N0,
    secondaryContainer = Neutral.N100,
    onSecondaryContainer = Neutral.N900,
    tertiary = Color(0xFF973B14),
    onTertiary = Neutral.N0,
    tertiaryContainer = Neutral.N150,
    onTertiaryContainer = Neutral.N800,
    background = Neutral.N50,
    onBackground = Neutral.N950,
    surface = Neutral.N0,
    onSurface = Neutral.N950,
    surfaceVariant = Neutral.N100,
    onSurfaceVariant = Neutral.N600,
    surfaceContainerLowest = Neutral.N0,
    surfaceContainerLow = Neutral.N50,
    surfaceContainer = Neutral.N100,
    surfaceContainerHigh = Neutral.N150,
    surfaceContainerHighest = Neutral.N200,
    outline = Neutral.N300,
    outlineVariant = Neutral.N200,
    scrim = Neutral.N1000,
    error = Red600,
    onError = Neutral.N0,
    errorContainer = Color(0xFFFEF2F2),
    onErrorContainer = Color(0xFF7F1D1D),
    inverseSurface = Neutral.N900,
    inverseOnSurface = Neutral.N50,
    inversePrimary = Neutral.N0,
)

internal val DarkColors = darkColorScheme(
    primary = Neutral.N50,
    onPrimary = Neutral.N950,
    primaryContainer = Neutral.N800,
    onPrimaryContainer = Neutral.N50,
    secondary = Color(0xFF9AC9FC),
    onSecondary = Neutral.N950,
    secondaryContainer = Neutral.N800,
    onSecondaryContainer = Neutral.N50,
    tertiary = Color(0xFFFFB184),
    onTertiary = Neutral.N950,
    tertiaryContainer = Neutral.N850,
    onTertiaryContainer = Neutral.N200,
    background = Neutral.N950,
    onBackground = Neutral.N50,
    surface = Neutral.N950,
    onSurface = Neutral.N50,
    surfaceVariant = Neutral.N800,
    onSurfaceVariant = Neutral.N400,
    surfaceContainerLowest = Neutral.N1000,
    surfaceContainerLow = Neutral.N925,
    surfaceContainer = Neutral.N900,
    surfaceContainerHigh = Neutral.N850,
    surfaceContainerHighest = Neutral.N800,
    outline = Neutral.N700,
    outlineVariant = Neutral.N800,
    scrim = Neutral.N1000,
    error = Red300,
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF2C1416),
    onErrorContainer = Color(0xFFFECACA),
    inverseSurface = Neutral.N50,
    inverseOnSurface = Neutral.N900,
    inversePrimary = Neutral.N900,
)

data class TagColors(
    val cyanBackground: Color,
    val cyanText: Color,
    val blueBackground: Color,
    val blueText: Color,
    val indigoBackground: Color,
    val indigoText: Color,
    val violetBackground: Color,
    val violetText: Color,
    val neutralBackground: Color,
    val neutralText: Color,
    /**
     * A hyperlink, which is the third thing in the app that colour has to carry.
     *
     * Monochrome has one genuine casualty: a link rendered in `primary` is now near-black, which
     * makes it identical to the sentence around it and leaves underlining as the only signal. Blue
     * is not a decoration here, it is the affordance, and it is the same blue as the `tools` tag so
     * the palette still holds together.
     */
    val linkText: Color,
    /**
     * The wash behind a search hit.
     *
     * Also load-bearing: a grey highlight on a grey ramp is invisible, and worse, a 30% black wash
     * is indistinguishable from the inline-code background it frequently lands on top of. Amber is
     * the one convention strong enough that nobody has to be told what it means.
     */
    val searchHighlight: Color,
) {
    companion object {
        val Light = TagColors(
            cyanBackground = Color(0xFFECFEFF),
            cyanText = Color(0xFF0891B2),
            blueBackground = Color(0xFFEFF6FF),
            blueText = Color(0xFF185BA4),
            indigoBackground = Color(0xFFEEF2FF),
            indigoText = Color(0xFF4F46E5),
            violetBackground = Color(0xFFF5F3FF),
            violetText = Color(0xFF7C3AED),
            neutralBackground = Color(0xFFEDEBE9),
            neutralText = Color(0xFF525252),
            linkText = Color(0xFF185BA4),
            searchHighlight = Color(0xFFF1CA9D),
        )

        /**
         * The pale fills cannot simply be darkened — a 6% wash of cyan on near-black is invisible,
         * and the full-strength label is glaring against it. Each pair instead becomes a deep,
         * desaturated fill under a light tint of the same hue, which preserves the badge's identity
         * at the contrast the dark theme needs.
         */
        val Dark = TagColors(
            cyanBackground = Color(0xFF0C2E33),
            cyanText = Color(0xFF67E8F9),
            blueBackground = Color(0xFF0F2039),
            blueText = Color(0xFF9AC9FC),
            indigoBackground = Color(0xFF1B1B3A),
            indigoText = Color(0xFFA5B4FC),
            violetBackground = Color(0xFF241B3A),
            violetText = Color(0xFFC4B5FD),
            neutralBackground = Color(0xFF262626),
            neutralText = Color(0xFFA3A3A3),
            linkText = Color(0xFF9AC9FC),
            searchHighlight = Color(0xFF5A4708),
        )
    }
}

/**
 * Token colours for code blocks.
 *
 * Kept outside [androidx.compose.material3.ColorScheme] because syntax roles have no Material
 * equivalent, and because the palette must never be repainted by anything — readability there is
 * fixed. The hues are cooler and less saturated than the warm set they replace, so that a code
 * block sits inside the monochrome page as a quiet inset rather than as the one colourful panel on
 * the screen; the background is a plain step on the neutral ramp, exactly as on ollama.com.
 */
data class CodeColors(
    val background: Color,
    val plain: Color,
    val keyword: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val function: Color,
    val type: Color,
    val punctuation: Color,
    val attribute: Color,
) {
    companion object {
        val Light = CodeColors(
            background = Color(0xFFF7F7F7),
            plain = Color(0xFF262626),
            keyword = Color(0xFF7C3AED),
            string = Color(0xFF047857),
            number = Color(0xFF9A3412),
            comment = Color(0xFF8A8A8A),
            function = Color(0xFF185BA4),
            type = Color(0xFF0E7490),
            punctuation = Color(0xFF737373),
            attribute = Color(0xFFB45309),
        )

        val Dark = CodeColors(
            background = Color(0xFF121212),
            plain = Color(0xFFE5E5E5),
            keyword = Color(0xFFC4B5FD),
            string = Color(0xFF86EFAC),
            number = Color(0xFFFDBA74),
            comment = Color(0xFF7A7A7A),
            function = Color(0xFF9AC9FC),
            type = Color(0xFF67E8F9),
            punctuation = Color(0xFFA3A3A3),
            attribute = Color(0xFFFCD34D),
        )
    }
}
