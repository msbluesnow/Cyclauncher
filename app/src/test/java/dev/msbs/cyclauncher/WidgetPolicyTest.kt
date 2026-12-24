package dev.msbs.cyclauncher

import dev.msbs.cyclauncher.widget.WidgetHostOptions
import dev.msbs.cyclauncher.widget.WidgetPolicy
import dev.msbs.cyclauncher.widget.WidgetSize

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

    val host = WidgetHostOptions()
    host.bind(10)
    val displays = mutableListOf<Int>()
    val sizes = mutableListOf<WidgetSize>()
    val size = WidgetSize(180, 90)
    var profileAvailable = false
    fun render(api: Int, display: Int, retry: Boolean) {
        WidgetPolicy.displayUpdate(api, display, host.display.applied)?.let { id ->
            host.display.update(id, retry) {
                displays += it
                check(profileAvailable)
            }
        }
        host.size.update(size, retry) {
            sizes += it
            check(profileAvailable)
        }
    }

    render(37, 0, retry = true)
    repeat(100) { render(37, 0, retry = false) }
    expect(displays == listOf(0) && sizes == listOf(size))
    expect(host.display.applied == null && host.size.pending == size)

    profileAvailable = true
    render(37, 0, retry = true)
    host.bind(10)
    repeat(100) { render(37, 0, retry = true) }
    expect(displays == listOf(0, 0) && sizes == listOf(size, size))

    render(37, 2, retry = false)
    render(37, 0, retry = false)
    expect(displays == listOf(0, 0, 2, 0) && sizes.size == 2)

    host.bind(11)
    render(37, 0, retry = true)
    expect(displays.size == 5 && sizes.size == 3)
    host.detach()
    render(36, 0, retry = true)
    repeat(100) { render(36, 2, retry = true) }
    expect(displays.size == 5 && sizes.size == 3)
    render(37, 0, retry = true)
    expect(displays.size == 6 && sizes.size == 3)

    println("WidgetPolicyTest: PASSED ($checks assertions)")
}
