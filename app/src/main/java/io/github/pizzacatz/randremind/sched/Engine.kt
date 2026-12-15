package io.github.pizzacatz.randremind.sched

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import io.github.pizzacatz.randremind.MainActivity
import io.github.pizzacatz.randremind.data.*
import io.github.pizzacatz.randremind.net.Rss
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Decides what fires and when. Keeps exactly one system alarm, set for the soonest event of any reminder. */
object Engine {
    private const val TAG = "Engine"
    private lateinit var app: Context

    fun init(context: Context) { app = context.applicationContext }

    fun millis(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    fun local(ms: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault())

    /** Next time this reminder will appear, for display. */
    fun nextTime(d: AppData, r: Reminder): LocalDateTime? {
        if (!r.enabled) return null
        val s = d.stateOf(r.id)
        return listOfNotNull(s.plan.firstOrNull(), s.snoozeAt?.let(::local), s.autoSnoozeAt?.let(::local)).minOrNull()
    }

    /** Save an edited or new reminder and plan it from scratch. */
    fun save(r: Reminder) {
        Store.update { d ->
            val list = if (d.reminder(r.id) == null) d.reminders + r else d.reminders.map { if (it.id == r.id) r else it }
            d.copy(reminders = list, state = d.state + (r.id to d.stateOf(r.id).copy(
                plan = emptyList(), plannedThrough = null,
                snoozeAt = if (r.enabled) d.stateOf(r.id).snoozeAt else null,
                autoSnoozeAt = if (r.enabled) d.stateOf(r.id).autoSnoozeAt else null)))
        }
        if (!r.enabled) Notifier.cancel(app, r.id)
        refresh()
        Geo.sync(app)
    }

    fun setEnabled(id: String, on: Boolean) { Store.now.reminder(id)?.let { save(it.copy(enabled = on)) } }

    fun delete(id: String) {
        Notifier.cancel(app, id)
        Notifier.deleteChannels(app, id)
        Store.update { it.copy(reminders = it.reminders.filter { r -> r.id != id }, state = it.state - id) }
        refresh()
        Geo.sync(app)
    }

    /** Put back a reminder removed by [delete]. */
    fun restore(r: Reminder, position: Int, log: List<LogEntry>) {
        Store.update { d -> if (d.reminder(r.id) != null) d else d.copy(reminders = d.reminders.toMutableList().apply { add(position.coerceIn(0, size), r) }) }
        Store.writeLog(r.id, log)
        refresh()
        Geo.sync(app)
    }

    /** Drop one planned time, or put it back. */
    fun skip(id: String, at: LocalDateTime, undo: Boolean = false) {
        Store.updateState(id) { s -> s.copy(plan = if (undo) (s.plan + at).distinct().sorted() else s.plan - at) }
        refresh()
    }

    /** Randomness or first-day settings changed: every plan is stale. */
    fun replanAll() {
        Store.update { d -> d.copy(state = d.state.mapValues { it.value.copy(plan = emptyList(), plannedThrough = null) }) }
        refresh()
    }

    /** Top up plans, then point the single alarm at the soonest event. Safe to call at any time. */
    @Synchronized
    fun refresh() {
        val now = LocalDateTime.now()
        val d = Store.update { d ->
            d.copy(state = d.reminders.associate { r ->
                val s = d.stateOf(r.id)
                r.id to when {
                    !r.enabled -> s.copy(plan = emptyList(), plannedThrough = null, snoozeAt = null, autoSnoozeAt = null)
                    s.plan.isNotEmpty() -> s
                    else -> Planner.next(r, now, s.plannedThrough, d.settings).let { s.copy(plan = it?.times ?: emptyList(), plannedThrough = it?.through ?: s.plannedThrough) }
                }
            })
        }
        val next = d.reminders.filter { it.enabled }.flatMap { r ->
            d.stateOf(r.id).let { listOfNotNull(it.plan.firstOrNull()?.let(::millis), it.snoozeAt, it.autoSnoozeAt) }
        }.plus(Geo.pendingLingers(d)).minOrNull()
        setAlarm(next)
        UpcomingWidget.update(app)
    }

    private fun setAlarm(at: Long?) {
        val am = app.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(app, 0, Intent(app, AlarmReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (at == null) { am.cancel(pi); return }
        val exact = android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /** Fire everything that is due. Called on a background thread. */
    @Synchronized
    fun onAlarm() {
        val now = LocalDateTime.now()
        val nowMs = System.currentTimeMillis()
        for (r in Store.now.reminders) {
            if (!r.enabled) continue
            val s = Store.now.stateOf(r.id)
            val due = s.plan.filter { it <= now }
            if (due.isNotEmpty()) {
                Store.updateState(r.id) { it.copy(plan = it.plan.filter { t -> t > now }) }
                // After the phone was off: a fixed time is still worth showing, a missed random nudge is not.
                val fixed = r.mode == TriggerMode.SPECIFIC
                val late = Duration.between(due.last(), now).toMinutes()
                if (late <= (if (fixed) 12 * 60 else 10) && allowed(Store.now, r)) { fire(r, again = false); continue }
            }
            if (s.snoozeAt?.let { it <= nowMs } == true || s.autoSnoozeAt?.let { it <= nowMs } == true) fire(r, again = true)
        }
        Geo.checkLingers(app)
        Geo.sync(app)
        refresh()
    }

    fun allowed(d: AppData, r: Reminder): Boolean {
        val here = d.inside
        if (r.pluginCriteria && !d.stateOf(r.id).pluginAllowed) return false
        return (r.allowAny.isEmpty() || r.allowAny.any { it in here }) &&
            (r.allowAll.isEmpty() || here.containsAll(r.allowAll)) &&
            r.disallowAny.none { it in here } &&
            (r.disallowAll.isEmpty() || !here.containsAll(r.disallowAll))
    }

    private fun pick(size: Int, last: Int, inOrder: Boolean): Int = when {
        size <= 1 -> 0
        inOrder -> (last + 1).mod(size)
        else -> (0 until size).filter { it != last }.random() // never the same one twice running
    }

    /** Show a reminder now. [again] repeats the current message after a snooze. */
    @Synchronized
    fun fire(r: Reminder, again: Boolean) {
        val nowMs = System.currentTimeMillis()
        var s = Store.now.stateOf(r.id)
        if (!again) {
            if (r.messageSource == MessageSource.RSS) {
                val item = Rss.fetch(app, r)
                s = s.copy(message = item?.title ?: "", link = item?.link)
            } else {
                val i = pick(r.messages.size, s.messageIndex, r.messagesInOrder)
                s = s.copy(message = r.messages.getOrNull(i) ?: "", link = null, messageIndex = i)
            }
            s = s.copy(activeSince = nowMs)
        }
        s = s.copy(
            soundIndex = pick(r.sounds.size, s.soundIndex, r.soundsInOrder), snoozeAt = null,
            autoSnoozeAt = if (r.autoSnooze > 0) nowMs + r.autoSnooze * 60_000L else null, unseen = s.unseen + 1,
        )
        Store.updateState(r.id) { s.copy(plan = it.plan, plannedThrough = it.plannedThrough) }
        Log.i(TAG, "fire again=$again")
        Notifier.show(app, Store.now, r, s)
        Store.log(r.id, if (again) LogType.SHOWN_AGAIN else LogType.SHOWN, nowMs)
        if (r.speakTime || r.speakTitle || r.speakMessage) SpeakService.speak(app, r, s.message)
        if (!again) Outgoing.send(app, r, r.onTrigger, s.message)
    }

    fun preview(r: Reminder) {
        val s = RunState(message = if (r.messageSource == MessageSource.RSS) "Feed items appear here" else r.messages.randomOrNull() ?: "", soundIndex = if (r.sounds.isEmpty()) 0 else r.sounds.indices.random())
        Notifier.show(app, Store.now, r, s, preview = true)
        if (r.speakTime || r.speakTitle || r.speakMessage) SpeakService.speak(app, r, s.message)
    }

    /** The user answered a notification. */
    fun answer(id: String, action: NotifAction) {
        val r = Store.now.reminder(id) ?: return
        Notifier.cancel(app, id)
        val snooze = if (action == NotifAction.SNOOZE) (if (r.snooze > 0) r.snooze else 10) else 0
        Store.updateState(id) {
            it.copy(autoSnoozeAt = if (action == NotifAction.NOTHING) it.autoSnoozeAt else null, unseen = 0,
                snoozeAt = if (snooze > 0) System.currentTimeMillis() + snooze * 60_000L else null,
                activeSince = if (snooze > 0) it.activeSince else null)
        }
        when (action) {
            NotifAction.COMPLETE -> Store.log(id, LogType.COMPLETED)
            NotifAction.DISMISS -> Store.log(id, LogType.DISMISSED)
            NotifAction.SNOOZE -> Store.log(id, LogType.SNOOZED)
            NotifAction.NOTHING -> Unit
        }
        refresh()
    }

    fun openAppIntent(c: Context, id: String?): Intent = Intent(c, MainActivity::class.java)
        .putExtra("reminder", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
}
