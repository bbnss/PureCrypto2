package com.bbnss.purecrypto2.core.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Errors a data provider can raise. All are [IOException]s so callers can treat them uniformly. */
sealed class ProviderException(message: String, cause: Throwable? = null) : IOException(message, cause) {
    /** HTTP 429 or a provider-specific "limit reached" answer. */
    class RateLimited(val retryAfterSeconds: Long?) : ProviderException("rate limited (retry after ${retryAfterSeconds ?: "?"}s)")
    class Http(val code: Int) : ProviderException("HTTP $code")
    class InvalidData(reason: String, cause: Throwable? = null) : ProviderException("invalid data: $reason", cause)
    /** The provider answered, but with data older than allowed (e.g. a frozen feed). */
    class Stale(val ageMillis: Long) : ProviderException("stale data (${ageMillis / 60_000} min old)")
    class Unsupported(what: String) : ProviderException("unsupported: $what")
}

val AppJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    explicitNulls = false
}

/** Minimal suspend JSON-over-HTTP helper on top of OkHttp. */
class HttpJson(private val client: OkHttpClient, private val json: Json = AppJson) {

    suspend fun <T> get(
        url: HttpUrl,
        deserializer: DeserializationStrategy<T>,
        headers: Map<String, String> = emptyMap(),
    ): T {
        val body = fetch(url, headers)
        return withContext(Dispatchers.Default) {
            try {
                json.decodeFromString(deserializer, body)
            } catch (e: SerializationException) {
                throw ProviderException.InvalidData("unexpected JSON from ${url.host}", e)
            } catch (e: IllegalArgumentException) {
                throw ProviderException.InvalidData("unexpected JSON from ${url.host}", e)
            }
        }
    }

    suspend fun element(url: HttpUrl, headers: Map<String, String> = emptyMap()): JsonElement =
        get(url, JsonElement.serializer(), headers)

    private suspend fun fetch(url: HttpUrl, headers: Map<String, String>): String {
        val request = Request.Builder().url(url).apply {
            headers.forEach { (k, v) -> header(k, v) }
        }.build()
        return client.newCall(request).await().use { response ->
            when {
                response.code == 429 -> throw ProviderException.RateLimited(retryAfter(response))
                !response.isSuccessful -> throw ProviderException.Http(response.code)
            }
            withContext(Dispatchers.IO) { response.body.string() }
        }
    }

    private fun retryAfter(response: Response): Long? =
        response.header("Retry-After")?.trim()?.toLongOrNull()?.coerceIn(1, 3600)
}

/** Suspends until the call completes; cancels the HTTP call if the coroutine is cancelled. */
suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            cont.resume(response) { _, r, _ -> r.close() }
        }

        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }
    })
    cont.invokeOnCancellation { cancel() }
}
