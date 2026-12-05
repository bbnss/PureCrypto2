package com.bbnss.purecrypto2.data.repository

import com.bbnss.purecrypto2.core.net.ProviderException
import com.bbnss.purecrypto2.core.time.Clock
import com.bbnss.purecrypto2.domain.model.ProviderId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException

/** Why a provider last failed. Kept as data, not text, so the screens can say it in the user's language. */
sealed interface ProviderError {
    data object RateLimited : ProviderError
    data class Http(val code: Int) : ProviderError
    data object InvalidData : ProviderError
    /** Answered with data older than allowed, e.g. a frozen feed. */
    data object Stale : ProviderError
    data object Network : ProviderError
    /** Its prices disagree grossly with another source's. */
    data class Disagrees(val diffPercent: Double, val other: ProviderId) : ProviderError
    data object Other : ProviderError
}

/** In-memory health of each provider: failures put it in a cool-down so we stop hammering it. */
class ProviderHealth(private val clock: Clock = Clock.System) {

    data class State(
        val consecutiveFailures: Int = 0,
        val cooldownUntil: Long = 0,
        val lastError: ProviderError? = null,
        val lastFailureAt: Long? = null,
        val lastSuccessAt: Long? = null,
    )

    private val _states = MutableStateFlow<Map<ProviderId, State>>(emptyMap())
    val states: StateFlow<Map<ProviderId, State>> = _states.asStateFlow()

    fun state(id: ProviderId): State = _states.value[id] ?: State()

    fun isAvailable(id: ProviderId): Boolean = clock.now() >= state(id).cooldownUntil

    fun recordSuccess(id: ProviderId) = _states.update {
        it + (id to State(lastSuccessAt = clock.now(), lastFailureAt = state(id).lastFailureAt))
    }

    fun recordFailure(id: ProviderId, error: Throwable) = _states.update { map ->
        val previous = map[id] ?: State()
        val failures = previous.consecutiveFailures + 1
        val now = clock.now()
        val cooldown = when (error) {
            is ProviderException.RateLimited -> (error.retryAfterSeconds ?: 60L) * 1000
            is ProviderException.Stale -> 15 * 60_000L
            is ProviderException.Unsupported -> 0L
            else -> backoff(failures)
        }
        map + (id to previous.copy(
            consecutiveFailures = failures,
            cooldownUntil = now + cooldown,
            lastError = classify(error),
            lastFailureAt = now,
        ))
    }

    /** Puts a provider aside for a while, e.g. when its prices disagree grossly with others. */
    fun suspend(id: ProviderId, millis: Long, reason: ProviderError) = _states.update { map ->
        val previous = map[id] ?: State()
        map + (id to previous.copy(cooldownUntil = clock.now() + millis, lastError = reason, lastFailureAt = clock.now()))
    }

    companion object {
        /** 30 s, 1 min, 2 min, 4 min… capped at 15 min. */
        fun backoff(failures: Int): Long = (30_000L shl (failures - 1).coerceIn(0, 5)).coerceAtMost(15 * 60_000L)

        fun classify(error: Throwable): ProviderError = when (error) {
            is ProviderException.RateLimited -> ProviderError.RateLimited
            is ProviderException.Http -> ProviderError.Http(error.code)
            is ProviderException.InvalidData -> ProviderError.InvalidData
            is ProviderException.Stale -> ProviderError.Stale
            is ProviderException.Unsupported -> ProviderError.Other
            is IOException -> ProviderError.Network
            else -> ProviderError.Other
        }

        /** Technical description, for logs and the stored status. */
        fun describe(error: Throwable): String = when (error) {
            is ProviderException -> error.message ?: error.javaClass.simpleName
            is IOException -> "network: ${error.message ?: error.javaClass.simpleName}"
            else -> error.javaClass.simpleName
        }
    }
}
