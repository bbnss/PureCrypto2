package com.bbnss.purecrypto2.data.repository

import com.bbnss.purecrypto2.core.net.AppJson
import com.bbnss.purecrypto2.domain.alerts.Alert
import com.bbnss.purecrypto2.domain.alerts.AlertType
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.portfolio.Transaction
import com.bbnss.purecrypto2.domain.portfolio.TxType
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/**
 * Backup file: favourites, transactions and alerts as plain JSON the user keeps wherever they want.
 * Settings and API keys are deliberately not included.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class BackupFile(
    /** Required, so an unrelated JSON file is never taken for a backup. */
    val format: String,
    @EncodeDefault val version: Int = 1,
    val exportedAt: Long,
    val favorites: List<BackupFavorite> = emptyList(),
    val transactions: List<BackupTransaction> = emptyList(),
    val alerts: List<BackupAlert> = emptyList(),
) {
    companion object {
        const val FORMAT = "specula-backup"
    }
}

@Serializable
data class BackupFavorite(val id: String, val symbol: String, val name: String, val imageUrl: String? = null)

@Serializable
data class BackupTransaction(
    val coinId: String,
    val symbol: String,
    val name: String,
    val imageUrl: String? = null,
    val type: String,
    val quantity: Double,
    val price: Double? = null,
    val currency: String,
    val timestamp: Long,
    val note: String? = null,
)

@Serializable
data class BackupAlert(
    val coinId: String,
    val symbol: String,
    val name: String,
    val type: String,
    val threshold: Double,
    val currency: String,
    val enabled: Boolean = true,
    val repeating: Boolean = false,
    val createdAt: Long = 0,
)

/** [newerVersion]: the file is valid but written by a later app version. */
class InvalidBackupException(message: String, val newerVersion: Boolean = false) : Exception(message)

class BackupRepository(
    private val watchlist: WatchlistRepository,
    private val portfolio: PortfolioRepository,
    private val alerts: AlertRepository,
) {
    suspend fun export(now: Long): String {
        val file = BackupFile(
            format = BackupFile.FORMAT,
            exportedAt = now,
            favorites = watchlist.all().map { BackupFavorite(it.id, it.symbol, it.name, it.imageUrl) },
            transactions = portfolio.all().map {
                BackupTransaction(it.coinId, it.symbol, it.name, it.imageUrl, it.type.name, it.quantity, it.price, it.currency.name, it.timestamp, it.note)
            },
            alerts = alerts.all().map {
                BackupAlert(it.coinId, it.symbol, it.name, it.type.name, it.threshold, it.currency.name, it.enabled, it.repeating, it.createdAt)
            },
        )
        return AppJson.encodeToString(BackupFile.serializer(), file)
    }

    /** Parses and validates without touching the database. */
    fun parse(json: String): BackupFile {
        val file = try {
            AppJson.decodeFromString(BackupFile.serializer(), json)
        } catch (e: Exception) {
            throw InvalidBackupException("not a backup file")
        }
        if (file.format != BackupFile.FORMAT) throw InvalidBackupException("not a backup file")
        if (file.version > 1) throw InvalidBackupException("backup from a newer app version", newerVersion = true)
        val badTx = file.transactions.any { it.quantity <= 0 || !it.quantity.isFinite() || (it.price != null && it.price < 0) }
        if (badTx) throw InvalidBackupException("invalid transactions")
        return file
    }

    /** Replaces favourites, transactions and alerts with the backup content. */
    suspend fun restore(file: BackupFile) {
        watchlist.replaceAll(file.favorites.map { Favorite(it.id, it.symbol, it.name, it.imageUrl) })
        portfolio.replaceAll(file.transactions.map {
            Transaction(
                coinId = it.coinId, symbol = it.symbol, name = it.name, imageUrl = it.imageUrl,
                type = if (it.type == TxType.SELL.name) TxType.SELL else TxType.BUY,
                quantity = it.quantity, price = it.price,
                currency = QuoteCurrency.fromName(it.currency) ?: QuoteCurrency.USD,
                timestamp = it.timestamp, note = it.note,
            )
        })
        alerts.replaceAll(file.alerts.mapNotNull { a ->
            val type = AlertType.entries.firstOrNull { it.name == a.type } ?: return@mapNotNull null
            Alert(
                coinId = a.coinId, symbol = a.symbol, name = a.name, type = type, threshold = a.threshold,
                currency = QuoteCurrency.fromName(a.currency) ?: QuoteCurrency.USD,
                enabled = a.enabled, repeating = a.repeating, createdAt = a.createdAt,
            )
        })
    }
}
