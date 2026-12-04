package com.bbnss.purecrypto2.data.provider.extra

import com.bbnss.purecrypto2.core.net.HttpJson
import com.bbnss.purecrypto2.core.net.ProviderException
import com.bbnss.purecrypto2.domain.model.BtcFees
import com.bbnss.purecrypto2.domain.model.FearGreed
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Crypto Fear & Greed Index by alternative.me (attribution required). */
class AlternativeMeFearGreed(
    private val http: HttpJson,
    private val baseUrl: HttpUrl = "https://api.alternative.me/".toHttpUrl(),
) {
    suspend fun latest(days: Int = 8): FearGreed {
        val url = baseUrl.newBuilder().addPathSegment("fng").addPathSegment("")
            .addQueryParameter("limit", days.toString()).build()
        val values = http.get(url, FngDto.serializer()).data.mapNotNull { item ->
            val v = item.value.toIntOrNull() ?: return@mapNotNull null
            v to ((item.timestamp.toLongOrNull() ?: 0L) * 1000)
        }
        val (value, timestamp) = values.firstOrNull() ?: throw ProviderException.InvalidData("empty fear & greed")
        return FearGreed(value = value, timestamp = timestamp, history = values.drop(1).map { it.first })
    }
}

/** Recommended Bitcoin fees from mempool.space. */
class MempoolFees(
    private val http: HttpJson,
    private val baseUrl: HttpUrl = "https://mempool.space/api/".toHttpUrl(),
) {
    suspend fun recommended(): BtcFees {
        val dto = http.get(baseUrl.newBuilder().addPathSegments("v1/fees/recommended").build(), FeesDto.serializer())
        return BtcFees(fastest = dto.fastestFee, halfHour = dto.halfHourFee, hour = dto.hourFee, economy = dto.economyFee)
    }
}

@Serializable
internal class FngDto(val data: List<FngItem> = emptyList())

@Serializable
internal class FngItem(val value: String, val timestamp: String = "0")

@Serializable
internal class FeesDto(
    val fastestFee: Int,
    val halfHourFee: Int,
    val hourFee: Int,
    val economyFee: Int,
)
