package com.example.util

import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive

/**
 * Executes a suspending [block] catching non-cancellation failures while strictly preserving
 * structured concurrency and `withTimeoutOrNull` cancellation of the current coroutine.
 *
 * If a [CancellationException] originates from an upstream shared `Deferred` while the
 * current coroutine is still active, `coroutineContext.ensureActive()` succeeds and returns
 * `Result.failure`, allowing callers to fall back cleanly without aborting an active scope.
 */
internal suspend inline fun <R> runSuspendCatching(block: () -> R): Result<R> {
    return try {
        Result.success(block())
    } catch (c: CancellationException) {
        coroutineContext.ensureActive()
        Result.failure(c)
    } catch (t: Throwable) {
        Result.failure(t)
    }
}
