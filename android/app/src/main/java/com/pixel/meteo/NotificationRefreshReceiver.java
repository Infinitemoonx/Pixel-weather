package com.pixel.meteo;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class NotificationRefreshReceiver extends BroadcastReceiver {
    public static final String ACTION_REFRESH_WEATHER = "com.pixel.meteo.ACTION_NOTIF_REFRESH";
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_REFRESH_WEATHER.equals(intent.getAction())) return;
        final PendingResult pr = goAsync();
        final Context appCtx = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            try {
                WeatherNativeFetcher.FetchResult res = WeatherNativeFetcher.fetchAndSave(appCtx);
                if (res.updated) {
                    WeatherClockWidgetProvider.updateAllWidgetTypes(appCtx);
                    WeatherNotificationHelper.updateOngoingNotification(appCtx);
                    WeatherNotificationHelper.maybeNotifyAlertsAndBriefing(appCtx, res);
                }
            } finally {
                pr.finish();
            }
        });
    }
}
