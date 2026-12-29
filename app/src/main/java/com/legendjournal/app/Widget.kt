package com.legendjournal.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.concurrent.thread

/** Shows counts only, never your words, because anyone can see your home screen. */
class JournalWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        val app = context.applicationContext
        thread { try { refresh(app) } finally { pending.finish() } }
    }

    companion object {
        private fun open(context: Context, tab: Int) = PendingIntent.getActivity(context, 100 + tab,
            Intent(context, MainActivity::class.java).putExtra("tab", tab)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        /** Reads the database, so call it off the main thread. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, JournalWidget::class.java))
            if (ids.isEmpty()) return
            val dao = Db.get(context).dao()
            val today = LocalDate.now()
            val day = today.toString()
            val questIds = traitsFrom(traitNames(dao)).map { it.id }.filter { it != 8 }
            val quests = questIds.count { dao.setting("done_${day}_$it").let { v -> v == "1" || v == "rest" } }
            val views = RemoteViews(context.packageName, R.layout.widget)
            views.setTextViewText(R.id.date, today.format(DateTimeFormatter.ofPattern("EEE, MMM d")))
            views.setTextViewText(R.id.summary, "$quests of ${questIds.size} quests  |  entries: ${dao.entriesNow(day).size}")
            views.setProgressBar(R.id.progress, questIds.size, quests, false)
            views.setOnClickPendingIntent(R.id.add, open(context, 0))
            views.setOnClickPendingIntent(R.id.quests, open(context, 3))
            manager.updateAppWidget(ids, views)
        }
    }
}
