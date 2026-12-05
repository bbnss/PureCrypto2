package com.bbnss.purecrypto2.domain.portfolio

import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.QuoteCurrency

enum class TxType { BUY, SELL }

data class Transaction(
    val id: Long = 0,
    val coinId: String,
    val symbol: String,
    val name: String,
    val imageUrl: String?,
    val type: TxType,
    val quantity: Double,
    /** Price per unit in [currency], if the user entered it. */
    val price: Double?,
    val currency: QuoteCurrency,
    val timestamp: Long,
    val note: String? = null,
)

data class Holding(
    val coinId: String,
    val symbol: String,
    val name: String,
    val imageUrl: String?,
    val quantity: Double,
    /** Current value, null if no price is known. */
    val value: Double?,
    val price: Double?,
    val change24hPct: Double?,
    /** Cost of the coins still held (average cost method), null if not computable in this currency. */
    val costBasis: Double?,
    val pnl: Double?,
    val pnlPct: Double?,
    val allocationPct: Double?,
)

data class PortfolioSummary(
    val holdings: List<Holding>,
    val currency: QuoteCurrency,
    val totalValue: Double,
    val change24hValue: Double?,
    val change24hPct: Double?,
    val totalCost: Double?,
    val totalPnl: Double?,
    val totalPnlPct: Double?,
    /** Holdings without a current price (excluded from totals). */
    val unpricedCount: Int,
) {
    val isEmpty get() = holdings.isEmpty()
}

object PortfolioCalculator {

    private const val DUST = 1e-12

    fun compute(transactions: List<Transaction>, prices: Map<String, MarketCoin>, currency: QuoteCurrency): PortfolioSummary {
        val holdings = transactions.groupBy { it.coinId }.mapNotNull { (coinId, txs) ->
            holding(coinId, txs.sortedWith(compareBy({ it.timestamp }, { it.id })), prices[coinId], currency)
        }
        val priced = holdings.filter { it.value != null }
        val total = priced.sumOf { it.value!! }
        val withAllocation = holdings.map { h ->
            h.copy(allocationPct = h.value?.let { if (total > 0) it / total * 100 else null })
        }.sortedByDescending { it.value ?: -1.0 }

        // 24h change of the whole portfolio, from each coin's 24h change.
        val change24h = priced.takeIf { list -> list.isNotEmpty() && list.all { it.change24hPct != null } }?.sumOf { h ->
            val now = h.value!!
            now - now / (1 + h.change24hPct!! / 100)
        }
        val previous = change24h?.let { total - it }
        val costs = priced.map { it.costBasis }
        val totalCost = if (costs.isNotEmpty() && costs.all { it != null }) costs.sumOf { it!! } else null
        val totalPnl = totalCost?.let { total - it }
        return PortfolioSummary(
            holdings = withAllocation,
            currency = currency,
            totalValue = total,
            change24hValue = change24h,
            change24hPct = if (change24h != null && previous != null && previous > 0) change24h / previous * 100 else null,
            totalCost = totalCost,
            totalPnl = totalPnl,
            totalPnlPct = if (totalPnl != null && totalCost > 0) totalPnl / totalCost * 100 else null,
            unpricedCount = holdings.size - priced.size,
        )
    }

    /**
     * Quantity of [coinId] held right after [at], ignoring transaction [excludeId] (the one being
     * edited). Used to stop a sale of more coins than were owned at that date.
     */
    fun heldQuantity(transactions: List<Transaction>, coinId: String, at: Long, excludeId: Long = 0): Double {
        var quantity = 0.0
        transactions
            .filter { it.coinId == coinId && it.id != excludeId && it.timestamp <= at }
            .sortedWith(compareBy({ it.timestamp }, { it.id }))
            .forEach { tx ->
                quantity = when (tx.type) {
                    TxType.BUY -> quantity + tx.quantity
                    TxType.SELL -> (quantity - tx.quantity).coerceAtLeast(0.0)
                }
            }
        return if (quantity <= DUST) 0.0 else quantity
    }

    /** Currencies other than [currency] used by priced purchases: why a gain can't be computed. */
    fun otherCostCurrencies(transactions: List<Transaction>, currency: QuoteCurrency): Set<QuoteCurrency> =
        transactions.filter { it.type == TxType.BUY && it.price != null && it.currency != currency }
            .mapTo(LinkedHashSet()) { it.currency }

    private fun holding(coinId: String, txs: List<Transaction>, quote: MarketCoin?, currency: QuoteCurrency): Holding? {
        var quantity = 0.0
        var cost = 0.0
        var costKnown = true
        for (tx in txs) {
            when (tx.type) {
                TxType.BUY -> {
                    quantity += tx.quantity
                    if (tx.price != null && tx.currency == currency) cost += tx.quantity * tx.price else costKnown = false
                }
                TxType.SELL -> {
                    val sold = tx.quantity.coerceAtMost(quantity)
                    if (quantity > DUST) cost -= cost * (sold / quantity)
                    quantity -= sold
                }
            }
            if (quantity <= DUST) {
                // Position closed: a later buy starts a fresh cost basis.
                quantity = 0.0
                cost = 0.0
                costKnown = true
            }
        }
        if (quantity <= DUST) return null
        val last = txs.last()
        val price = quote?.price
        val value = price?.let { it * quantity }
        val costBasis = if (costKnown) cost else null
        val pnl = if (value != null && costBasis != null) value - costBasis else null
        return Holding(
            coinId = coinId,
            symbol = quote?.symbol ?: last.symbol,
            name = quote?.name ?: last.name,
            imageUrl = quote?.imageUrl ?: last.imageUrl,
            quantity = quantity,
            value = value,
            price = price,
            change24hPct = quote?.change24h,
            costBasis = costBasis,
            pnl = pnl,
            pnlPct = if (pnl != null && costBasis != null && costBasis > 0) pnl / costBasis * 100 else null,
            allocationPct = null,
        )
    }
}
