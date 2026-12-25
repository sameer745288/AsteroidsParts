package dev.sam.asteroidsparts.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em

/**
 * The text styles of Android Settings. The system has one font for each of them, which already
 * carries its weight and optical size. A ROM without these names shows its default font in the
 * same weight.
 */
internal val SettingsTypography: Typography = with(Typography()) {
    Typography(
        displayLarge = displayLarge.system("display-large", FontWeight.Normal),
        displayMedium = displayMedium.system("display-medium", FontWeight.Normal),
        displaySmall = displaySmall.system("display-small", FontWeight.Normal),
        headlineLarge = headlineLarge.system("headline-large", FontWeight.Normal),
        headlineMedium = headlineMedium.system("headline-medium", FontWeight.Normal),
        headlineSmall = headlineSmall.system("headline-small", FontWeight.Normal),
        titleLarge = titleLarge.system("title-large", FontWeight.Normal),
        titleMedium = titleMedium.system("title-medium", FontWeight.Medium),
        titleSmall = titleSmall.system("title-small", FontWeight.Medium),
        bodyLarge = bodyLarge.system("body-large", FontWeight.Normal),
        bodyMedium = bodyMedium.system("body-medium", FontWeight.Normal),
        bodySmall = bodySmall.system("body-small", FontWeight.Normal, SmallTextSpacing),
        labelLarge = labelLarge.system("label-large", FontWeight.Medium),
        labelMedium = labelMedium.system("label-medium", FontWeight.Medium, SmallTextSpacing),
        labelSmall = labelSmall.system("label-small", FontWeight.Medium, SmallTextSpacing),
    )
}

/** The title of a page, both large and collapsed. */
internal val PageTitleFont = systemFont("title-large-emphasized", FontWeight.Medium)
internal val PageTitleWeight = FontWeight.Medium

/**
 * The title of the switch that turns a whole page on or off. Its weight lies between the ones that
 * the system has, so all settings of the font are given here: any left out would be reset.
 */
internal val MainSwitchTitle: TextStyle = SettingsTypography.titleMedium.copy(
    fontWeight = FontWeight(MAIN_SWITCH_WEIGHT),
    fontFamily = systemFont("title-medium-emphasized", FontWeight(MAIN_SWITCH_WEIGHT), FontVariation.Settings(
        FontVariation.weight(MAIN_SWITCH_WEIGHT),
        FontVariation.width(100f),
        FontVariation.grade(0),
        FontVariation.Setting("ROND", 100f),
        FontVariation.Setting("opsz", 16f),
    )),
)

private const val MAIN_SWITCH_WEIGHT = 550
private const val SmallTextSpacing = 0.0083f

private fun TextStyle.system(name: String, weight: FontWeight, spacing: Float = 0f) =
    copy(fontFamily = systemFont(name, weight), fontWeight = weight, letterSpacing = spacing.em)

/** Without variation settings the font keeps the ones that the system gave it. */
private fun systemFont(
    name: String,
    weight: FontWeight,
    variations: FontVariation.Settings = FontVariation.Settings(),
) = FontFamily(Font(DeviceFontFamilyName("variable-$name"), weight, FontStyle.Normal, variations))
