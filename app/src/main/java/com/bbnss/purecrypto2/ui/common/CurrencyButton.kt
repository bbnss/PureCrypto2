package com.bbnss.purecrypto2.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.ui.icons.AppIcons
import com.bbnss.purecrypto2.ui.market.currencyLabel

/** Small button showing a currency code; opens a menu to pick another. */
@Composable
fun CurrencyButton(currency: QuoteCurrency, onChange: (QuoteCurrency) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }) {
            Text(currency.name)
            Icon(AppIcons.ExpandMore, contentDescription = stringResource(R.string.tx_currency), modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            QuoteCurrency.entries.forEach { c ->
                DropdownMenuItem(
                    text = { Text(currencyLabel(c)) },
                    onClick = { open = false; onChange(c) },
                    trailingIcon = { if (c == currency) Icon(AppIcons.Check, contentDescription = null) },
                )
            }
        }
    }
}
