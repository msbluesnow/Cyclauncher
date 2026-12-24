package dev.msbs.cyclauncher

import dev.msbs.cyclauncher.widget.WidgetCatalog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** A query started before profile lock must never refill the active widget catalog. */
fun main() = runBlocking {
    withTimeout(5_000) {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val unlocked = WidgetCatalog {
            started.complete(Unit)
            finish.await()
            listOf("personal", "secondary")
        }
        val oldRead = async { unlocked.get() }
        started.await()
        var loads = 0
        val locked = WidgetCatalog {
            loads++
            listOf("personal")
        }
        check(locked.get() == listOf("personal"))
        finish.complete(Unit)
        check(oldRead.await().size == 2)
        repeat(100) { check(locked.get() == listOf("personal")) }
        check(loads == 1)
    }
    println("WidgetCatalogTest: PASSED (103 assertions)")
}
