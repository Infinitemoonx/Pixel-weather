package com.pixel.meteo

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.pixel.meteo.core.format.WeatherFormatter
import com.pixel.meteo.data.local.WeatherPrefsStore
import com.pixel.meteo.domain.calc.WeatherUtils

class WeatherCompactWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        updateWidgets(context, appWidgetManager, appWidgetIds)
        WeatherSyncWorker.syncSchedule(context)
        WeatherClockWidgetProvider.fetchWeatherAsync(context)
    }

    companion object {
        fun updateAllWidgets(context: Context) {
            val appCtx = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appCtx)
            val cn = ComponentName(appCtx, WeatherCompactWidgetProvider::class.java)
            val ids = mgr.getAppWidgetIds(cn)
            if (ids != null && ids.isNotEmpty()) {
                updateWidgets(appCtx, mgr, ids)
            }
        }

        fun getActiveWidgetCount(context: Context): Int {
            val appCtx = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appCtx)
            val cn = ComponentName(appCtx, WeatherCompactWidgetProvider::class.java)
            return mgr.getAppWidgetIds(cn)?.size ?: 0
        }

        private fun updateWidgets(
            context: Context,
            mgr: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            for (appWidgetId in appWidgetIds) {
                val views = buildRemoteViews(context)
                mgr.updateAppWidget(appWidgetId, views)
            }
        }

        private fun buildRemoteViews(context: Context): RemoteViews {
            val prefs = WeatherPrefsStore(context)
            val views = RemoteViews(context.packageName, R.layout.widget_weather_compact)
            views.setInt(
                R.id.widget_compact_root,
                "setBackgroundResource",
                WeatherPrefsStore.getWidgetBgRes(prefs.getWidgetTheme())
            )

            val tempUnit = prefs.getTempUnit()
            val shortCity = WeatherFormatter.shortCityName(prefs.getCityName())
            views.setTextViewText(R.id.wc_city, shortCity)

            if (prefs.hasWeather()) {
                val tempC = prefs.getTempC()
                val maxC = prefs.getTempMaxC()
                val minC = prefs.getTempMinC()
                val code = prefs.getWeatherCode()
                val isDay = prefs.getIsDay()
                val meta = WeatherUtils.getWeatherMeta(code, isDay)

                views.setImageViewResource(R.id.wc_icon, WeatherPrefsStore.getWeatherIconRes(code, isDay))
                views.setTextViewText(R.id.wc_temp, WeatherPrefsStore.formatWidgetTemp(tempC, tempUnit, false))
                views.setTextColor(R.id.wc_temp, WeatherUtils.getTempColorInt(tempC.toDouble()))
                views.setTextViewText(R.id.wc_desc, meta.label)
                views.setTextViewText(
                    R.id.wc_range,
                    "${WeatherPrefsStore.formatWidgetTemp(minC, tempUnit, false)}/${WeatherPrefsStore.formatWidgetTemp(maxC, tempUnit, false)}"
                )
            } else {
                views.setImageViewResource(R.id.wc_icon, R.drawable.ic_pixel_clear_day)
                views.setTextViewText(R.id.wc_temp, "--°")
                views.setTextColor(R.id.wc_temp, 0xFFF2C14E.toInt())
                views.setTextViewText(R.id.wc_desc, "同步中")
                views.setTextViewText(R.id.wc_range, "--/--")
            }

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val launchPi = PendingIntent.getActivity(
                context,
                20,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_compact_root, launchPi)

            val refreshIntent = Intent(context, WeatherClockWidgetProvider::class.java).apply {
                action = WeatherClockWidgetProvider.ACTION_WIDGET_REFRESH
            }
            val refreshPi = PendingIntent.getBroadcast(
                context,
                21,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.wc_btn_refresh, refreshPi)

            return views
        }
    }
}
