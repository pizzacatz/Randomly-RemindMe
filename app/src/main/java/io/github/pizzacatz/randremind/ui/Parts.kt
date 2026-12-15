package io.github.pizzacatz.randremind.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import io.github.pizzacatz.randremind.data.*
import io.github.pizzacatz.randremind.sched.Planner
import io.github.pizzacatz.randremind.sched.iconRes
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.random.Random

@Composable
fun ReminderIcon(r: Reminder, size: Int = 32, tint: Color = LocalContentColor.current) {
    val c = LocalContext.current
    val custom = remember(r.customIcon) { r.customIcon?.let { Store.iconFile(it) }?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }?.asImageBitmap() }
    if (custom != null) Icon(custom, null, Modifier.size(size.dp), tint = tint) else Icon(painterResource(iconRes(c, r.icon)), null, Modifier.size(size.dp), tint = tint)
}

/** The reminder's icon on its own color, as it looks in the notification. */
@Composable
fun Badge(r: Reminder, size: Int = 44, dim: Boolean = false) {
    val bg = if (dim) MaterialTheme.colorScheme.surfaceContainerHighest else Color(r.accent)
    Box(Modifier.size(size.dp).clip(CircleShape).background(bg), Alignment.Center) {
        ReminderIcon(r, size * 6 / 10, if (dim) MaterialTheme.colorScheme.onSurfaceVariant else if (bg.luminance() > .4f) Color.Black else Color.White)
    }
}

/**
 * One possible day (or week, or month), drawn from the real scheduler. Rolling the dice shows another, which is
 * the quickest way to see what "random" and "loose" mean.
 */
@Composable
fun SampleStrip(r: Reminder, s: Settings) {
    var seed by remember { mutableIntStateOf(1) }
    val c = LocalContext.current
    val spread = r.mode in setOf(TriggerMode.RANDOM, TriggerMode.LESS_RANDOM, TriggerMode.EVEN)
    val start = maxOf(r.startDate, LocalDate.now()).plusDays(1).atStartOfDay()
    val key = r.copy(title = "", note = "", messages = emptyList())
    val plan = remember(key, s, seed) { runCatching { Planner.next(key.copy(endDate = null), start, start.toLocalDate().minusDays(1), s, Random(seed)) }.getOrNull() } ?: return
    val unit = if (spread) r.period else Period.DAY
    val from: LocalDateTime = when (unit) { Period.DAY -> plan.through.atStartOfDay(); Period.WEEK -> plan.through.minusDays(6).atStartOfDay(); Period.MONTH -> plan.through.withDayOfMonth(1).atStartOfDay() }
    val total = ChronoUnit.MINUTES.between(from, plan.through.plusDays(1).atStartOfDay()).toFloat()
    val points = plan.times.map { (ChronoUnit.MINUTES.between(from, it) / total).mod(1f) }
    val dot = MaterialTheme.colorScheme.primary; val ring = MaterialTheme.colorScheme.surfaceContainerLow
    val track = MaterialTheme.colorScheme.surfaceContainerHighest; val band = MaterialTheme.colorScheme.primaryContainer
    val said = if (unit == Period.DAY) plan.times.joinToString { Fmt.time(c, it.toLocalTime()) } else "${plan.times.size} times over the ${unit.label.lowercase()}"
    Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Canvas(Modifier.fillMaxWidth().height(24.dp).semantics { contentDescription = "Example ${unit.label.lowercase()}: $said" }) {
                val h = 8.dp.toPx(); val y = center.y; val r0 = CornerRadius(h / 2)
                drawRoundRect(track, Offset(0f, y - h / 2), Size(size.width, h), r0)
                if (unit == Period.DAY && r.mode != TriggerMode.SPECIFIC) {
                    val a = r.startTime.toSecondOfDay() / 86400f; val w = Planner.windowMinutes(r) / 1440f
                    drawRoundRect(band, Offset(a * size.width, y - h / 2), Size(minOf(w, 1 - a) * size.width, h), r0)
                    if (a + w > 1) drawRoundRect(band, Offset(0f, y - h / 2), Size((a + w - 1) * size.width, h), r0)
                }
                points.forEach { p ->
                    val x = (p * size.width).coerceIn(6.dp.toPx(), size.width - 6.dp.toPx())
                    drawCircle(ring, 6.dp.toPx(), Offset(x, y)); drawCircle(dot, 4.5.dp.toPx(), Offset(x, y))
                }
            }
            val ends = when (unit) {
                Period.DAY -> listOf(0, 6, 12, 18).map { Fmt.hour(c, it) } + Fmt.hour(c, 0)
                Period.WEEK -> (0L..6L).map { Fmt.weekday(from.toLocalDate().plusDays(it).dayOfWeek.value) }
                Period.MONTH -> listOf("1", "8", "15", "22", "${plan.through.dayOfMonth}")
            }
            Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, Arrangement.SpaceBetween) { ends.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        }
        val rolls = r.mode == TriggerMode.RANDOM || r.mode == TriggerMode.LESS_RANDOM
        if (rolls) IconButton({ seed++ }) { Icon(Icons.Default.Casino, "Show another example", tint = MaterialTheme.colorScheme.primary) } else Spacer(Modifier.width(12.dp))
    }
}

data class DayStat(val day: LocalDate, val shown: Int, val done: Int)

/** Two weeks at a glance: bar height is how many were shown, the filled part how many were done. Tap a day for numbers. */
@Composable
fun HistoryChart(days: List<DayStat>) {
    var picked by remember(days) { mutableIntStateOf(days.lastIndex) }
    val max = days.maxOf { it.shown }.coerceAtLeast(1)
    val sel = days[picked]
    val full = MaterialTheme.colorScheme.primary; val part = full.copy(alpha = .35f).compositeOver(MaterialTheme.colorScheme.surfaceContainerLow)
    Column(Modifier.padding(16.dp)) {
        Text(if (sel.shown == 0) "${Fmt.day(sel.day)}: nothing shown" else "${Fmt.day(sel.day)}: ${sel.done} of ${sel.shown} done", style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Row(Modifier.fillMaxWidth().height(96.dp).padding(top = 12.dp), verticalAlignment = Alignment.Bottom) {
            days.forEachIndexed { i, d ->
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(if (i == picked) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
                    .clickable { picked = i }.semantics { contentDescription = "${Fmt.day(d.day)}: ${d.done} of ${d.shown} done"; selected = i == picked }, Alignment.BottomCenter) {
                    Canvas(Modifier.fillMaxSize().padding(top = 4.dp)) {
                        val w = minOf(14.dp.toPx(), size.width - 2.dp.toPx()); val x = (size.width - w) / 2; val r = 4.dp.toPx()
                        fun bar(n: Int, color: Color) {
                            val h = size.height * n / max
                            if (n <= 0) return
                            // Rounded at the data end only, square on the baseline.
                            val top = CornerRadius(minOf(r, h))
                            drawPath(Path().apply { addRoundRect(RoundRect(x, size.height - h, x + w, size.height, top, top)) }, color)
                        }
                        if (d.shown == 0) drawRect(part, Offset(x, size.height - 2.dp.toPx()), Size(w, 2.dp.toPx())) else { bar(d.shown, part); bar(d.done.coerceAtMost(d.shown), full) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp).clearAndSetSemantics {}, Arrangement.SpaceBetween) {
            listOf(Fmt.day(days.first().day), Fmt.day(days.last().day)).forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Row(Modifier.padding(top = 8.dp).clearAndSetSemantics {}, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            listOf(full to "Done", part to "Shown").forEach { (k, t) -> Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(k)); Text(t, Modifier.padding(end = 10.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
