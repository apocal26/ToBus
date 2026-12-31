package com.tobus.util

import com.tobus.core.runSuspendCatching
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SuspendCatchingTest {

    @Test
    fun returnsSuccessWhenSuspendingBlockCompletes() = runTest {
        val result = runSuspendCatching {
            delay(10L)
            "ok"
        }
        assertTrue(result.isSuccess)
        assertEquals("ok", result.getOrNull())
    }

    @Test
    fun capturesNonCancellationExceptionsIntoFailure() = runTest {
        val result = runSuspendCatching<String> {
            delay(10L)
            throw IOException("network error")
        }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IOException)
        assertEquals("fallback", result.getOrDefault("fallback"))
    }

    @Test
    fun propagatesCurrentCoroutineCancellationAndTimeoutCancellation() = runTest {
        var reachedAfterBlock = false
        val job = launch {
            runSuspendCatching {
                delay(10_000L)
            }
            reachedAfterBlock = true
        }
        delay(50L)
        job.cancel()
        job.join()
        assertFalse("Expected cancellation to abort runSuspendCatching", reachedAfterBlock)

        var timeoutReachedAfter = false
        val timedOut = withTimeoutOrNull(25L) {
            runSuspendCatching {
                delay(5_000L)
                "never"
            }.getOrNull().also {
                timeoutReachedAfter = true
            }
        }
        assertNull(timedOut)
        assertFalse("Expected withTimeoutOrNull cancellation not to be swallowed", timeoutReachedAfter)
    }

    @Test
    fun returnsFailureWhenAwaitingExternallyCancelledDeferredWhileCallerRemainsActive() = runTest {
        val externalDeferred = CompletableDeferred<String>()
        externalDeferred.cancel(CancellationException("upstream cancelled"))

        val callerResult = async {
            val res = runSuspendCatching {
                externalDeferred.await()
            }
            assertTrue(res.isFailure)
            assertTrue(res.exceptionOrNull() is CancellationException)
            res.getOrDefault("recovered")
        }

        assertEquals("recovered", callerResult.await())
    }
}
