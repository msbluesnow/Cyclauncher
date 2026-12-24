package dev.msbs.cyclauncher.model

import dev.msbs.cyclauncher.HandSide

/** Physical finger travel from the center of Home, independent of text direction. */
internal enum class HighlightSwipe(private val sign: Int) {
    LEFT(-1), RIGHT(1);

    fun matches(deltaX: Float, threshold: Float) = deltaX * sign > threshold

    companion object {
        const val INVERTED_KEY = "invert_highlights_swipe"

        fun forHand(hand: HandSide, inverted: Boolean) =
            if ((hand == HandSide.RIGHT) != inverted) RIGHT else LEFT
    }
}
