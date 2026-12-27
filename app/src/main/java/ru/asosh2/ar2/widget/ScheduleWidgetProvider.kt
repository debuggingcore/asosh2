package ru.asosh2.ar2.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.widget.RemoteViews
import ru.asosh2.ar2.MainActivity
import ru.asosh2.ar2.R
import ru.asosh2.ar2.data.ScheduleEvaluator
import ru.asosh2.ar2.data.ScheduleRepository
import java.util.Calendar
import java.util.concurrent.Executors

class ScheduleWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_REFRESH = "ru.asosh2.ar2.ACTION_WIDGET_REFRESH"
        const val ACTION_TICK = "ru.asosh2.ar2.ACTION_WIDGET_TICK"
        private const val ALARM_REQUEST_CODE = 7021

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, ScheduleWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return

            val repo = ScheduleRepository(context)
            val schedule = repo.getActiveSchedule()
            val now = Calendar.getInstance()
            val isDark = isDarkMode(context, repo.getThemeMode())
            val layoutId = if (isDark) R.layout.widget_schedule_dark else R.layout.widget_schedule

            val nextTransition = if (schedule != null) {
                ScheduleEvaluator.evaluate(schedule, now).nextTransitionMillis
            } else {
                null
            }

            for (appWidgetId in ids) {
                val views = RemoteViews(context.packageName, layoutId)

                if (schedule == null) {
                    views.setTextViewText(R.id.wClassShift, "Ар2")
                    views.setTextViewText(R.id.wStatusBadge, "НЕТ")
                    views.setTextViewText(R.id.wTitle, "Нет расписания")
                    views.setTextViewText(R.id.wRoom, "-")
                    views.setTextViewText(R.id.wTargetTime, "")
                    views.setTextViewText(R.id.wNext, "Откройте приложение и добавьте ссылку")
                    views.setProgressBar(R.id.wProgress, 100, 0, false)
                } else {
                    val snapshot = ScheduleEvaluator.evaluate(schedule, now)
                    val headerRight = if (schedule.shift.isNotBlank()) {
                        "${schedule.className} | ${schedule.shift}"
                    } else {
                        schedule.className
                    }
                    views.setTextViewText(R.id.wClassShift, headerRight)
                    views.setTextViewText(R.id.wStatusBadge, snapshot.shortBadge)
                    views.setTextViewText(R.id.wTitle, snapshot.title)
                    views.setTextViewText(R.id.wRoom, snapshot.roomBadge)
                    views.setTextViewText(R.id.wTargetTime, snapshot.targetTimeLabel)
                    views.setTextViewText(R.id.wNext, snapshot.nextPlain)
                    views.setProgressBar(R.id.wProgress, 100, snapshot.progress, false)
                }

                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val openPending = PendingIntent.getActivity(
                    context,
                    0,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.wRoot, openPending)

                val refreshIntent = Intent(context, ScheduleWidgetProvider::class.java).apply {
                    action = ACTION_REFRESH
                }
                val refreshPending = PendingIntent.getBroadcast(
                    context,
                    1,
                    refreshIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.wRefresh, refreshPending)

                manager.updateAppWidget(appWidgetId, views)
            }

            scheduleNextTick(context, nextTransition)
        }

        private fun isDarkMode(context: Context, themePref: String): Boolean {
            return when (themePref) {
                "dark" -> true
                "light" -> false
                else -> {
                    val mask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                    mask == Configuration.UI_MODE_NIGHT_YES
                }
            }
        }

        private fun scheduleNextTick(context: Context, nextTransitionMillis: Long?) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val tickIntent = Intent(context, ScheduleWidgetProvider::class.java).apply {
                action = ACTION_TICK
            }
            val pending = PendingIntent.getBroadcast(
                context,
                ALARM_REQUEST_CODE,
                tickIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val now = System.currentTimeMillis()
            val periodic = now + 2 * 60 * 1000L
            val triggerAt = if (nextTransitionMillis != null && nextTransitionMillis > now) {
                minOf(periodic, nextTransitionMillis + 1500L)
            } else {
                periodic
            }

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC, triggerAt, pending)
                } else {
                    alarmManager.set(AlarmManager.RTC, triggerAt, pending)
                }
            } catch (_: SecurityException) {
                alarmManager.set(AlarmManager.RTC, triggerAt, pending)
            }
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        updateAll(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_TICK -> updateAll(context)
            ACTION_REFRESH -> {
                val pendingResult = goAsync()
                Executors.newSingleThreadExecutor().execute {
                    try {
                        val repo = ScheduleRepository(context)
                        repo.refreshActiveSchedule()
                    } catch (_: Exception) {
                    } finally {
                        updateAll(context)
                        pendingResult.finish()
                    }
                }
            }
        }
    }
}
