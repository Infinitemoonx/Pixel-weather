package com.pixel.meteo

import com.pixel.meteo.core.pixel.PixelIcons
import com.pixel.meteo.domain.model.LightPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelIconsTest {

    @Test
    fun `all 16x16 icons have valid dimensions and palette chars`() {
        assertTrue(PixelIcons.ICONS_16X16.size >= 36)
        for ((name, grid) in PixelIcons.ICONS_16X16) {
            assertEquals("Icon $name height", 16, grid.size)
            for ((rowIdx, row) in grid.withIndex()) {
                assertEquals("Icon $name row $rowIdx width", 16, row.length)
                for (ch in row) {
                    assertTrue(
                        "Icon $name invalid palette char '$ch'",
                        ch == '.' || PixelIcons.PALETTE.containsKey(ch)
                    )
                }
            }
        }
    }

    @Test
    fun `all 8x8 mini light icons cover all LightPhases`() {
        for (phase in LightPhase.entries) {
            val grid = PixelIcons.MINI_LIGHT_8X8[phase]
            assertTrue("Missing mini light icon for $phase", grid != null)
            assertEquals(8, grid!!.size)
            for (row in grid) {
                assertEquals(8, row.length)
                for (ch in row) {
                    assertTrue(ch == '.' || PixelIcons.PALETTE.containsKey(ch))
                }
            }
        }
    }
}
