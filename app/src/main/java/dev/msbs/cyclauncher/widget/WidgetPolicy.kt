package dev.msbs.cyclauncher.widget

/** Account for bitmap allocations while retaining the old upper bound of 64 small previews. */
internal object WidgetPolicy {
    const val PREVIEW_BYTES = 8 * 1024 * 1024

    fun previewCost(allocationBytes: Int) = allocationBytes.coerceAtLeast(PREVIEW_BYTES / 64)

    /** Null means that no display update should be sent. Display 0 is a valid display. */
    fun displayUpdate(api: Int, display: Int?, previous: Int?): Int? =
        display?.takeIf { api >= 37 && it >= 0 && it != previous }
}

internal data class WidgetSize(val width: Int, val height: Int)

/** Tracks confirmed host options separately for each binding. */
internal class WidgetHostOptions {
    private var widgetId: Int? = null
    var display = WidgetOption<Int>()
        private set
    var size = WidgetOption<WidgetSize>()
        private set

    fun bind(id: Int) {
        if (id == widgetId) return
        widgetId = id
        display = WidgetOption()
        size = WidgetOption()
    }

    fun detach() {
        display = WidgetOption()
    }
}

/** Failed writes stay pending for a later host event. A draw alone never retries them. */
internal class WidgetOption<T : Any> {
    var applied: T? = null
        private set
    var pending: T? = null
        private set

    fun update(value: T, retry: Boolean = true, send: (T) -> Unit) {
        if (value == applied) return
        if (!retry && value == pending) return
        pending = value
        try {
            send(value)
            applied = value
            pending = null
        } catch (_: RuntimeException) {
            // The profile can become inaccessible between reading and writing its options.
            applied = null
        }
    }
}
