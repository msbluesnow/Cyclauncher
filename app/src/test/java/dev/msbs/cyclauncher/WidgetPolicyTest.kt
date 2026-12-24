package dev.msbs.cyclauncher

import dev.msbs.cyclauncher.widget.WidgetPolicy

/** JVM coverage for display changes and the preview memory budget. */
fun main() {
    var checks = 0
    fun expect(condition: Boolean) {
        check(condition) { "Widget policy assertion ${checks + 1} failed" }
        checks++
    }

    expect(WidgetPolicy.displayUpdate(36, 0, null) == null)
    expect(WidgetPolicy.displayUpdate(37, null, 0) == null)
    expect(WidgetPolicy.displayUpdate(37, -1, 0) == null)
    expect(WidgetPolicy.displayUpdate(37, 0, null) == 0)
    expect(WidgetPolicy.displayUpdate(37, 2, 0) == 2)
    expect(WidgetPolicy.displayUpdate(37, 2, 2) == null)
    expect(WidgetPolicy.PREVIEW_BYTES / WidgetPolicy.previewCost(360 * 360 * 4) == 16)
    expect(WidgetPolicy.PREVIEW_BYTES / WidgetPolicy.previewCost(1024) == 64)

    println("WidgetPolicyTest: PASSED ($checks assertions)")
}
