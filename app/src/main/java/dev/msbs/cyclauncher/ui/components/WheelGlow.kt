package dev.msbs.cyclauncher.ui.components

import kotlin.math.abs

/** Only the nearest letter needs the fractional position. At a half step neither letter glows. */
internal inline fun wheelGlowAlpha(
    index: Int,
    hasSelection: Boolean,
    activeIndex: () -> Int,
    floatIndex: () -> Float
): Float {
    if (!hasSelection || activeIndex() != index) return 0f
    val distance = abs(floatIndex() - index).let { if (it > 13.5f) 27f - it else it }
    return (1f - distance * 2f).coerceIn(0f, 1f)
}
