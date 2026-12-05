package com.bbnss.purecrypto2.data.local.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class MarketCoinWithSparkline(
    @Embedded val coin: MarketCoinEntity,
    @Relation(parentColumn = "id", entityColumn = "id")
    val sparklines: List<SparklineEntity>,
) {
    fun sparkline(): SparklineEntity? = sparklines.firstOrNull { it.currency == coin.currency }
}

@Dao
interface MarketDao {
    @Transaction
    @Query("SELECT * FROM market_coins WHERE currency = :currency AND inTopList = 1 ORDER BY listPosition")
    fun observeTopList(currency: String): Flow<List<MarketCoinWithSparkline>>

    @Transaction
    @Query("SELECT * FROM market_coins WHERE currency = :currency AND id IN (:ids)")
    fun observeCoins(currency: String, ids: List<String>): Flow<List<MarketCoinWithSparkline>>

    @Transaction
    @Query("SELECT * FROM market_coins WHERE currency = :currency AND id = :id")
    fun observeCoin(currency: String, id: String): Flow<MarketCoinWithSparkline?>

    @Query("SELECT * FROM market_coins WHERE currency = :currency AND id IN (:ids)")
    suspend fun coins(currency: String, ids: List<String>): List<MarketCoinEntity>

    @Query("SELECT * FROM market_coins WHERE currency = :currency AND inTopList = 1 ORDER BY listPosition")
    suspend fun topList(currency: String): List<MarketCoinEntity>

    /** Any currency, most recent first: used to keep name, icon and rank when a fallback lacks them. */
    @Query("SELECT * FROM market_coins WHERE id IN (:ids) ORDER BY fetchedAt DESC")
    suspend fun anyCurrency(ids: List<String>): List<MarketCoinEntity>

    @Query(
        "SELECT * FROM market_coins WHERE currency = :currency AND " +
            "(name LIKE '%' || :query || '%' OR symbol LIKE :query || '%') ORDER BY rank IS NULL, rank LIMIT :limit"
    )
    suspend fun search(currency: String, query: String, limit: Int): List<MarketCoinEntity>

    @Upsert
    suspend fun upsert(coins: List<MarketCoinEntity>)

    @Query("UPDATE market_coins SET inTopList = 0 WHERE currency = :currency AND listPosition >= :fromPosition")
    suspend fun clearTopListFrom(currency: String, fromPosition: Int)

    @Query(
        "UPDATE market_coins SET listPosition = :position WHERE currency = :currency AND inTopList = 1 " +
            "AND listPosition < :position AND id NOT IN (:ids)"
    )
    suspend fun moveBehindHead(currency: String, position: Int, ids: List<String>)

    @Query("DELETE FROM market_coins WHERE currency = :currency AND inTopList = 0 AND id NOT IN (:keep)")
    suspend fun deleteUntracked(currency: String, keep: List<String>)

    @Upsert
    suspend fun upsertSparklines(sparklines: List<SparklineEntity>)

    @Query("DELETE FROM sparklines WHERE currency = :currency AND id NOT IN (SELECT id FROM market_coins WHERE currency = :currency)")
    suspend fun deleteOrphanSparklines(currency: String)

    @Query("SELECT * FROM market_status WHERE currency = :currency")
    fun observeStatus(currency: String): Flow<MarketStatusEntity?>

    @Query("SELECT * FROM market_status WHERE currency = :currency")
    suspend fun status(currency: String): MarketStatusEntity?

    @Upsert
    suspend fun upsertStatus(status: MarketStatusEntity)

    @Transaction
    suspend fun replaceTopList(currency: String, fromPosition: Int, coins: List<MarketCoinEntity>, keep: List<String>) {
        clearTopListFrom(currency, fromPosition)
        upsert(coins)
        deleteUntracked(currency, keep)
        deleteOrphanSparklines(currency)
    }

    @Transaction
    suspend fun updateTopListHead(currency: String, coins: List<MarketCoinEntity>) {
        moveBehindHead(currency, coins.size, coins.map { it.id })
        upsert(coins)
    }
}

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY position, addedAt")
    fun observeAll(): Flow<List<FavoriteEntity>>

    @Query("SELECT * FROM favorites ORDER BY position, addedAt")
    suspend fun all(): List<FavoriteEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE id = :id)")
    fun observeIsFavorite(id: String): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM favorites")
    suspend fun nextPosition(): Int

    @Query("DELETE FROM favorites")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(favorites: List<FavoriteEntity>)
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY timestamp DESC, id DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions ORDER BY timestamp DESC, id DESC")
    suspend fun all(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE coinId = :coinId ORDER BY timestamp DESC, id DESC")
    fun observeForCoin(coinId: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun byId(id: Long): TransactionEntity?

    @Upsert
    suspend fun upsert(transaction: TransactionEntity): Long

    @Delete
    suspend fun delete(transaction: TransactionEntity)

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()

    @Insert
    suspend fun insertAll(transactions: List<TransactionEntity>)

    @Query("SELECT DISTINCT coinId FROM transactions")
    suspend fun coinIds(): List<String>
}

@Dao
interface AlertDao {
    @Query("SELECT * FROM alerts ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<AlertEntity>>

    @Query("SELECT * FROM alerts ORDER BY createdAt DESC")
    suspend fun all(): List<AlertEntity>

    @Query("SELECT * FROM alerts WHERE enabled = 1")
    suspend fun enabled(): List<AlertEntity>

    @Query("SELECT COUNT(*) FROM alerts WHERE enabled = 1")
    fun observeEnabledCount(): Flow<Int>

    @Query("SELECT * FROM alerts WHERE id = :id")
    suspend fun byId(id: Long): AlertEntity?

    @Upsert
    suspend fun upsert(alert: AlertEntity): Long

    @Upsert
    suspend fun upsertAll(alerts: List<AlertEntity>)

    /**
     * Stores the outcome of a background check, but only if the user didn't edit, switch off or
     * delete the alert while the check was running. Returns the number of rows changed (0 or 1).
     */
    @Query(
        "UPDATE alerts SET enabled = :enabled, armed = :armed, lastTriggeredAt = :lastTriggeredAt " +
            "WHERE id = :id AND enabled = 1 AND type = :type AND threshold = :threshold AND currency = :currency",
    )
    suspend fun updateState(id: Long, type: String, threshold: Double, currency: String, enabled: Boolean, armed: Boolean, lastTriggeredAt: Long?): Int

    @Delete
    suspend fun delete(alert: AlertEntity)

    @Query("DELETE FROM alerts")
    suspend fun deleteAll()

    @Query("SELECT DISTINCT coinId FROM alerts WHERE enabled = 1")
    suspend fun coinIds(): List<String>
}

@Dao
interface CacheDao {
    @Query("SELECT * FROM history_cache WHERE coinId = :coinId AND currency = :currency AND range = :range")
    suspend fun history(coinId: String, currency: String, range: String): HistoryEntity?

    @Upsert
    suspend fun upsertHistory(history: HistoryEntity)

    @Query("DELETE FROM history_cache WHERE fetchedAt < :before")
    suspend fun deleteHistoryOlderThan(before: Long)

    @Query("SELECT * FROM kv_cache WHERE `key` = :key")
    suspend fun kv(key: String): KvEntity?

    @Query("SELECT * FROM kv_cache WHERE `key` = :key")
    fun observeKv(key: String): Flow<KvEntity?>

    @Upsert
    suspend fun upsertKv(entry: KvEntity)
}
