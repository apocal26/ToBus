package com.tobus.util

import java.io.IOException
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
    cont.invokeOnCancellation {
        runCatching { cancel() }
    }
    enqueue(
        object : Callback {
            override fun onResponse(call: Call, response: Response) {
                cont.resume(response) { _, res, _ ->
                    runCatching { res.close() }
                }
            }

            override fun onFailure(call: Call, e: IOException) {
                if (cont.isCancelled || !cont.isActive) return
                cont.resumeWithException(e)
            }
        },
    )
}
