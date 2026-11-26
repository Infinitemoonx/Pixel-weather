package com.pixel.meteo

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.pixel.meteo.data.local.WeatherPrefsStore
import java.util.concurrent.TimeUnit

class WeatherSyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val appCtx = applicationContext
        val repo = (appCtx as PixelWeatherApp).container.weatherRepository
        val res = repo.syncBackgroundWeather()
        return if (res.updated) {
            WeatherClockWidgetProvider.updateAllWidgetTypes(appCtx)
            WeatherNotificationHelper.updateOngoingNotification(appCtx)
            WeatherNotificationHelper.maybeNotifyAlertsAndBriefing(appCtx, res)
            Result.success()
        } else {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "pixel_meteo_bg_sync"

        fun syncSchedule(context: Context) {
            val appCtx = context.applicationContext
            val prefs = WeatherPrefsStore(appCtx)
            val needWork = WeatherClockWidgetProvider.getTotalActiveWidgetCount(appCtx) > 0 ||
                prefs.hasAnyNotificationEnabled()

            val wm = WorkManager.getInstance(appCtx)
            if (!needWork) {
                wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val req = PeriodicWorkRequestBuilder<WeatherSyncWorker>(30, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()

            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }
    }
}
