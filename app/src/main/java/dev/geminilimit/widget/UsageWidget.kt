package dev.geminilimit.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.text.format.DateUtils
import android.view.View
import android.widget.RemoteViews

class UsageWidget : AppWidgetProvider() {

    override fun onEnabled(ctx: Context) {
        UsageWorker.schedule(ctx)
        UsageWorker.refreshNow(ctx)
    }

    override fun onDisabled(ctx: Context) {
        UsageWorker.cancel(ctx)
    }

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val views = build(ctx)
        ids.forEach { mgr.updateAppWidget(it, views) }
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == ACTION_REFRESH) UsageWorker.refreshNow(ctx)
    }

    companion object {
        const val ACTION_REFRESH = "dev.geminilimit.widget.REFRESH"

        /** View ids for one provider's block in widget_usage.xml. */
        private class Ids(
            val block: Int, val sub: Int,
            val fivePct: Int, val fiveBar: Int,
            val weekPct: Int, val weekBar: Int,
        )


        private val IDS = mapOf(
            Provider.GEMINI to Ids(
                R.id.g_block, R.id.g_sub, R.id.g_five_pct, R.id.g_five_bar, R.id.g_week_pct, R.id.g_week_bar
            ),
            Provider.CLAUDE to Ids(
                R.id.c_block, R.id.c_sub, R.id.c_five_pct, R.id.c_five_bar, R.id.c_week_pct, R.id.c_week_bar
            ),
        )

        fun refreshAll(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, UsageWidget::class.java))
            val views = build(ctx)
            ids.forEach { mgr.updateAppWidget(it, views) }
        }

        fun colorFor(pct: Int, limit: Int): Int = when {
            pct < 0 -> Color.parseColor("#9AA0A6")
            pct < 50 -> Color.parseColor("#6EE7B7")
            pct < limit -> Color.parseColor("#FFB74D")
            pct < 95 -> Color.parseColor("#FF7043")
            else -> Color.parseColor("#EF5350")
        }

        private fun build(ctx: Context): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget_usage)
            val limit = UsageStore.threshold(ctx)
            var newest = 0L

            for ((p, ids) in IDS) {
                if (!UsageStore.isEnabled(ctx, p)) {
                    v.setViewVisibility(ids.block, View.GONE)
                    continue
                }
                v.setViewVisibility(ids.block, View.VISIBLE)
                val u = UsageStore.load(ctx, p)
                newest = maxOf(newest, u.updatedAt)

                fun window(pctId: Int, barId: Int, pct: Int) {
                    v.setTextViewText(pctId, if (pct < 0) "–" else "$pct%")
                    v.setTextColor(pctId, colorFor(pct, limit))
                    v.setProgressBar(barId, 100, pct.coerceAtLeast(0), false)
                }
                window(ids.fivePct, ids.fiveBar, u.fiveHour)
                window(ids.weekPct, ids.weekBar, u.weekly)

                val sub = when {
                    u.error.isNotBlank() -> "⚠ " + u.error
                    else -> listOf(
                        u.fiveHourReset.takeIf { it.isNotBlank() }?.let { "5h $it" },
                        u.weeklyReset.takeIf { it.isNotBlank() }?.let { "ned $it" },
                    ).filterNotNull().joinToString(" · ")
                }
                v.setTextViewText(ids.sub, sub)
            }

            v.setTextViewText(
                R.id.status,
                if (newest == 0L) ctx.getString(R.string.never_updated)
                else DateUtils.getRelativeTimeSpanString(
                    newest, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
                )
            )

            val refresh = Intent(ctx, UsageWidget::class.java).setAction(ACTION_REFRESH)
            v.setOnClickPendingIntent(
                R.id.refresh,
                PendingIntent.getBroadcast(
                    ctx, 0, refresh, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            v.setOnClickPendingIntent(
                R.id.root,
                PendingIntent.getActivity(
                    ctx, 1, Intent(ctx, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            return v
        }
    }
}
