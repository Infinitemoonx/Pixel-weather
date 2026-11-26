package com.pixel.meteo;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class WeatherClockWidgetProvider extends AppWidgetProvider {
    public static final String ACTION_WIDGET_REFRESH = "com.pixel.meteo.ACTION_WIDGET_REFRESH";
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        updateWidgets(context, appWidgetManager, appWidgetIds);
        WeatherSyncWorker.syncSchedule(context);
        final PendingResult pendingResult = goAsync();
        EXECUTOR.execute(() -> fetchAndRefreshAll(context.getApplicationContext(), pendingResult));
    }

    @Override
    public void onAppWidgetOptionsChanged(
            Context context,
            AppWidgetManager appWidgetManager,
            int appWidgetId,
            Bundle newOptions
    ) {
        RemoteViews views = buildRemoteViews(context, newOptions);
        appWidgetManager.updateAppWidget(appWidgetId, views);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent != null && ACTION_WIDGET_REFRESH.equals(intent.getAction())) {
            updateAllWidgetTypes(context);
            final PendingResult pendingResult = goAsync();
            EXECUTOR.execute(() -> fetchAndRefreshAll(context.getApplicationContext(), pendingResult));
        }
    }

    public static void updateAllWidgets(Context context) {
        Context appCtx = context.getApplicationContext();
        AppWidgetManager mgr = AppWidgetManager.getInstance(appCtx);
        ComponentName cn = new ComponentName(appCtx, WeatherClockWidgetProvider.class);
        int[] ids = mgr.getAppWidgetIds(cn);
        if (ids != null && ids.length > 0) {
            updateWidgets(appCtx, mgr, ids);
        }
    }

    public static void updateAllWidgetTypes(Context context) {
        updateAllWidgets(context);
        WeatherCompactWidgetProvider.updateAllWidgets(context);
        WeatherForecastWidgetProvider.updateAllWidgets(context);
    }

    public static int getActiveWidgetCount(Context context) {
        Context appCtx = context.getApplicationContext();
        AppWidgetManager mgr = AppWidgetManager.getInstance(appCtx);
        ComponentName cn = new ComponentName(appCtx, WeatherClockWidgetProvider.class);
        int[] ids = mgr.getAppWidgetIds(cn);
        return ids != null ? ids.length : 0;
    }

    public static int getTotalActiveWidgetCount(Context context) {
        return getActiveWidgetCount(context)
                + WeatherCompactWidgetProvider.getActiveWidgetCount(context)
                + WeatherForecastWidgetProvider.getActiveWidgetCount(context);
    }

    public static void fetchWeatherAsync(Context context) {
        Context appCtx = context.getApplicationContext();
        EXECUTOR.execute(() -> fetchAndRefreshAll(appCtx, null));
    }

    private static void fetchAndRefreshAll(Context appCtx, PendingResult pendingResult) {
        try {
            WeatherNativeFetcher.FetchResult res = WeatherNativeFetcher.fetchAndSave(appCtx);
            if (res.updated) {
                updateAllWidgetTypes(appCtx);
                WeatherNotificationHelper.updateOngoingNotification(appCtx);
                WeatherNotificationHelper.maybeNotifyAlertsAndBriefing(appCtx, res);
            }
        } catch (Exception ignored) {
        } finally {
            if (pendingResult != null) {
                pendingResult.finish();
            }
        }
    }

    private static void updateWidgets(Context context, AppWidgetManager mgr, int[] appWidgetIds) {
        for (int appWidgetId : appWidgetIds) {
            Bundle options = mgr.getAppWidgetOptions(appWidgetId);
            RemoteViews views = buildRemoteViews(context, options);
            mgr.updateAppWidget(appWidgetId, views);
        }
    }

    private static RemoteViews buildRemoteViews(Context context, Bundle options) {
        WidgetPrefs prefs = new WidgetPrefs(context);
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_weather_clock);
        views.setInt(R.id.widget_root, "setBackgroundResource", WidgetPrefs.getWidgetBgRes(prefs.getWidgetTheme()));

        boolean is12h = "12h".equals(prefs.getTimeFormat());
        String clockFmt = is12h ? "hh:mm" : "HH:mm";
        views.setCharSequence(R.id.widget_clock, "setFormat12Hour", clockFmt);
        views.setCharSequence(R.id.widget_clock, "setFormat24Hour", clockFmt);
        views.setViewVisibility(R.id.widget_ampm, is12h ? View.VISIBLE : View.GONE);
        views.setCharSequence(R.id.widget_date_week, "setFormat12Hour", "MM月dd日 EEEE");
        views.setCharSequence(R.id.widget_date_week, "setFormat24Hour", "MM月dd日 EEEE");

        int minHeight = options != null ? options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110) : 110;
        boolean isCompact = minHeight > 0 && minHeight < 80;
        views.setTextViewTextSize(R.id.widget_clock, TypedValue.COMPLEX_UNIT_SP, isCompact ? 24f : 32f);
        views.setTextViewTextSize(R.id.widget_temp, TypedValue.COMPLEX_UNIT_SP, isCompact ? 16f : 20f);

        String tempUnit = prefs.getTempUnit();
        String windUnit = prefs.getWindUnit();
        String shortCity = WidgetPrefs.shortCityName(prefs.getCityName());

        if (prefs.hasWeather()) {
            float tempC = prefs.getTempC();
            float maxC = prefs.getTempMaxC();
            float minC = prefs.getTempMinC();
            int code = prefs.getWeatherCode();
            int isDay = prefs.getIsDay();
            float windKmh = prefs.getWindKmh();

            views.setImageViewResource(R.id.widget_weather_icon, WidgetPrefs.getWeatherIconRes(code, isDay));
            views.setTextViewText(R.id.widget_temp, WidgetPrefs.formatTemp(tempC, tempUnit, true));
            views.setTextColor(R.id.widget_temp, WidgetPrefs.getTempColorInt(tempC));
            views.setTextViewText(
                    R.id.widget_desc,
                    WidgetPrefs.getWeatherLabel(code, isDay) + " " + WidgetPrefs.formatWind(windKmh, windUnit)
            );
            views.setTextViewText(
                    R.id.widget_city_range,
                    shortCity + " " + WidgetPrefs.formatTemp(minC, tempUnit, false) + "/" + WidgetPrefs.formatTemp(maxC, tempUnit, false)
            );
        } else {
            views.setImageViewResource(R.id.widget_weather_icon, R.drawable.ic_pixel_clear_day);
            views.setTextViewText(R.id.widget_temp, "--" + ("F".equals(tempUnit) ? "°F" : "°C"));
            views.setTextColor(R.id.widget_temp, 0xFFF2C14E);
            views.setTextViewText(R.id.widget_desc, "同步中...");
            views.setTextViewText(R.id.widget_city_range, shortCity);
        }

        Intent launchIntent = new Intent(context, MainActivity.class);
        launchIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent launchPi = PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        views.setOnClickPendingIntent(R.id.widget_root, launchPi);

        Intent refreshIntent = new Intent(context, WeatherClockWidgetProvider.class);
        refreshIntent.setAction(ACTION_WIDGET_REFRESH);
        PendingIntent refreshPi = PendingIntent.getBroadcast(
                context,
                1,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        views.setOnClickPendingIntent(R.id.widget_btn_refresh, refreshPi);

        return views;
    }
}
