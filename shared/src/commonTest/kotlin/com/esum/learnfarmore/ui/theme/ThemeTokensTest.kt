package com.esum.learnfarmore.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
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
    }
}
