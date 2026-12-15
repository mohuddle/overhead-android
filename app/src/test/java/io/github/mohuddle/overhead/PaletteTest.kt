package io.github.mohuddle.overhead

import org.junit.Assert.assertEquals
import org.junit.Test

class PaletteTest {
    @Test fun studioAndSkyHexes() {
        assertEquals(0xFF12141B, Palette.Ink)
        assertEquals(0xFF1D2029, Palette.Graphite)
        assertEquals(0xFF2C303C, Palette.Slate)
        assertEquals(0xFF8D919B, Palette.Concrete)
        assertEquals(0xFFA4A9B4, Palette.ConcreteBright)
        assertEquals(0xFF5E6470, Palette.ConcreteDeep)
        assertEquals(0xFFF4F2ED, Palette.Limestone)
        assertEquals(0xFFE6E1D7, Palette.Travertine)
        assertEquals(0xFFEE9A5B, Palette.Copper)
        assertEquals(0xFFD9783A, Palette.CopperDeep)
        assertEquals(0xFFF8E2D0, Palette.CopperMist)
        assertEquals(0xFF4A2A12, Palette.CopperInk)
        assertEquals(0xFF2F6FE4, Palette.Sky)
        assertEquals(0xFF7AABFF, Palette.SkyBright)
        assertEquals(0xFF1C4EAE, Palette.SkyDeep)
        assertEquals(0xFF0E2A5C, Palette.SkyInk)
        assertEquals(0xFFD6E4FB, Palette.SkyMist)
        assertEquals(0xFFB42318, Palette.Error)
        assertEquals(0xFFF97066, Palette.ErrorBright)
    }

    @Test fun darkErrorMeetsWcagAaOnInk() {
        val ratio = contrastRatio(Palette.ErrorBright, Palette.Ink)
        org.junit.Assert.assertTrue("Expected >= 4.5 contrast ratio, was $ratio", ratio >= 4.5)
    }

    @Test fun darkOnSurfaceVariantMeetsWcagAaOnSlate() {
        val ratio = contrastRatio(Palette.ConcreteBright, Palette.Slate)
        org.junit.Assert.assertTrue("Expected >= 4.5 contrast ratio, was $ratio", ratio >= 4.5)
    }

    private fun contrastRatio(a: Long, b: Long): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        val lighter = maxOf(la, lb)
        val darker = minOf(la, lb)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(argb: Long): Double {
        fun channel(shift: Int): Double {
            val srgb = ((argb shr shift) and 0xFF) / 255.0
            return if (srgb <= 0.03928) srgb / 12.92 else Math.pow((srgb + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }
}
