package com.bbnss.purecrypto2.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.glance.layout.ContentScale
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
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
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

/**
 * Material You colours when the user keeps them on (Android 12+), otherwise the Specula palette.
 * The content is laid out again, never skipped, after a font size, density or language change,
 * since its text sizes were measured for the old ones.
 */
@Composable
fun WidgetTheme(dynamic: Boolean, content: @Composable () -> Unit) {
    val layout by LocalContext.current.appContainer.widgetLayoutVersion.collectAsState()
    key(layout) {
        if (dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) GlanceTheme(content = content)
        else GlanceTheme(colors = BrandColors, content = content)
    }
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
fun Context.updatedLabel(time: Long?): String? = updatedTime(time)?.let { getString(R.string.widget_updated, it) }

/** "10:32". */
fun Context.updatedTime(time: Long?): String? = time?.let { DateFormat.getTimeInstance(DateFormat.SHORT, widgetLocale()).format(Date(it)) }

/** "▲ 2.10%": what [ChangeLabel] shows, for measuring. */
fun changeText(value: Double?, locale: Locale): String {
    val arrow = when {
        value == null || value == 0.0 -> ""
        value > 0 -> "▲ "
        else -> "▼ "
    }
    return arrow + if (value != null) Formatters.percent(abs(value), locale, signed = false) else Formatters.PLACEHOLDER
}

/** "▲ 2.10%" in the up/down colour, read as "up 2.10%". */
@Composable
fun ChangeLabel(value: Double?, fontSize: TextUnit, modifier: GlanceModifier = GlanceModifier) {
    val context = LocalContext.current
    val locale = context.widgetLocale()
    val number = if (value != null) Formatters.percent(abs(value), locale, signed = false) else Formatters.PLACEHOLDER
    val description = when {
        value == null -> context.getString(R.string.a11y_change_unknown)
        value > 0 -> context.getString(R.string.a11y_change_up, number)
        value < 0 -> context.getString(R.string.a11y_change_down, number)
        else -> context.getString(R.string.a11y_change_flat)
    }
    Text(
        changeText(value, locale),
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

/**
 * Sizes widget text to the room the launcher gives. The user's font size is kept when it fits;
 * otherwise text shrinks, down to a floor, instead of being cut off ("43.710,…").
 */
class WidgetText(context: Context) {
    // Read now, not kept: the font size may change while the app runs.
    private val metrics = context.resources.displayMetrics
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Height of one line of [sp] text, in dp, at the user's font size, font padding included. */
    fun lineHeight(sp: Float): Dp {
        paint.typeface = Typeface.DEFAULT
        paint.textSize = px(sp)
        val font = paint.fontMetrics
        return ((font.bottom - font.top) / metrics.density).dp
    }

    /** Factor (at most 1) for stacked lines of [sizes] sp to fit [height] next to [fixed] dp of other content. */
    fun heightFactor(height: Dp, fixed: Dp, vararg sizes: Float): Float =
        shrink((height - fixed).value) { factor -> sizes.fold(0f) { sum, sp -> sum + lineHeight(sp * factor).value } }

    /** Factor (at most 1) for texts side by side, each `text to sp`, to fit [width] on one line. */
    fun widthFactor(width: Dp, vararg parts: Pair<String, Float>, bold: Boolean = true): Float =
        shrink(available(width) / metrics.density) { factor ->
            parts.fold(0f) { sum, (text, sp) -> sum + measure(text, sp * factor, bold) / metrics.density }
        }

    // Non-linear font scaling (Android 14+) shrinks big text less than small: a few rounds.
    private inline fun shrink(room: Float, needed: (Float) -> Float): Float {
        var factor = 1f
        repeat(4) {
            val size = needed(factor)
            if (size <= room) return factor
            factor = (factor * room / size).coerceAtLeast(MIN_FACTOR)
        }
        return factor
    }

    /**
     * The largest size up to [max] sp at which [text] fits [width] on one line. It never goes
     * below [min], a size on screen: with a large system font that is a smaller sp.
     */
    fun fit(text: String, width: Dp, max: Float, min: Float, bold: Boolean = true): TextUnit {
        val available = available(width)
        val floor = (min * min * metrics.density / px(min)).coerceAtMost(max)
        var size = max
        // Non-linear font scaling (Android 14+) makes one proportional step inexact: a few rounds.
        repeat(4) {
            val measured = measure(text, size, bold)
            if (measured <= available) return size.sp
            size = (size * available / measured).coerceAtLeast(floor)
            if (size == floor) return floor.sp
        }
        return size.sp
    }

    /** A price and its size; without cents when the full price would have to shrink a lot. */
    fun price(value: Double?, currency: QuoteCurrency, locale: Locale, width: Dp, max: Float, min: Float): Pair<String, TextUnit> {
        val full = Formatters.price(value, currency, locale)
        val text = if (fits(full, width, max * COMFORTABLE)) full else Formatters.roundPrice(value, currency, locale)
        return text to fit(text, width, max, min)
    }

    /** Width of [text] on one line at [sp]. */
    fun width(text: String, sp: Float, bold: Boolean = true): Dp = (measure(text, sp, bold) / metrics.density / SAFETY).dp

    /** Whether [text] fits [width] on one line at [sp]. */
    fun fits(text: String, width: Dp, sp: Float, bold: Boolean = true) = measure(text, sp, bold) <= available(width)

    private fun available(width: Dp) = width.value * metrics.density * SAFETY

    private fun measure(text: String, sp: Float, bold: Boolean): Float {
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        paint.textSize = px(sp)
        return paint.measureText(text)
    }

    private fun px(sp: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics)

    private companion object {
        /** Launcher fonts differ a little from the one measured here. */
        const val SAFETY = 0.94f
        const val MIN_FACTOR = 0.6f
        /** Shrinking a price beyond this share of its size costs more than its cents. */
        const val COMFORTABLE = 0.8f
    }
}

/** 7-day line, green or red by direction, optionally with a soft fill below. Nothing without history. */
@Composable
fun SparklineImage(
    values: List<Double>?,
    width: Dp,
    height: Dp,
    scale: Float = 1f,
    fill: Boolean = false,
    modifier: GlanceModifier = GlanceModifier.width(width).height(height),
) {
    if (values == null || values.size < 2 || width <= 0.dp || height <= 0.dp) return
    val density = LocalContext.current.resources.displayMetrics.density * scale
    val bitmap = remember(values, width, height, density, fill) {
        Sparkline.render(
            values,
            widthPx = (width.value * density).toInt(),
            heightPx = (height.value * density).toInt(),
            color = if (values.last() >= values.first()) SPARK_UP else SPARK_DOWN,
            strokePx = 1.6f * density,
            fill = fill,
        )
    } ?: return
    Image(ImageProvider(bitmap), contentDescription = null, contentScale = ContentScale.FillBounds, modifier = modifier)
}

object Sparkline {
    fun render(values: List<Double>, widthPx: Int, heightPx: Int, color: Int, strokePx: Float, fill: Boolean = false): Bitmap? {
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
        return createBitmap(widthPx, heightPx).also { bitmap ->
            val canvas = Canvas(bitmap)
            if (fill) {
                val area = Path(path).apply {
                    lineTo(widthPx - pad, heightPx.toFloat())
                    lineTo(pad, heightPx.toFloat())
                    close()
                }
                val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    shader = LinearGradient(
                        0f, 0f, 0f, heightPx.toFloat(),
                        (color and 0x00FFFFFF) or 0x40000000, color and 0x00FFFFFF, Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawPath(area, shade)
            }
            canvas.drawPath(path, paint)
        }
    }
}
