package dev.msbs.cyclauncher

import dev.msbs.cyclauncher.ui.components.wheelGlowAlpha
import kotlin.math.abs
import kotlin.math.roundToInt

/** Compare full wheel sweeps against the previous draw formula, including ties and the Z/# seam. */
fun main() {
    val selections = booleanArrayOf(false, true)
    repeat(5) {
        var before = 0
        var after = 0
        for (tick in -54 * 256 until 54 * 256) {
            val offset = tick / 256f
            val position = (((offset % 27) + 27) % 27).coerceIn(0f, 27 - 0.0001f)
            val active = position.roundToInt() % 27
            for (selected in selections) {
                for (index in 0 until 27) {
                    val distance = if (selected) {
                        before++
                        abs(position - index).let { if (it > 13.5f) 27f - it else it }
                    } else Float.POSITIVE_INFINITY
                    val expected = (1f - distance * 2f).coerceIn(0f, 1f)
                    val actual = wheelGlowAlpha(index, selected, { active }) {
                        after++
                        position
                    }
                    check(actual.toBits() == expected.toBits() && (actual > 0f) == (distance < 0.5f)) {
                        "Unexpected glow at offset=$offset, index=$index, selected=$selected"
                    }
                }
            }
        }
        check(before == 746_496 && after == 27_648) { "Distance counts: $before -> $after" }
    }
    println("WheelGlowTest: PASSED (5 sweeps, 746496 -> 27648 glow distance calculations per sweep)")
}
