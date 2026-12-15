package io.github.pizzacatz.randremind.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pizzacatz.randremind.data.*
import io.github.pizzacatz.randremind.sched.*
import java.time.LocalDate

@Composable
fun DetailScreen(vm: MainModel, d: AppData, r: Reminder) {
    val c = LocalContext.current
    val version by Store.logVersion.collectAsState()
    val log = remember(r.id, version) { Store.readLog(r.id) }
    val days = remember(log) {
        log.groupBy { Engine.local(it.at).toLocalDate() }.map { (day, l) -> DayStat(day, l.count { it.type == LogType.SHOWN }, l.count { it.type == LogType.COMPLETED }) }.filter { it.shown + it.done > 0 }.sortedByDescending { it.day }
    }
    var menu by remember { mutableStateOf(false) }
    Page(r.name, vm::back, actions = {
        IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "More options") }
        DropdownMenu(menu, { menu = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
            DropdownMenuItem({ Text("Duplicate") }, { menu = false; vm.duplicate(r) }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) })
            if (log.isNotEmpty()) DropdownMenuItem({ Text("Clear history") }, { menu = false; Store.clearLog(r.id); vm.say("History cleared", "Undo") { Store.writeLog(r.id, log + Store.readLog(r.id)) } }, leadingIcon = { Icon(Icons.Default.History, null) })
            DropdownMenuItem({ Text("Delete") }, { menu = false; vm.delete(r) }, leadingIcon = { Icon(Icons.Default.Delete, null) })
        }
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 24.dp)) {
            item { Group {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Badge(r, 56, !r.enabled)
                    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                        Text(Fmt.summary(c, r, d.settings), style = MaterialTheme.typography.bodyLarge)
                        NextLine(d, r)
                    }
                    Switch(r.enabled, { on -> Engine.launch { setEnabled(r.id, on) } }, Modifier.semantics { contentDescription = r.name })
                }
                Waiting(d, r)
            } }
            item { Row(Modifier.fillMaxWidth().padding(16.dp, 12.dp), Arrangement.spacedBy(12.dp)) {
                Button({ vm.edit(r) }, Modifier.weight(1f)) { Icon(Icons.Default.Edit, null, Modifier.size(18.dp)); Text("Edit", Modifier.padding(start = 8.dp)) }
                FilledTonalButton({ test(vm, r) }, Modifier.weight(1f)) { Icon(Icons.Default.NotificationsActive, null, Modifier.size(18.dp)); Text("Test", Modifier.padding(start = 8.dp)) }
            } }
            r.image?.let { name -> item { remember(name) { BitmapFactory.decodeFile(Store.imageFile(name).path)?.asImageBitmap() }?.let { Image(it, "Reminder image", Modifier.padding(16.dp, 4.dp).fillMaxWidth().heightIn(max = 240.dp).clip(MaterialTheme.shapes.large), contentScale = ContentScale.Crop) } } }
            if (r.note.isNotBlank()) item { Text(r.note, Modifier.padding(20.dp, 8.dp), style = MaterialTheme.typography.bodyLarge) }
            item { Section("History") }
            if (days.isEmpty()) item { Text("Once this reminder has appeared, you can see here how often you followed it.", Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else {
                item { Group {
                    val shown = days.sumOf { it.shown }; val done = days.sumOf { it.done }
                    Row(Modifier.padding(16.dp, 16.dp, 16.dp, 0.dp), verticalAlignment = Alignment.Bottom) {
                        Text("${if (shown == 0) 0 else (done * 100 / shown).coerceAtMost(100)}%", style = MaterialTheme.typography.displaySmall)
                        Text("done, $done of $shown in total", Modifier.padding(start = 12.dp, bottom = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val extra = listOf(LogType.DISMISSED, LogType.SNOOZED, LogType.SHOWN_AGAIN).map { t -> t to log.count { it.type == t } }.filter { it.second > 0 }
                    if (extra.isNotEmpty()) Text(extra.joinToString(" · ") { "${it.first.label} ${it.second}" }, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val today = LocalDate.now(); val by = days.associateBy { it.day }
                    HistoryChart(remember(days, today) { (13L downTo 0L).map { n -> today.minusDays(n).let { by[it] ?: DayStat(it, 0, 0) } } })
                } }
                if (days.size > 1) item { Group(Modifier.padding(top = 12.dp)) { days.take(60).forEach { s -> Item(Fmt.day(s.day), trailing = { Text("${s.done} of ${s.shown}", style = MaterialTheme.typography.bodyLarge) }) } } }
            }
        }
    }
}

fun test(vm: MainModel, r: Reminder) {
    Engine.launch { preview(r) }
    vm.say(if (notificationsOn(vm.getApplication())) "Test notification sent" else "Notifications are blocked for this app")
}
