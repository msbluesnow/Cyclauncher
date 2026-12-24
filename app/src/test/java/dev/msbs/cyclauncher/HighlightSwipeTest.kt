package dev.msbs.cyclauncher

import dev.msbs.cyclauncher.model.HighlightSwipe

/** A change of hand mirrors only the physical direction used to open Highlights. */
fun main() {
    val cases = listOf(
        Triple(HandSide.LEFT, false, HighlightSwipe.LEFT),
        Triple(HandSide.RIGHT, false, HighlightSwipe.RIGHT),
        Triple(HandSide.LEFT, true, HighlightSwipe.RIGHT),
        Triple(HandSide.RIGHT, true, HighlightSwipe.LEFT)
    )
    var checks = 0
    for ((hand, inverted, expected) in cases) {
        val swipe = HighlightSwipe.forHand(hand, inverted)
        fun expect(condition: Boolean) {
            check(condition) { "Unexpected Highlights swipe for $hand, inverted=$inverted" }
            checks++
        }
        expect(swipe == expected)
        expect(!swipe.matches(0f, 55f))
        expect(!swipe.matches(-55f, 55f))
        expect(!swipe.matches(55f, 55f))
        expect(swipe.matches(-56f, 55f) == (expected == HighlightSwipe.LEFT))
        expect(swipe.matches(56f, 55f) == (expected == HighlightSwipe.RIGHT))
        expect(HighlightSwipe.forHand(hand, !inverted) != swipe)
    }
    println("HighlightSwipeTest: PASSED ($checks assertions)")
}
