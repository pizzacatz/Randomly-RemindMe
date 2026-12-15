package io.github.pizzacatz.randremind.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.pizzacatz.randremind.data.*
import io.github.pizzacatz.randremind.sched.*
import java.time.LocalDate

data class Stats(val label: String, val counts: Map<LogType, Int>) {
    operator fun get(t: LogType) = counts[t] ?: 0
    val percent get() = if (get(LogType.SHOWN) == 0) 0 else (get(LogType.COMPLETED) * 100 / get(LogType.SHOWN)).coerceAtMost(100)
}
fun stats(label: String, log: List<LogEntry>) = Stats(label, log.groupingBy { it.type }.eachCount())

@Composable
fun SummaryScreen(vm: MainModel, d: AppData, r: Reminder) {
    val version by Store.logVersion.collectAsState()
    val log = remember(r.id, version) { Store.readLog(r.id) }
    val rows = remember(log) {
        val byDay = log.groupBy { Engine.local(it.at).toLocalDate() }
        listOf(stats("Lifetime", log)) + byDay.keys.sortedDescending().take(60).map { stats(Fmt.day(it), byDay[it]!!) }
    }
    var menu by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf("") }
    when (ask) {
        "delete" -> Confirm("Delete reminder?", "“${r.name}” and its log will be deleted.", "Delete", { ask = "" }) { vm.back(); Engine.launch { delete(r.id); Store.clearLog(r.id) } }
        "clear" -> Confirm("Clear log?", "All recorded history for this reminder will be removed.", "Clear", { ask = "" }) { Store.clearLog(r.id) }
    }
    Page("Summary", vm::back, actions = {
        IconButton({ ask = "delete" }) { Icon(Icons.Default.Delete, "Delete") }
        IconButton({ Engine.launch { preview(r) } }) { Icon(Icons.Default.PlayArrow, "Preview") }
        IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "More options") }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text("Duplicate") }, { menu = false; vm.duplicate(r); vm.back() })
            DropdownMenuItem({ Text("Clear log") }, { menu = false; ask = "clear" })
        }
    }, fab = { FloatingActionButton({ vm.edit(r) }) { Icon(Icons.Default.Edit, "Edit") } }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(8.dp, 8.dp, 8.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { ReminderCard(d, r) { vm.edit(r) } }
            r.image?.let { name -> item { remember(name) { BitmapFactory.decodeFile(Store.imageFile(name).path)?.asImageBitmap() }?.let { Image(it, null, Modifier.fillMaxWidth().heightIn(max = 240.dp)) } } }
            if (r.note.isNotBlank()) item { Text(r.note, Modifier.padding(8.dp)) }
            items(rows, key = { it.label }) { s ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row { Text(s.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text("${s.percent}%", style = MaterialTheme.typography.titleMedium) }
                        listOf(LogType.SHOWN, LogType.COMPLETED, LogType.DISMISSED, LogType.SHOWN_AGAIN, LogType.SNOOZED).forEach { t -> Row { Text(t.label, Modifier.weight(1f)); Text("${s[t]}") } }
                    }
                }
            }
        }
    }
}
