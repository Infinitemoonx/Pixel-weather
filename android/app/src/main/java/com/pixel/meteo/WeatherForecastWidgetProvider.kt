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

class WeatherForecastWidgetProvider : AppWidgetProvider() {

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
        private val LABEL_IDS = intArrayOf(
            R.id.wf_label_0, R.id.wf_label_1, R.id.wf_label_2, R.id.wf_label_3, R.id.wf_label_4
        )
        private val ICON_IDS = intArrayOf(
            R.id.wf_icon_0, R.id.wf_icon_1, R.id.wf_icon_2, R.id.wf_icon_3, R.id.wf_icon_4
        )
        private val HI_IDS = intArrayOf(
            R.id.wf_hi_0, R.id.wf_hi_1, R.id.wf_hi_2, R.id.wf_hi_3, R.id.wf_hi_4
        )
        private val LO_IDS = intArrayOf(
            R.id.wf_lo_0, R.id.wf_lo_1, R.id.wf_lo_2, R.id.wf_lo_3, R.id.wf_lo_4
        )

        fun updateAllWidgets(context: Context) {
            val appCtx = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appCtx)
            val cn = ComponentName(appCtx, WeatherForecastWidgetProvider::class.java)
            val ids = mgr.getAppWidgetIds(cn)
            if (ids != null && ids.isNotEmpty()) {
                updateWidgets(appCtx, mgr, ids)
            }
        }

        fun getActiveWidgetCount(context: Context): Int {
            val appCtx = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appCtx)
            val cn = ComponentName(appCtx, WeatherForecastWidgetProvider::class.java)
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
            val views = RemoteViews(context.packageName, R.layout.widget_weather_forecast)
            views.setInt(
                R.id.widget_forecast_root,
                "setBackgroundResource",
                WeatherPrefsStore.getWidgetBgRes(prefs.getWidgetTheme())
            )

            val tempUnit = prefs.getTempUnit()
            val shortCity = WeatherFormatter.shortCityName(prefs.getCityName())

            if (prefs.hasWeather()) {
                val tempC = prefs.getTempC()
                val code = prefs.getWeatherCode()
                val isDay = prefs.getIsDay()
                val meta = WeatherUtils.getWeatherMeta(code, isDay)
                views.setTextViewText(R.id.wf_city_desc, "$shortCity · ${meta.label}")
                views.setTextViewText(R.id.wf_now_temp, WeatherPrefsStore.formatWidgetTemp(tempC, tempUnit, true))
                views.setTextColor(R.id.wf_now_temp, WeatherUtils.getTempColorInt(tempC.toDouble()))
            } else {
                views.setTextViewText(R.id.wf_city_desc, "$shortCity · 同步中")
                views.setTextViewText(R.id.wf_now_temp, "--" + if (tempUnit == "F") "°F" else "°C")
            }

            val summaries = prefs.getWidgetDailySummaries()
            for (i in 0 until 5) {
                val item = summaries.getOrNull(i) ?: continue
                views.setTextViewText(LABEL_IDS[i], item.dayLabel)
                views.setImageViewResource(ICON_IDS[i], WeatherPrefsStore.getWeatherIconRes(item.weatherCode, 1))
                views.setTextViewText(HI_IDS[i], WeatherPrefsStore.formatWidgetTemp(item.maxC, tempUnit, false))
                views.setTextViewText(LO_IDS[i], WeatherPrefsStore.formatWidgetTemp(item.minC, tempUnit, false))
            }

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val launchPi = PendingIntent.getActivity(
                context,
                30,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_forecast_root, launchPi)

            val refreshIntent = Intent(context, WeatherClockWidgetProvider::class.java).apply {
                action = WeatherClockWidgetProvider.ACTION_WIDGET_REFRESH
            }
            val refreshPi = PendingIntent.getBroadcast(
                context,
                31,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.wf_btn_refresh, refreshPi)

            return views
        }
    }
}
