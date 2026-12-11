package com.hzlgrn.pdxrail.data.help

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class LineStylesTest {

    // Every distinct `line` code in the bundled pdxrail.db
    // (SELECT DISTINCT line FROM railsystem_rail_line, verified 2026-12-11).
    // AUX has no paint of its own and must fall back to the default (gray),
    // matching the old `else -> Line.Basic` behavior.
    private val dbCodes = setOf(
        "AL", "AL/BL", "AUX", "B", "BG", "BGR", "BGRY", "BL", "BR", "G", "GO", "GY",
        "NS", "NS/AL", "NS/AL/BL", "NS/BL", "O", "O/AL/BL", "R", "WES", "Y",
    )

    @Test
    fun everyBundledDbCodeGetsAPaint() {
        for (code in dbCodes) {
            val paint = LineStyles.paint(code)
            assertTrue(paint.colors.isNotEmpty(), "$code has no colors")
            assertEquals(
                paint.colors.size - 1, paint.dashes.size,
                "$code: each color beyond the base needs one dash pattern",
            )
        }
    }

    @Test
    fun unknownAndAuxCodesFallBackToDefaultGray() {
        assertEquals(LineStyles.DEFAULT, LineStyles.paint("AUX"))
        assertEquals(LineStyles.DEFAULT, LineStyles.paint("no-such-line"))
        assertEquals(LineStyles.DEFAULT, LineStyles.paint(null))
    }

    @Test
    fun knownCodesHaveExplicitPaints() {
        for (code in dbCodes - "AUX") {
            assertNotEquals(LineStyles.DEFAULT, LineStyles.paint(code), "$code lost its paint")
        }
    }

    @Test
    fun dashPatternsMatchHistoricalRendering() {
        assertEquals(listOf(LineStyles.BLUE, LineStyles.GREEN), LineStyles.paint("BG").colors)
        assertEquals(listOf(listOf(4, 4)), LineStyles.paint("BG").dashes)
        assertEquals(
            listOf(LineStyles.BLUE, LineStyles.GREEN, LineStyles.RED),
            LineStyles.paint("BGR").colors,
        )
        assertEquals(listOf(listOf(6, 3), listOf(3, 6)), LineStyles.paint("BGR").dashes)
        assertEquals(
            listOf(LineStyles.BLUE, LineStyles.GREEN, LineStyles.RED, LineStyles.YELLOW),
            LineStyles.paint("BGRY").colors,
        )
        assertEquals(listOf(listOf(6, 2), listOf(4, 4), listOf(2, 6)), LineStyles.paint("BGRY").dashes)
        assertEquals(listOf(LineStyles.SC_NS, LineStyles.SC_A, LineStyles.SC_B), LineStyles.paint("NS/AL/BL").colors)
        assertEquals(listOf(LineStyles.ORANGE, LineStyles.SC_A, LineStyles.SC_B), LineStyles.paint("O/AL/BL").colors)
        assertEquals(listOf(LineStyles.BLUE), LineStyles.paint("B").colors)
        assertEquals(emptyList(), LineStyles.paint("B").dashes)
    }
}
