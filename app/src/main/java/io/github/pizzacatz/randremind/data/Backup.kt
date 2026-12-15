package io.github.pizzacatz.randremind.data

import android.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import java.util.zip.InflaterInputStream

@Serializable
data class BackupFile(
    val format: String = "randremind-3",
    val reminders: List<Reminder>,
    val defaults: Reminder? = null,
    val places: List<Place> = emptyList(),
    val patterns: List<VibratePattern> = emptyList(),
    val icons: List<CustomIcon> = emptyList(),
    val settings: Settings? = null,
    val logs: Map<String, List<LogEntry>> = emptyMap(),
    /** Image and icon files, base64. */
    val files: Map<String, String> = emptyMap(),
)

object Backup {
    fun export(d: AppData, ids: Set<String>, withLog: Boolean, withDefaults: Boolean): String {
        val chosen = d.reminders.filter { it.id in ids }
        val files = buildMap {
            chosen.mapNotNull { it.image }.forEach { n -> Store.imageFile(n).takeIf { it.exists() }?.let { put("image/$n", Base64.encodeToString(it.readBytes(), Base64.NO_WRAP)) } }
            d.icons.forEach { i -> Store.iconFile(i.id).takeIf { it.exists() }?.let { put("icon/${i.id}", Base64.encodeToString(it.readBytes(), Base64.NO_WRAP)) } }
        }
        return AppJson.encodeToString(BackupFile.serializer(), BackupFile(
            reminders = chosen, defaults = d.defaults.takeIf { withDefaults }, places = d.places, patterns = d.patterns, icons = d.icons,
            settings = d.settings.takeIf { withDefaults }, logs = if (withLog) chosen.associate { it.id to Store.readLog(it.id) } else emptyMap(), files = files,
        ))
    }

    /** Reads our own backups and those made by the original app (plain or zlib-compressed). */
    fun parse(bytes: ByteArray): BackupFile {
        val text = if (bytes.firstOrNull() == 0x78.toByte()) inflate(bytes) else bytes.decodeToString()
        val json = Json.parseToJsonElement(text.trim().removePrefix("﻿"))
        return if ((json as? JsonObject)?.get("format") != null) AppJson.decodeFromJsonElement(BackupFile.serializer(), json) else Legacy.convert(json)
    }

    private fun inflate(b: ByteArray): String {
        val out = ByteArrayOutputStream()
        InflaterInputStream(b.inputStream()).use { i ->
            val buf = ByteArray(16_384)
            while (true) { val n = i.read(buf); if (n < 0) break; out.write(buf, 0, n); check(out.size() < 50_000_000) { "Backup is too large" } }
        }
        return out.toString("UTF-8")
    }

    /** Adds the chosen reminders. One that already exists is replaced only if [replace], otherwise added as a copy. */
    fun import(b: BackupFile, ids: Set<String>, replace: Boolean, withDefaults: Boolean) {
        // File names come from outside: accept plain names only, never paths.
        val safe = Regex("[A-Za-z0-9._-]+")
        b.files.forEach { (k, v) ->
            val name = k.substringAfter('/')
            if (!safe.matches(name) || name.startsWith(".")) return@forEach
            val f = if (k.startsWith("icon/")) Store.iconFile(name) else Store.imageFile(name)
            if (!f.exists()) f.writeBytes(Base64.decode(v, Base64.NO_WRAP))
        }
        Store.update { d ->
            val incoming = b.reminders.filter { it.id in ids }.map { r ->
                val clean = r.copy(image = r.image?.takeIf { safe.matches(it) }, customIcon = r.customIcon?.takeIf { safe.matches(it) })
                if (d.reminder(r.id) != null && !replace) clean.copy(id = UUID.randomUUID().toString()) else if (!safe.matches(r.id)) clean.copy(id = UUID.randomUUID().toString()) else clean
            }
            val replaced = incoming.map { it.id }.toSet()
            d.copy(
                reminders = d.reminders.map { r -> incoming.find { it.id == r.id } ?: r } + incoming.filter { d.reminder(it.id) == null },
                state = d.state - replaced,
                places = d.places + b.places.filter { p -> d.places.none { it.id == p.id } },
                patterns = d.patterns + b.patterns.filter { p -> d.patterns.none { it.id == p.id } },
                icons = d.icons + b.icons.filter { p -> safe.matches(p.id) && d.icons.none { it.id == p.id } },
                defaults = if (withDefaults && b.defaults != null) b.defaults.copy(id = "default") else d.defaults,
                settings = if (withDefaults && b.settings != null) b.settings else d.settings,
            )
        }
        b.logs.forEach { (id, log) -> if (id in ids && safe.matches(id) && Store.readLog(id).isEmpty()) Store.writeLog(id, log) }
    }

    fun logCsv(d: AppData, ids: Set<String>): String = buildString {
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        appendLine("reminder,id,timestamp,time,event")
        d.reminders.filter { it.id in ids }.forEach { r ->
            Store.readLog(r.id).forEach { e -> appendLine("${q(r.name)},${r.id},${e.at},${java.time.Instant.ofEpochMilli(e.at).atZone(java.time.ZoneId.systemDefault()).toOffsetDateTime()},${q(e.type.label)}") }
        }
    }
}

