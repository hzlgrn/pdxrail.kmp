package com.hzlgrn.pdxrail.data.help

/**
 * How a rail line is painted. [colors] is drawn base-first: index 0 solid,
 * each later color drawn as an overlay dashed with [dashes] at the same index.
 * Colors are ARGB longs so the registry stays free of UI-framework types.
 */
data class LinePaint(val colors: List<Long>, val dashes: List<List<Int>>)

/**
 * The single owner of "how each line code from pdxrail.db is painted".
 * Adding or repainting a line is a one-line table entry here.
 * Codes not listed (e.g. AUX) render with [DEFAULT] — the old `else -> Basic` behavior.
 */
object LineStyles {

    // Colors previously hard-coded in PdxRailMap.kt.
    const val BLUE = 0xFF0069AA
    const val GREEN = 0xFF008752
    const val ORANGE = 0xFFD15F27
    const val RED = 0xFFD11242
    const val YELLOW = 0xFFFFC425
    const val WES = 0xFF231F20
    const val SC_A = 0xFFDD288E
    const val SC_B = 0xFF0091B2
    const val SC_NS = 0xFF8CC63E

    val DEFAULT = LinePaint(listOf(0xFF808080), emptyList()) // old Line.Basic gray

    private val DUAL = listOf(listOf(4, 4))
    private val TRIPLE = listOf(listOf(6, 3), listOf(3, 6))
    private val QUAD = listOf(listOf(6, 2), listOf(4, 4), listOf(2, 6))

    private fun solid(color: Long) = LinePaint(listOf(color), emptyList())

    val LINE_STYLES: Map<String, LinePaint> = mapOf(
        "B" to solid(BLUE),
        "G" to solid(GREEN),
        "O" to solid(ORANGE),
        "R" to solid(RED),
        "Y" to solid(YELLOW),
        "WES" to solid(WES),
        "AL" to solid(SC_A),
        "BL" to solid(SC_B),
        "NS" to solid(SC_NS),
        "BG" to LinePaint(listOf(BLUE, GREEN), DUAL),
        "BR" to LinePaint(listOf(BLUE, RED), DUAL),
        "GO" to LinePaint(listOf(GREEN, ORANGE), DUAL),
        "GY" to LinePaint(listOf(GREEN, YELLOW), DUAL),
        "AL/BL" to LinePaint(listOf(SC_A, SC_B), DUAL),
        "NS/AL" to LinePaint(listOf(SC_NS, SC_A), DUAL),
        "NS/BL" to LinePaint(listOf(SC_NS, SC_B), DUAL),
        "BGR" to LinePaint(listOf(BLUE, GREEN, RED), TRIPLE),
        "NS/AL/BL" to LinePaint(listOf(SC_NS, SC_A, SC_B), TRIPLE),
        "O/AL/BL" to LinePaint(listOf(ORANGE, SC_A, SC_B), TRIPLE),
        "BGRY" to LinePaint(listOf(BLUE, GREEN, RED, YELLOW), QUAD),
    )

    fun paint(code: String?): LinePaint = LINE_STYLES[code] ?: DEFAULT
}
