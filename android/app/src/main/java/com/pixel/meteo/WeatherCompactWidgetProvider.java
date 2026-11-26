package com.pixel.meteo;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

public class WeatherCompactWidgetProvider extends AppWidgetProvider {

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        updateWidgets(context, appWidgetManager, appWidgetIds);
        WeatherSyncWorker.syncSchedule(context);
        WeatherClockWidgetProvider.fetchWeatherAsync(context);
    }

    public static void updateAllWidgets(Context context) {
        Context appCtx = context.getApplicationContext();
        AppWidgetManager mgr = AppWidgetManager.getInstance(appCtx);
        ComponentName cn = new ComponentName(appCtx, WeatherCompactWidgetProvider.class);
        int[] ids = mgr.getAppWidgetIds(cn);
        if (ids != null && ids.length > 0) {
            updateWidgets(appCtx, mgr, ids);
        }
    }

    public static int getActiveWidgetCount(Context context) {
        Context appCtx = context.getApplicationContext();
        AppWidgetManager mgr = AppWidgetManager.getInstance(appCtx);
        ComponentName cn = new ComponentName(appCtx, WeatherCompactWidgetProvider.class);
        int[] ids = mgr.getAppWidgetIds(cn);
        return ids != null ? ids.length : 0;
    }

    private static void updateWidgets(Context context, AppWidgetManager mgr, int[] appWidgetIds) {
        for (int appWidgetId : appWidgetIds) {
            RemoteViews views = buildRemoteViews(context);
            mgr.updateAppWidget(appWidgetId, views);
        }
    }

    private static RemoteViews buildRemoteViews(Context context) {
        WidgetPrefs prefs = new WidgetPrefs(context);
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_weather_compact);
        views.setInt(R.id.widget_compact_root, "setBackgroundResource", WidgetPrefs.getWidgetBgRes(prefs.getWidgetTheme()));

        String tempUnit = prefs.getTempUnit();
        String shortCity = WidgetPrefs.shortCityName(prefs.getCityName());
        views.setTextViewText(R.id.wc_city, shortCity);

        if (prefs.hasWeather()) {
            float tempC = prefs.getTempC();
            float maxC = prefs.getTempMaxC();
            float minC = prefs.getTempMinC();
            int code = prefs.getWeatherCode();
            int isDay = prefs.getIsDay();

            views.setImageViewResource(R.id.wc_icon, WidgetPrefs.getWeatherIconRes(code, isDay));
            views.setTextViewText(R.id.wc_temp, WidgetPrefs.formatTemp(tempC, tempUnit, false));
            views.setTextColor(R.id.wc_temp, WidgetPrefs.getTempColorInt(tempC));
            views.setTextViewText(R.id.wc_desc, WidgetPrefs.getWeatherLabel(code, isDay));
            views.setTextViewText(
                    R.id.wc_range,
                    WidgetPrefs.formatTemp(minC, tempUnit, false) + "/" + WidgetPrefs.formatTemp(maxC, tempUnit, false)
            );
        } else {
            views.setImageViewResource(R.id.wc_icon, R.drawable.ic_pixel_clear_day);
            views.setTextViewText(R.id.wc_temp, "--°");
            views.setTextColor(R.id.wc_temp, 0xFFF2C14E);
            views.setTextViewText(R.id.wc_desc, "同步中");
            views.setTextViewText(R.id.wc_range, "--/--");
        }

        Intent launchIntent = new Intent(context, MainActivity.class);
        launchIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent launchPi = PendingIntent.getActivity(
                context,
                20,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        views.setOnClickPendingIntent(R.id.widget_compact_root, launchPi);

        Intent refreshIntent = new Intent(context, WeatherClockWidgetProvider.class);
        refreshIntent.setAction(WeatherClockWidgetProvider.ACTION_WIDGET_REFRESH);
        PendingIntent refreshPi = PendingIntent.getBroadcast(
                context,
                21,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        views.setOnClickPendingIntent(R.id.wc_btn_refresh, refreshPi);

        return views;
    }
}
