package com.pixel.meteo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NotificationRefreshReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_REFRESH_WEATHER) return
        val pr = goAsync()
        val appCtx = context.applicationContext
        SCOPE.launch {
            try {
                val repo = (appCtx as PixelWeatherApp).container.weatherRepository
                val res = repo.syncBackgroundWeather()
                if (res.updated) {
                    WeatherClockWidgetProvider.updateAllWidgetTypes(appCtx)
                    WeatherNotificationHelper.updateOngoingNotification(appCtx)
                    WeatherNotificationHelper.maybeNotifyAlertsAndBriefing(appCtx, res)
                }
            } finally {
                pr.finish()
            }
        }
    }

    companion object {
        const val ACTION_REFRESH_WEATHER = "com.pixel.meteo.ACTION_NOTIF_REFRESH"
        private val SCOPE = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
