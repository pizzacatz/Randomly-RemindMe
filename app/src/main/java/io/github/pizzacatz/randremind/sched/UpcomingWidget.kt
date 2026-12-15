package io.github.pizzacatz.randremind.sched

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import io.github.pizzacatz.randremind.R
import io.github.pizzacatz.randremind.data.Store
import io.github.pizzacatz.randremind.ui.Fmt

class UpcomingWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = update(context)

    companion object {
        private val rows = listOf(
            Triple(R.id.row1, R.id.title1, R.id.time1), Triple(R.id.row2, R.id.title2, R.id.time2), Triple(R.id.row3, R.id.title3, R.id.time3),
            Triple(R.id.row4, R.id.title4, R.id.time4), Triple(R.id.row5, R.id.title5, R.id.time5),
        )

        fun update(c: Context) {
            val m = AppWidgetManager.getInstance(c) ?: return
            val ids = m.getAppWidgetIds(ComponentName(c, UpcomingWidget::class.java))
            if (ids.isEmpty()) return
            val d = Store.now
            val next = d.reminders.mapNotNull { r -> Engine.nextTime(d, r)?.let { r to it } }.sortedBy { it.second }
            val v = RemoteViews(c.packageName, R.layout.widget)
            v.setViewVisibility(R.id.empty, if (next.isEmpty()) View.VISIBLE else View.GONE)
            rows.forEachIndexed { i, (row, title, time) ->
                val item = next.getOrNull(i)
                v.setViewVisibility(row, if (item == null) View.GONE else View.VISIBLE)
                if (item != null) { v.setTextViewText(title, item.first.name); v.setTextViewText(time, Fmt.next(c, d.settings, item.first, item.second)) }
            }
            v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, 1, Engine.openAppIntent(c, null), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            m.updateAppWidget(ids, v)
        }
    }
}
