package com.bbnss.purecrypto2.ui.portfolio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.portfolio.Holding
import com.bbnss.purecrypto2.domain.portfolio.Transaction
import com.bbnss.purecrypto2.domain.portfolio.TxType
import com.bbnss.purecrypto2.ui.common.ChangeText
import com.bbnss.purecrypto2.ui.common.changeColor
import com.bbnss.purecrypto2.ui.common.currentLocale
import com.bbnss.purecrypto2.ui.icons.AppIcons
import com.bbnss.purecrypto2.ui.theme.tabular
import java.text.DateFormat
import java.util.Date

/** The user's holding of one coin, on its detail page: totals, then the transactions. */
@Composable
fun PositionSection(
    symbol: String,
    currency: QuoteCurrency,
    transactions: List<Transaction>,
    position: Holding?,
    hideAmounts: Boolean,
    otherCostCurrencies: Set<QuoteCurrency>,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (transactions.isEmpty()) {
        OutlinedButton(onClick = onAdd, modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.position_add))
        }
        return
    }
    Card(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.position_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onAdd) {
                    Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.portfolio_fab))
                }
            }
            Column(Modifier.padding(end = 8.dp)) {
                if (position == null) {
                    Text(stringResource(R.string.position_closed), style = MaterialTheme.typography.bodyMedium)
                } else {
                    Row {
                        Figure(stringResource(R.string.position_quantity), coinAmount(position.quantity, symbol, hideAmounts), Modifier.weight(1f))
                        Figure(stringResource(R.string.position_value), money(position.value, currency, hideAmounts), Modifier.weight(1f))
                    }
                    val cost = position.costBasis
                    if (cost != null) {
                        Spacer(Modifier.height(8.dp))
                        Row {
                            Figure(stringResource(R.string.position_avg_cost), money(cost / position.quantity, currency, hideAmounts), Modifier.weight(1f))
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.portfolio_gain), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        signedMoney(position.pnl, currency, hideAmounts),
                                        style = MaterialTheme.typography.bodyLarge.tabular(),
                                        color = changeColor(position.pnl),
                                        fontWeight = FontWeight.Medium,
                                    )
                                    if (position.pnlPct != null) {
                                        Spacer(Modifier.width(6.dp))
                                        ChangeText(position.pnlPct, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    } else if (position.value != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (otherCostCurrencies.isNotEmpty()) {
                                stringResource(R.string.portfolio_gain_other_currency, currency.name, otherCostCurrencies.joinToString(", ") { it.name })
                            } else {
                                stringResource(R.string.portfolio_gain_missing_price)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.position_transactions), style = MaterialTheme.typography.labelLarge)
                transactions.sortedWith(compareByDescending<Transaction> { it.timestamp }.thenByDescending { it.id }).forEachIndexed { i, tx ->
                    if (i > 0) HorizontalDivider()
                    TransactionRow(tx, hideAmounts, onClick = { onEdit(tx.id) })
                }
            }
        }
    }
}

@Composable
private fun Figure(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge.tabular(), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TransactionRow(tx: Transaction, hide: Boolean, onClick: () -> Unit) {
    val locale = currentLocale()
    val amount = coinAmount(tx.quantity, tx.symbol, hide)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(if (tx.type == TxType.BUY) R.string.tx_row_buy else R.string.tx_row_sell, amount),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                listOfNotNull(DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(tx.timestamp)), tx.note).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (tx.price != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.tx_row_at, money(tx.price, tx.currency, hide)),
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(AppIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp).size(20.dp))
    }
}
