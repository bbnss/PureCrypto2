package com.bbnss.purecrypto2.core

import kotlin.coroutines.cancellation.CancellationException

/**
 * Runs [block] and returns null on failure, like runCatching, but never swallows coroutine
 * cancellation (which runCatching does, keeping cancelled work alive).
 */
inline fun <T> attempt(block: () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}
