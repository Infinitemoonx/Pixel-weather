package com.pixel.meteo;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.concurrent.TimeUnit;

public class WeatherSyncWorker extends Worker {
    private static final String UNIQUE_WORK_NAME = "pixel_meteo_bg_sync";

    public WeatherSyncWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context appCtx = getApplicationContext();
        WeatherNativeFetcher.FetchResult res = WeatherNativeFetcher.fetchAndSave(appCtx);
        if (res.updated) {
            WeatherClockWidgetProvider.updateAllWidgetTypes(appCtx);
            WeatherNotificationHelper.updateOngoingNotification(appCtx);
            WeatherNotificationHelper.maybeNotifyAlertsAndBriefing(appCtx, res);
            return Result.success();
        }
        return Result.retry();
    }

    public static void syncSchedule(Context context) {
        Context appCtx = context.getApplicationContext();
        WidgetPrefs prefs = new WidgetPrefs(appCtx);
        boolean needWork = WeatherClockWidgetProvider.getTotalActiveWidgetCount(appCtx) > 0
                || prefs.hasAnyNotificationEnabled();

        WorkManager wm = WorkManager.getInstance(appCtx);
        if (!needWork) {
            wm.cancelUniqueWork(UNIQUE_WORK_NAME);
            return;
        }

        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        PeriodicWorkRequest req = new PeriodicWorkRequest.Builder(
                WeatherSyncWorker.class,
                30,
                TimeUnit.MINUTES
        )
                .setConstraints(constraints)
                .build();

        wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
        );
    }
}