/** Converts reminders saved by the original app, versions 1.3 to 2.1. Field names are theirs. */
object Legacy {
    fun convert(root: JsonElement): BackupFile {
        val found = mutableListOf<JsonObject>()
        fun walk(e: JsonElement) {
            when (e) {
                is JsonObject -> if ("uniqueName" in e && "startTime" in e) found += e else e.values.forEach(::walk)
                is JsonArray -> e.forEach(::walk)
                else -> Unit
            }
        }
        walk(root)
        require(found.isNotEmpty()) { "No reminders in this file" }
        val (defaults, reminders) = found.partition { it.str("uniqueName") == "DEFAULT_REMINDER" }
        return BackupFile(reminders = reminders.map(::reminder), defaults = defaults.firstOrNull()?.let(::reminder))
    }

    private fun JsonObject.str(k: String) = (get(k) as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(k: String) = (get(k) as? JsonPrimitive)?.intOrNull
    private fun JsonObject.bool(k: String) = (get(k) as? JsonPrimitive)?.booleanOrNull
    private fun JsonObject.list(k: String) = get(k) as? JsonArray
    private fun JsonObject.flags(k: String) = list(k)?.mapIndexedNotNull { i, e -> i.takeIf { e.jsonPrimitive.booleanOrNull == true } }
    private fun date(e: JsonElement?) = (e as? JsonObject)?.let { runCatching { LocalDate.of(it.int("year")!!, it.int("month")!! + 1, it.int("dayOfMonth")!!) }.getOrNull() }
    private fun time(e: JsonElement?) = (e as? JsonObject)?.let { runCatching { LocalTime.of(it.int("hour")!!, it.int("minute")!!) }.getOrNull() }
    private inline fun <reified T : Enum<T>> named(v: String?): T? = v?.let { x -> enumValues<T>().find { it.name == x || it.name + "S" == x } }
    private fun snooze(v: String?) = v?.removePrefix("MIN_")?.toIntOrNull() ?: 0

    private fun reminder(o: JsonObject): Reminder {
        val d = Reminder()
        val old = (o.int("numberPerDay") ?: -1) > 0 && "triggerMode" !in o // 1.x layout
        val days = o.flags(if (old) "daysToRun" else "daysOfWeek")?.map { if (it == 0) 7 else it }?.toSet() // theirs: 0 = Sunday
        val weeks = o.flags(if (old) "weeksToRun" else "weeksOfMonth")
        val mode = if (old) (if (o.bool("rangeTiming") != false) TriggerMode.RANDOM else TriggerMode.SPECIFIC) else named<TriggerMode>(o.str("triggerMode"))
        return Reminder(
            id = o.str("uniqueName")?.takeIf { Regex("[A-Za-z0-9-]+").matches(it) } ?: d.id,
            title = o.str("title").orEmpty(), enabled = o.bool("enabled") ?: true, note = o.str("note").orEmpty(),
            messageSource = named<MessageSource>(o.str("messageSource")) ?: d.messageSource,
            messages = o.list("messageList")?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty().filter { it.isNotBlank() },
            messagesInOrder = o.bool("messageInOrder") ?: false,
            rssUrl = o.str("rssSourceLink").orEmpty(), rssOpensLink = o.bool("rssClickEnable") ?: false,
            filter = if (o.str("filterType") == "MANUAL") FilterType.DATES else FilterType.NORMAL,
            startDate = date(o["startDate"]) ?: d.startDate, endDate = date(o["endDate"]).takeIf { o.bool("endEnable") == true },
            daysOfWeek = days ?: d.daysOfWeek, daysOfMonth = o.flags("daysOfMonth")?.map { it + 1 }?.toSet() ?: d.daysOfMonth,
            weeksOfMonth = if (weeks == null || 0 in weeks) emptySet() else weeks.map { it - 1 }.toSet(),
            months = o.flags("monthsOfYear")?.map { it + 1 }?.toSet() ?: d.months,
            repeatCount = o.int("repeatCount") ?: 1, repeatUnit = named<RepeatUnit>(o.str("repeatType")) ?: d.repeatUnit,
            dates = o.list("daysOfYear1")?.mapNotNull(::date).orEmpty(),
            mode = mode ?: d.mode, startTime = time(o["startTime"]) ?: d.startTime, endTime = time(o["endTime"]) ?: d.endTime,
            count = (if (old) o.int("numberPerDay") else o.int("triggerCount")) ?: d.count, period = named<Period>(o.str("triggerPeriod")) ?: d.period,
            times = o.list("specificTimeList")?.mapNotNull(::time).orEmpty().sorted(),
            intervalMinutes = (o.int("intervalCount") ?: 30) * if (o.str("intervalPeriod")?.startsWith("HOUR") == true) 60 else 1,
            speakTime = o.bool("speakTime") ?: false, speakTitle = o.bool("speakTitle") ?: false, speakMessage = o.bool("speakMessage") ?: false,
            vibrate = o.str("notificationVibratePattern")?.let { v -> VIBRATIONS.find { it.first.uppercase().replace(' ', '_') == v }?.first ?: if (v == "DISABLED") "Off" else null } ?: "Short",
            led = o.bool("notificationLED") ?: true, ledColor = o.int("notificationLEDColorInt") ?: d.ledColor,
            icon = ((o.int("notificationIconIndex") ?: 0) + 1).coerceIn(1, 72), accent = o.int("notificationAccentColor") ?: d.accent,
            priority = named<Priority>(o.str("notificationPriority")) ?: d.priority, category = named<Category>(o.str("notificationCategory")) ?: d.category,
            snooze = snooze(o.str("snooze")), autoSnooze = snooze(o.str("autoSnooze")),
        )
    }
}
