package dev.msbs.cyclauncher.widget

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Shares one discovery per generation. Invalidation replaces the catalog, including pending work. */
internal class WidgetCatalog<T : Any>(private val discover: suspend () -> T) {
    private val mutex = Mutex()
    private var cached: T? = null

    suspend fun get(): T = mutex.withLock {
        cached ?: discover().also { cached = it }
    }
}
