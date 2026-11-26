package com.pixel.meteo

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.pixel.meteo.core.format.WeatherFormatter
import com.pixel.meteo.data.local.WeatherPrefsStore
import com.pixel.meteo.domain.calc.WeatherUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class WeatherClockWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        updateWidgets(context, appWidgetManager, appWidgetIds)
        WeatherSyncWorker.syncSchedule(context)
        val pendingResult = goAsync()
        SCOPE.launch {
            fetchAndRefreshAll(context.applicationContext, pendingResult)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        val views = buildRemoteViews(context, newOptions)
        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    override fun onReceive(context: Context, intent: Intent?) {
        super.onReceive(context, intent)
        if (intent?.action == ACTION_WIDGET_REFRESH) {
            updateAllWidgetTypes(context)
            val pendingResult = goAsync()
            SCOPE.launch {
                fetchAndRefreshAll(context.applicationContext, pendingResult)
            }
        }
    }

    companion object {
        const val ACTION_WIDGET_REFRESH = "com.pixel.meteo.ACTION_WIDGET_REFRESH"
        private val SCOPE = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun updateAllWidgets(context: Context) {
            val appCtx = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appCtx)
            val cn = ComponentName(appCtx, WeatherClockWidgetProvider::class.java)
            val ids = mgr.getAppWidgetIds(cn)
            if (ids != null && ids.isNotEmpty()) {
                updateWidgets(appCtx, mgr, ids)
            }
        }

        fun updateAllWidgetTypes(context: Context) {
            updateAllWidgets(context)
            WeatherCompactWidgetProvider.updateAllWidgets(context)
            WeatherForecastWidgetProvider.updateAllWidgets(context)
        }

        fun getActiveWidgetCount(context: Context): Int {
            val appCtx = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appCtx)
            val cn = ComponentName(appCtx, WeatherClockWidgetProvider::class.java)
            return mgr.getAppWidgetIds(cn)?.size ?: 0
        }

        fun getTotalActiveWidgetCount(context: Context): Int =
            getActiveWidgetCount(context) +
                WeatherCompactWidgetProvider.getActiveWidgetCount(context) +
                WeatherForecastWidgetProvider.getActiveWidgetCount(context)

        fun fetchWeatherAsync(context: Context) {
            val appCtx = context.applicationContext
            SCOPE.launch {
                fetchAndRefreshAll(appCtx, null)
            }
        }

        private suspend fun fetchAndRefreshAll(appCtx: Context, pendingResult: PendingResult?) {
            try {
                val repo = (appCtx as PixelWeatherApp).container.weatherRepository
                val res = repo.syncBackgroundWeather()
                if (res.updated) {
                    updateAllWidgetTypes(appCtx)
                    WeatherNotificationHelper.updateOngoingNotification(appCtx)
                    WeatherNotificationHelper.maybeNotifyAlertsAndBriefing(appCtx, res)
                }
            } catch (_: Exception) {
            } finally {
                pendingResult?.finish()
            }
        }

        private fun updateWidgets(
            context: Context,
            mgr: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            for (appWidgetId in appWidgetIds) {
                val options = mgr.getAppWidgetOptions(appWidgetId)
                val views = buildRemoteViews(context, options)
                mgr.updateAppWidget(appWidgetId, views)
            }
        }

        private fun buildRemoteViews(context: Context, options: Bundle?): RemoteViews {
            val prefs = WeatherPrefsStore(context)
            val views = RemoteViews(context.packageName, R.layout.widget_weather_clock)
            views.setInt(
                R.id.widget_root,
                "setBackgroundResource",
                WeatherPrefsStore.getWidgetBgRes(prefs.getWidgetTheme())
            )

            val is12h = prefs.getTimeFormat() == "12h"
            val clockFmt = if (is12h) "hh:mm" else "HH:mm"
            views.setCharSequence(R.id.widget_clock, "setFormat12Hour", clockFmt)
            views.setCharSequence(R.id.widget_clock, "setFormat24Hour", clockFmt)
            views.setViewVisibility(R.id.widget_ampm, if (is12h) View.VISIBLE else View.GONE)
            views.setCharSequence(R.id.widget_date_week, "setFormat12Hour", "MM月dd日 EEEE")
            views.setCharSequence(R.id.widget_date_week, "setFormat24Hour", "MM月dd日 EEEE")

            val minHeight = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110) ?: 110
            val isCompact = minHeight in 1..79
            views.setTextViewTextSize(R.id.widget_clock, TypedValue.COMPLEX_UNIT_SP, if (isCompact) 24f else 32f)
            views.setTextViewTextSize(R.id.widget_temp, TypedValue.COMPLEX_UNIT_SP, if (isCompact) 16f else 20f)

            val tempUnit = prefs.getTempUnit()
            val windUnit = prefs.getWindUnit()
            val shortCity = WeatherFormatter.shortCityName(prefs.getCityName())

            if (prefs.hasWeather()) {
                val tempC = prefs.getTempC()
                val maxC = prefs.getTempMaxC()
                val minC = prefs.getTempMinC()
                val code = prefs.getWeatherCode()
                val isDay = prefs.getIsDay()
                val windKmh = prefs.getWindKmh()
                val meta = WeatherUtils.getWeatherMeta(code, isDay)

                views.setImageViewResource(R.id.widget_weather_icon, WeatherPrefsStore.getWeatherIconRes(code, isDay))
                views.setTextViewText(R.id.widget_temp, WeatherPrefsStore.formatWidgetTemp(tempC, tempUnit, true))
                views.setTextColor(R.id.widget_temp, WeatherUtils.getTempColorInt(tempC.toDouble()))
                views.setTextViewText(
                    R.id.widget_desc,
                    "${meta.label} ${WeatherPrefsStore.formatWidgetWind(windKmh, windUnit)}"
                )
                views.setTextViewText(
                    R.id.widget_city_range,
                    "$shortCity ${WeatherPrefsStore.formatWidgetTemp(minC, tempUnit, false)}/${WeatherPrefsStore.formatWidgetTemp(maxC, tempUnit, false)}"
                )
            } else {
                views.setImageViewResource(R.id.widget_weather_icon, R.drawable.ic_pixel_clear_day)
                views.setTextViewText(R.id.widget_temp, "--" + if (tempUnit == "F") "°F" else "°C")
                views.setTextColor(R.id.widget_temp, 0xFFF2C14E.toInt())
                views.setTextViewText(R.id.widget_desc, "同步中...")
                views.setTextViewText(R.id.widget_city_range, shortCity)
            }

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val launchPi = PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, launchPi)

            val refreshIntent = Intent(context, WeatherClockWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_REFRESH
            }
            val refreshPi = PendingIntent.getBroadcast(
                context,
                1,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_btn_refresh, refreshPi)

            return views
        }
    }
}
