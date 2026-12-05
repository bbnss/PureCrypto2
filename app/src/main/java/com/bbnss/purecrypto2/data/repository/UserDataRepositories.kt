package com.bbnss.purecrypto2.data.repository

import com.bbnss.purecrypto2.core.time.Clock
import com.bbnss.purecrypto2.data.local.db.AlertDao
import com.bbnss.purecrypto2.data.local.db.AlertEntity
import com.bbnss.purecrypto2.data.local.db.FavoriteDao
import com.bbnss.purecrypto2.data.local.db.FavoriteEntity
import com.bbnss.purecrypto2.data.local.db.TransactionDao
import com.bbnss.purecrypto2.data.local.db.TransactionEntity
import com.bbnss.purecrypto2.domain.alerts.Alert
import com.bbnss.purecrypto2.domain.alerts.AlertType
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.portfolio.Transaction
import com.bbnss.purecrypto2.domain.portfolio.TxType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class Favorite(val id: String, val symbol: String, val name: String, val imageUrl: String?)

class WatchlistRepository(private val dao: FavoriteDao, private val clock: Clock = Clock.System) {
    fun observe(): Flow<List<Favorite>> = dao.observeAll().map { list -> list.map { it.toDomain() } }
    fun observeIds(): Flow<Set<String>> = dao.observeAll().map { list -> list.map { it.id }.toSet() }
    fun observeIsFavorite(id: String): Flow<Boolean> = dao.observeIsFavorite(id)
    suspend fun all(): List<Favorite> = dao.all().map { it.toDomain() }

    suspend fun toggle(favorite: Favorite, isFavorite: Boolean) {
        if (isFavorite) dao.delete(favorite.id)
        else dao.insert(FavoriteEntity(favorite.id, favorite.symbol, favorite.name, favorite.imageUrl, dao.nextPosition(), clock.now()))
    }

    suspend fun replaceAll(favorites: List<Favorite>) {
        dao.deleteAll()
        dao.insertAll(favorites.mapIndexed { i, f -> FavoriteEntity(f.id, f.symbol, f.name, f.imageUrl, i, clock.now()) })
    }

    private fun FavoriteEntity.toDomain() = Favorite(id, symbol, name, imageUrl)
}

class PortfolioRepository(private val dao: TransactionDao) {
    fun observeTransactions(): Flow<List<Transaction>> = dao.observeAll().map { list -> list.map { it.toDomain() } }
    fun observeForCoin(coinId: String): Flow<List<Transaction>> = dao.observeForCoin(coinId).map { list -> list.map { it.toDomain() } }
    suspend fun all(): List<Transaction> = dao.all().map { it.toDomain() }
    suspend fun byId(id: Long): Transaction? = dao.byId(id)?.toDomain()
    suspend fun save(tx: Transaction): Long = dao.upsert(tx.toEntity())
    suspend fun delete(tx: Transaction) = dao.delete(tx.toEntity())
    suspend fun coinIds(): List<String> = dao.coinIds()

    suspend fun replaceAll(transactions: List<Transaction>) {
        dao.deleteAll()
        dao.insertAll(transactions.map { it.copy(id = 0).toEntity() })
    }
}

class AlertRepository(private val dao: AlertDao) {
    fun observe(): Flow<List<Alert>> = dao.observeAll().map { list -> list.mapNotNull { it.toDomain() } }
    fun observeEnabledCount(): Flow<Int> = dao.observeEnabledCount()
    suspend fun all(): List<Alert> = dao.all().mapNotNull { it.toDomain() }
    suspend fun enabled(): List<Alert> = dao.enabled().mapNotNull { it.toDomain() }
    suspend fun byId(id: Long): Alert? = dao.byId(id)?.toDomain()
    suspend fun save(alert: Alert): Long = dao.upsert(alert.toEntity())
    suspend fun saveAll(alerts: List<Alert>) = dao.upsertAll(alerts.map { it.toEntity() })

    /** Saves what a background check decided; false if the alert changed meanwhile (then it's ignored). */
    suspend fun recordCheck(alert: Alert): Boolean =
        dao.updateState(alert.id, alert.type.name, alert.threshold, alert.currency.name, alert.enabled, alert.armed, alert.lastTriggeredAt) == 1
    suspend fun delete(alert: Alert) = dao.delete(alert.toEntity())
    suspend fun coinIds(): List<String> = dao.coinIds()

    suspend fun replaceAll(alerts: List<Alert>) {
        dao.deleteAll()
        dao.upsertAll(alerts.map { it.copy(id = 0).toEntity() })
    }
}

internal fun TransactionEntity.toDomain() = Transaction(
    id = id, coinId = coinId, symbol = symbol, name = name, imageUrl = imageUrl,
    type = if (type == TxType.SELL.name) TxType.SELL else TxType.BUY,
    quantity = quantity, price = price,
    currency = QuoteCurrency.fromName(currency) ?: QuoteCurrency.USD,
    timestamp = timestamp, note = note,
)

internal fun Transaction.toEntity() = TransactionEntity(
    id = id, coinId = coinId, symbol = symbol, name = name, imageUrl = imageUrl, type = type.name,
    quantity = quantity, price = price, currency = currency.name, timestamp = timestamp, note = note,
)

internal fun AlertEntity.toDomain(): Alert? {
    val alertType = AlertType.entries.firstOrNull { it.name == type } ?: return null
    return Alert(
        id = id, coinId = coinId, symbol = symbol, name = name, type = alertType, threshold = threshold,
        currency = QuoteCurrency.fromName(currency) ?: QuoteCurrency.USD,
        enabled = enabled, repeating = repeating, armed = armed, lastTriggeredAt = lastTriggeredAt, createdAt = createdAt,
    )
}

internal fun Alert.toEntity() = AlertEntity(
    id = id, coinId = coinId, symbol = symbol, name = name, type = type.name, threshold = threshold,
    currency = currency.name, enabled = enabled, repeating = repeating, armed = armed,
    lastTriggeredAt = lastTriggeredAt, createdAt = createdAt,
)
