package com.bbnss.purecrypto2.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.core.graphics.createBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.core.format.Formatters
import com.bbnss.purecrypto2.notify.AlertTexts
import com.bbnss.purecrypto2.ui.theme.DarkBrand
import com.bbnss.purecrypto2.ui.theme.DarkMarket
import com.bbnss.purecrypto2.ui.theme.LightBrand
import com.bbnss.purecrypto2.ui.theme.LightMarket
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import androidx.glance.color.ColorProvider as dayNight

private val BrandColors = ColorProviders(light = LightBrand, dark = DarkBrand)
private val UpColor = dayNight(day = LightMarket.up, night = DarkMarket.up)
private val DownColor = dayNight(day = LightMarket.down, night = DarkMarket.down)
private val NeutralColor = dayNight(day = LightMarket.neutral, night = DarkMarket.neutral)

// Sparklines are bitmaps, drawn once for light and dark: mid-tone colours readable on both.
private const val SPARK_UP = 0xFF34A853.toInt()
private const val SPARK_DOWN = 0xFFEA4335.toInt()

/** Material You colours when the user keeps them on (Android 12+), otherwise the Specula palette. */
@Composable
fun WidgetTheme(dynamic: Boolean, content: @Composable () -> Unit) {
    if (dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) GlanceTheme(content = content)
    else GlanceTheme(colors = BrandColors, content = content)
}

@Composable
fun GlanceModifier.widgetSurface(): GlanceModifier =
    fillMaxSize().appWidgetBackground().background(GlanceTheme.colors.widgetBackground).cornerRadius(20.dp)

fun changeColor(value: Double?): ColorProvider = when {
    value == null || value == 0.0 -> NeutralColor
    value > 0 -> UpColor
    else -> DownColor
}

fun Context.widgetLocale(): Locale = AlertTexts.locale(resources)

/** "Updated 10:32". */
fun Context.updatedLabel(time: Long?): String? = time?.let {
    getString(R.string.widget_updated, DateFormat.getTimeInstance(DateFormat.SHORT, widgetLocale()).format(Date(it)))
}

/** "▲ 2.10%" in the up/down colour, read as "up 2.10%". */
@Composable
fun ChangeLabel(value: Double?, fontSize: TextUnit, modifier: GlanceModifier = GlanceModifier) {
    val context = LocalContext.current
    val locale = context.widgetLocale()
    val arrow = when {
        value == null || value == 0.0 -> ""
        value > 0 -> "▲ "
        else -> "▼ "
    }
    val number = if (value != null) Formatters.percent(abs(value), locale, signed = false) else Formatters.PLACEHOLDER
    val description = when {
        value == null -> context.getString(R.string.a11y_change_unknown)
        value > 0 -> context.getString(R.string.a11y_change_up, number)
        value < 0 -> context.getString(R.string.a11y_change_down, number)
        else -> context.getString(R.string.a11y_change_flat)
    }
    Text(
        arrow + number,
        style = TextStyle(color = changeColor(value), fontSize = fontSize, fontWeight = FontWeight.Medium),
        maxLines = 1,
        modifier = modifier.semantics { contentDescription = description },
    )
}

/** Coin icon, or its first letter on a coloured disc when there is no icon. */
@Composable
fun CoinBadge(icon: Bitmap?, symbol: String, size: Dp) {
    if (icon != null) {
        Image(ImageProvider(icon), contentDescription = null, modifier = GlanceModifier.size(size))
    } else {
        Box(
            GlanceModifier.size(size).background(GlanceTheme.colors.secondaryContainer).cornerRadius(size / 2),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                symbol.take(1),
                style = TextStyle(color = GlanceTheme.colors.onSecondaryContainer, fontSize = (size.value * 0.45f).sp, fontWeight = FontWeight.Bold),
            )
        }
    }
}

/** 7-day line, green or red by direction. Nothing if the source gave no history. */
@Composable
fun SparklineImage(values: List<Double>?, width: Dp, height: Dp, scale: Float = 1f) {
    if (values == null || values.size < 2 || width <= 0.dp || height <= 0.dp) return
    val density = LocalContext.current.resources.displayMetrics.density * scale
    val bitmap = remember(values, width, height, density) {
        Sparkline.render(
            values,
            widthPx = (width.value * density).toInt(),
            heightPx = (height.value * density).toInt(),
            color = if (values.last() >= values.first()) SPARK_UP else SPARK_DOWN,
            strokePx = 1.6f * density,
        )
    } ?: return
    Image(ImageProvider(bitmap), contentDescription = null, modifier = GlanceModifier.width(width).height(height))
}

object Sparkline {
    fun render(values: List<Double>, widthPx: Int, heightPx: Int, color: Int, strokePx: Float): Bitmap? {
        if (values.size < 2 || widthPx < 4 || heightPx < 4) return null
        // One point every ~2 px is plenty and keeps the path cheap.
        val step = maxOf(1, values.size / (widthPx / 2).coerceAtLeast(2))
        val points = values.filterIndexed { i, _ -> i % step == 0 || i == values.lastIndex }
        val min = points.min()
        val range = (points.max() - min).takeIf { it > 0 } ?: 1.0
        val pad = strokePx
        val path = Path()
        points.forEachIndexed { i, v ->
            val x = pad + i * (widthPx - 2 * pad) / (points.size - 1)
            val y = pad + (1 - ((v - min) / range)).toFloat() * (heightPx - 2 * pad)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.color = color
            strokeWidth = strokePx
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        return createBitmap(widthPx, heightPx).also { Canvas(it).drawPath(path, paint) }
    }
}
