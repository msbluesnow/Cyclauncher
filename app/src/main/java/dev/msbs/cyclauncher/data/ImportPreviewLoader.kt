package dev.msbs.cyclauncher.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One confirmation dialog at a time. Call load and cancel on the scope's UI thread. */
internal class ImportPreviewLoader(private val scope: CoroutineScope) {
    private var pending: Job? = null

    fun cancel() {
        pending?.cancel()
        pending = null
    }

    fun <T> load(read: () -> T, publish: (T) -> Unit, onFailure: (Exception) -> Unit) {
        cancel()
        pending = scope.launch {
            val result = try {
                withContext(Dispatchers.IO) { read() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A blocking provider can fail even after the caller cancelled the read.
                ensureActive()
                onFailure(e)
                return@launch
            }
            publish(result)
        }
    }
}
