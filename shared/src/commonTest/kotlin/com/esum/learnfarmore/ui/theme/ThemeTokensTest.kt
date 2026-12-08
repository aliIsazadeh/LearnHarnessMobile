package com.esum.learnfarmore.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.esum.learnfarmore.data.NormalAccentColor
import com.esum.learnfarmore.data.ThemeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ThemeTokensTest {

    @Test
    fun verifyLightAndDarkColors() {
        assertNotEquals(LearnHarnessLightColors.background, LearnHarnessLightColors.surface)
        assertNotEquals(LearnHarnessDarkColors.background, LearnHarnessDarkColors.surface)

        assertNotEquals(Color.Transparent, LearnHarnessLightColors.primary)
        assertNotEquals(Color.Transparent, LearnHarnessLightColors.tertiary)
        assertNotEquals(Color.Transparent, LearnHarnessLightColors.error)

        assertNotEquals(Color.Transparent, LearnHarnessDarkColors.primary)
        assertNotEquals(Color.Transparent, LearnHarnessDarkColors.tertiary)
        assertNotEquals(Color.Transparent, LearnHarnessDarkColors.error)

        assertNotEquals(LearnHarnessLightColors.primary, LearnHarnessLightColors.onPrimary)
        assertNotEquals(LearnHarnessLightColors.surface, LearnHarnessLightColors.onSurface)

        assertNotEquals(LearnHarnessDarkColors.primary, LearnHarnessDarkColors.onPrimary)
        assertNotEquals(LearnHarnessDarkColors.surface, LearnHarnessDarkColors.onSurface)
    }

    @Test
    fun verifyShapes() {
        assertEquals(RoundedCornerShape(16.dp), LearnHarnessShapes.medium)
    }

    @Test
    fun verifyTypography() {
        assertEquals(15f, LearnHarnessTypography.bodyLarge.fontSize.value)
        assertEquals(14f, LearnHarnessTypography.bodyMedium.fontSize.value)
        assertEquals(12f, LearnHarnessTypography.bodySmall.fontSize.value)
        assertTrue(learnHarnessTypography(1.15f).bodyMedium.fontSize.value > LearnHarnessTypography.bodyMedium.fontSize.value)
        assertTrue(learnHarnessTypography(0.9f).bodyMedium.fontSize.value < LearnHarnessTypography.bodyMedium.fontSize.value)
        assertEquals(FontFamily.Monospace, learnHarnessTypography(style = ThemeStyle.SCI_FI).labelLarge.fontFamily)
        assertEquals(FontWeight.Bold, learnHarnessTypography(style = ThemeStyle.HIGH_CONTRAST).titleSmall.fontWeight)
    }

    @Test
    fun verifyAllThemeStylesHaveValidLightAndDarkSchemes() {
        for (style in ThemeStyle.entries) {
            val light = learnHarnessColorScheme(style = style, darkTheme = false)
            val dark = learnHarnessColorScheme(style = style, darkTheme = true)

            assertNotEquals(light.primary, light.onPrimary, "Light primary == onPrimary for $style")
            assertNotEquals(light.surface, light.onSurface, "Light surface == onSurface for $style")
            assertNotEquals(dark.primary, dark.onPrimary, "Dark primary == onPrimary for $style")
            assertNotEquals(dark.surface, dark.onSurface, "Dark surface == onSurface for $style")
            assertNotEquals(light.background, dark.background, "Light and dark background match for $style")
        }
    }

    @Test
    fun verifyNormalAccentColorsProduceDistinctSchemes() {
        assertEquals(LearnHarnessLightColors, normalLightColorScheme(NormalAccentColor.ROASTED_PECAN))
        assertEquals(LearnHarnessDarkColors, normalDarkColorScheme(NormalAccentColor.ROASTED_PECAN))

        val lightPrimaries = NormalAccentColor.entries.map { normalLightColorScheme(it).primary }.toSet()
        assertEquals(NormalAccentColor.entries.size, lightPrimaries.size)
    }

    @Test
    fun verifyShapesAdaptPerThemeStyle() {
        assertEquals(RoundedCornerShape(8.dp), learnHarnessShapes(ThemeStyle.SCI_FI).medium)
        assertEquals(RoundedCornerShape(8.dp), learnHarnessShapes(ThemeStyle.HIGH_CONTRAST).medium)
        assertEquals(RoundedCornerShape(16.dp), learnHarnessShapes(ThemeStyle.NORMAL).medium)
    }
}
