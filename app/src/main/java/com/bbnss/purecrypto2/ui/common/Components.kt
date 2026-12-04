package com.bbnss.purecrypto2.ui.common

import android.text.format.DateUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.core.format.Formatters
import com.bbnss.purecrypto2.ui.theme.LocalMarketColors
import com.bbnss.purecrypto2.ui.theme.tabular
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs

/** The locale used for numbers, recomposing when the user changes language. */
@Composable
fun currentLocale(): Locale = LocalConfiguration.current.locales[0] ?: Locale.ROOT

/** Wall-clock time that ticks, so "2 min ago" labels stay right. */
@Composable
fun rememberNow(periodMillis: Long = 15_000): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(periodMillis)
            value = System.currentTimeMillis()
        }
    }
    return now
}

/** "just now", "3 min ago", "2 hr. ago" in the user's language. */
@Composable
fun relativeTime(time: Long, now: Long): String =
    if (now - time < 60_000) stringResource(R.string.time_just_now)
    else DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()

/** Coin logo; shows the first letter while loading, offline or when there is no logo. */
@Composable
fun CoinIcon(url: String?, symbol: String, modifier: Modifier = Modifier, size: Dp = 36.dp) {
    var loaded by remember(url) { mutableStateOf(false) }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(if (loaded) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        if (!loaded) {
            Text(
                symbol.take(1).uppercase(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { loaded = true },
            )
        }
    }
}

/** Mini price line; green if the last point is above the first, red otherwise. */
@Composable
fun Sparkline(points: List<Double>, modifier: Modifier = Modifier, strokeWidth: Dp = 1.5.dp) {
    if (points.size < 2) {
        Box(modifier)
        return
    }
    val colors = LocalMarketColors.current
    val color = if (points.last() >= points.first()) colors.up else colors.down
    Canvas(modifier) {
        val min = points.min()
        val max = points.max()
        val range = (max - min).takeIf { it > 0 } ?: 1.0
        val stepX = size.width / (points.size - 1)
        val path = Path()
        points.forEachIndexed { i, p ->
            val x = i * stepX
            val y = (size.height * (1 - (p - min) / range)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** "▲ 1.23%" coloured up/down; the arrow keeps it readable without colour. */
@Composable
fun ChangeText(
    value: Double?,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    showArrow: Boolean = true,
) {
    val locale = currentLocale()
    val colors = LocalMarketColors.current
    val color = when {
        value == null || value == 0.0 -> colors.neutral
        value > 0 -> colors.up
        else -> colors.down
    }
    val arrow = when {
        !showArrow || value == null || value == 0.0 -> ""
        value > 0 -> "▲ "
        else -> "▼ "
    }
    val description = when {
        value == null -> stringResource(R.string.a11y_change_unknown)
        value > 0 -> stringResource(R.string.a11y_change_up, Formatters.percent(value, locale, signed = false))
        value < 0 -> stringResource(R.string.a11y_change_down, Formatters.percent(-value, locale, signed = false))
        else -> stringResource(R.string.a11y_change_flat)
    }
    // With the arrow the sign is redundant: "▲ 1.23%"; without it: "+1.23%".
    val number = if (showArrow && value != null) Formatters.percent(abs(value), locale, signed = false)
    else Formatters.percent(value, locale)
    Text(
        text = arrow + number,
        color = color,
        style = style.tabular(),
        fontWeight = FontWeight.Medium,
        modifier = modifier.semantics { contentDescription = description },
    )
}

/** Colour for text that should follow the up/down convention. */
@Composable
fun changeColor(value: Double?): Color {
    val colors = LocalMarketColors.current
    return when {
        value == null || value == 0.0 -> LocalContentColor.current
        value > 0 -> colors.up
        else -> colors.down
    }
}
