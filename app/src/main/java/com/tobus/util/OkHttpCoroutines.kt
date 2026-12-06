package com.tobus.util

import java.io.IOException
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response

/**
 * Executes this OkHttp [Call] asynchronously and cancels the underlying network call immediately
 * when the enclosing coroutine is cancelled (e.g. `withTimeoutOrNull` or lifecycle disposal).
 */
internal suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
    val responseRef = AtomicReference<Response?>(null)
    cont.invokeOnCancellation {
        runCatching { cancel() }
        runCatching { responseRef.getAndSet(null)?.close() }
    }
    enqueue(
        object : Callback {
            override fun onResponse(call: Call, response: Response) {
                if (!cont.isActive) {
                    runCatching { response.close() }
                    return
                }
                responseRef.set(response)
                cont.resumeWith(Result.success(response))
                if (cont.isCancelled) {
                    runCatching { responseRef.getAndSet(null)?.close() }
                } else {
                    responseRef.set(null)
                }
            }

            override fun onFailure(call: Call, e: IOException) {
                if (cont.isCancelled || !cont.isActive) return
                cont.resumeWithException(e)
            }
        },
    )
}
