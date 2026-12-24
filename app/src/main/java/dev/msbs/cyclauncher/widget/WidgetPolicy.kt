package dev.msbs.cyclauncher.widget

/** Account for bitmap allocations while retaining the old upper bound of 64 small previews. */
internal object WidgetPolicy {
    const val PREVIEW_BYTES = 8 * 1024 * 1024

    fun previewCost(allocationBytes: Int) = allocationBytes.coerceAtLeast(PREVIEW_BYTES / 64)

    /** Null means that no display update should be sent. Display 0 is a valid display. */
    fun displayUpdate(api: Int, display: Int?, previous: Int?): Int? =
        display?.takeIf { api >= 37 && it >= 0 && it != previous }
}
