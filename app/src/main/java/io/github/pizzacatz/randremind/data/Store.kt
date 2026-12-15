package io.github.pizzacatz.randremind.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import java.io.File

val AppJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

/** Single source of truth: one JSON document, held in memory and written atomically on every change. */
object Store {
    private lateinit var dir: File
    private val file by lazy { AtomicFile(File(dir, "data.json")) }
    private val _data = MutableStateFlow(AppData())
    val data: StateFlow<AppData> = _data
    val now get() = _data.value
    /** Bumped whenever any log changes so the summary can refresh. */
    val logVersion = MutableStateFlow(0)

    fun init(context: Context) {
        dir = context.filesDir
        if (file.baseFile.exists()) try {
            _data.value = AppJson.decodeFromString(file.readFully().decodeToString())
        } catch (e: Exception) {
            // Never overwrite data we could not read.
            Log.e("Store", "Unreadable data file, keeping a copy", e)
            file.baseFile.copyTo(File(dir, "data.unreadable.${System.currentTimeMillis()}.json"))
        }
    }

    @Synchronized
    fun update(change: (AppData) -> AppData): AppData {
        val next = change(_data.value)
        if (next != _data.value) {
            _data.value = next
            val out = file.startWrite()
            try {
                out.write(AppJson.encodeToString(AppData.serializer(), next).encodeToByteArray())
                file.finishWrite(out)
            } catch (e: Exception) {
                file.failWrite(out)
                throw e
            }
        }
        return next
    }

    fun updateState(id: String, change: (RunState) -> RunState) =
        update { if (it.reminder(id) == null) it else it.copy(state = it.state + (id to change(it.stateOf(id)))) }

    fun updateSettings(change: (Settings) -> Settings) = update { it.copy(settings = change(it.settings)) }

    fun imageFile(name: String) = File(File(dir, "images").apply { mkdirs() }, name)
    fun iconFile(id: String) = File(File(dir, "icons").apply { mkdirs() }, "$id.png")

    // Logs: one small append-only file per reminder, "epochMillis TYPE" per line.
    private fun logFile(id: String) = File(File(dir, "logs").apply { mkdirs() }, "$id.log")

    @Synchronized
    fun log(id: String, type: LogType, at: Long = System.currentTimeMillis()) {
        logFile(id).appendText("$at ${type.name}\n")
        logVersion.value++
    }

    @Synchronized
    fun readLog(id: String): List<LogEntry> {
        val f = logFile(id)
        if (!f.exists()) return emptyList()
        return f.readLines().mapNotNull { line ->
            val p = line.split(' ')
            val type = LogType.entries.find { it.name == p.getOrNull(1) }
            val at = p[0].toLongOrNull()
            if (type != null && at != null) LogEntry(at, type) else null
        }
    }

    @Synchronized
    fun writeLog(id: String, entries: List<LogEntry>) {
        logFile(id).writeText(entries.joinToString("") { "${it.at} ${it.type.name}\n" })
        logVersion.value++
    }

    @Synchronized
    fun clearLog(id: String) { logFile(id).delete(); logVersion.value++ }
}
