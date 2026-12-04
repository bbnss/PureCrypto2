package com.bbnss.purecrypto2.data.local.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Latest known quote of a coin in one currency. */
@Entity(tableName = "market_coins", primaryKeys = ["currency", "id"], indices = [Index("id")])
data class MarketCoinEntity(
    val currency: String,
    val id: String,
    val symbol: String,
    val name: String,
    val imageUrl: String?,
    val rank: Int?,
    val price: Double,
    val marketCap: Double?,
    val volume24h: Double?,
    val change1h: Double?,
    val change24h: Double?,
    val change7d: Double?,
    val high24h: Double?,
    val low24h: Double?,
    val circulatingSupply: Double?,
    val totalSupply: Double?,
    val maxSupply: Double?,
    val ath: Double?,
    val athChangePct: Double?,
    /** Provider timestamp of the quote. */
    val lastUpdated: Long?,
    val source: String,
    /** When we downloaded it. */
    val fetchedAt: Long,
    /** Part of the market list (as opposed to a coin kept only because it is tracked). */
    val inTopList: Boolean,
    val listPosition: Int,
)

@Entity(tableName = "sparklines", primaryKeys = ["currency", "id"])
data class SparklineEntity(
    val currency: String,
    val id: String,
    /** Comma-separated prices, oldest first. */
    val points: String,
    val fetchedAt: Long,
)

@Entity(tableName = "market_status")
data class MarketStatusEntity(
    @PrimaryKey val currency: String,
    val source: String?,
    val fetchedAt: Long?,
    val dataTimestamp: Long?,
    val lastError: String?,
    val lastAttemptAt: Long?,
    val allSourcesFailed: Boolean,
    val divergenceSource: String?,
    val divergencePct: Double?,
    val divergenceCheckedAt: Long?,
    val sparklineFetchedAt: Long?,
    val loadedPages: Int,
    val partial: Boolean,
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val id: String,
    val symbol: String,
    val name: String,
    val imageUrl: String?,
    val position: Int,
    val addedAt: Long,
)

@Entity(tableName = "transactions", indices = [Index("coinId")])
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val coinId: String,
    val symbol: String,
    val name: String,
    val imageUrl: String?,
    /** "BUY" or "SELL". */
    val type: String,
    val quantity: Double,
    /** Price per unit at the time, in [currency]; null if unknown. */
    val price: Double?,
    val currency: String,
    val timestamp: Long,
    val note: String?,
)

@Entity(tableName = "alerts", indices = [Index("coinId")])
data class AlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val coinId: String,
    val symbol: String,
    val name: String,
    /** See [com.bbnss.purecrypto2.domain.alerts.AlertType]. */
    val type: String,
    val threshold: Double,
    val currency: String,
    val enabled: Boolean,
    val repeating: Boolean,
    /** False after firing until the condition resets (avoids repeated notifications). */
    val armed: Boolean,
    val lastTriggeredAt: Long?,
    val createdAt: Long,
)

@Entity(tableName = "history_cache", primaryKeys = ["coinId", "currency", "range"])
data class HistoryEntity(
    val coinId: String,
    val currency: String,
    val range: String,
    /** "time:price;time:price;..." */
    val points: String,
    val source: String,
    val fetchedAt: Long,
)

/** Small JSON blobs (global stats, fear & greed, fees). */
@Entity(tableName = "kv_cache")
data class KvEntity(
    @PrimaryKey val key: String,
    val json: String,
    val fetchedAt: Long,
)
