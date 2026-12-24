package dev.msbs.cyclauncher

import dev.msbs.cyclauncher.data.ImportPreviewLoader
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Complete a slow provider read or error after replacement, dismissal or Home. */
fun main() = runBlocking {
    var checks = 0
    withTimeout(10_000) {
        val loader = ImportPreviewLoader(this)
        for (replace in listOf(false, true)) {
            for (fail in listOf(false, true)) {
                val started = CompletableDeferred<Unit>()
                val release = CountDownLatch(1)
                val callbacks = mutableListOf<String>()
                loader.load({
                    started.complete(Unit)
                    check(release.await(5, TimeUnit.SECONDS))
                    if (fail) error("old error")
                    "old preview"
                }, { callbacks.add(it) }, { callbacks.add("old error") })
                started.await()
                try {
                    if (replace) {
                        val ready = CompletableDeferred<Unit>()
                        loader.load({ "new preview" }, { callbacks.add(it); ready.complete(Unit) }, { throw it })
                        ready.await()
                    } else {
                        loader.cancel()
                    }
                } finally {
                    release.countDown()
                }
                coroutineContext.job.children.toList().joinAll()
                check(callbacks == if (replace) listOf("new preview") else emptyList<String>())
                checks++
            }
        }
        val error = CompletableDeferred<String?>()
        loader.load({ error("current") }, { error("unexpected success") }, { error.complete(it.message) })
        check(error.await() == "current")
        checks++
    }
    println("ImportPreviewTest: PASSED ($checks assertions)")
}
