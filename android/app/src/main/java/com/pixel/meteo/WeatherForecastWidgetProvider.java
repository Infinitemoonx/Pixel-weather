package com.pixel.meteo;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

public class WeatherForecastWidgetProvider extends AppWidgetProvider {

    private static final int[] LABEL_IDS = {
            R.id.wf_label_0, R.id.wf_label_1, R.id.wf_label_2, R.id.wf_label_3, R.id.wf_label_4
    };
    private static final int[] ICON_IDS = {
            R.id.wf_icon_0, R.id.wf_icon_1, R.id.wf_icon_2, R.id.wf_icon_3, R.id.wf_icon_4
    };
    private static final int[] HI_IDS = {
            R.id.wf_hi_0, R.id.wf_hi_1, R.id.wf_hi_2, R.id.wf_hi_3, R.id.wf_hi_4
    };
    private static final int[] LO_IDS = {
            R.id.wf_lo_0, R.id.wf_lo_1, R.id.wf_lo_2, R.id.wf_lo_3, R.id.wf_lo_4
    };

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        updateWidgets(context, appWidgetManager, appWidgetIds);
        WeatherSyncWorker.syncSchedule(context);
        WeatherClockWidgetProvider.fetchWeatherAsync(context);
    }

    public static void updateAllWidgets(Context context) {
        Context appCtx = context.getApplicationContext();
        AppWidgetManager mgr = AppWidgetManager.getInstance(appCtx);
        ComponentName cn = new ComponentName(appCtx, WeatherForecastWidgetProvider.class);
        int[] ids = mgr.getAppWidgetIds(cn);
        if (ids != null && ids.length > 0) {
            updateWidgets(appCtx, mgr, ids);
        }
    }

    public static int getActiveWidgetCount(Context context) {
        Context appCtx = context.getApplicationContext();
        AppWidgetManager mgr = AppWidgetManager.getInstance(appCtx);
        ComponentName cn = new ComponentName(appCtx, WeatherForecastWidgetProvider.class);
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
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_weather_forecast);
        views.setInt(R.id.widget_forecast_root, "setBackgroundResource", WidgetPrefs.getWidgetBgRes(prefs.getWidgetTheme()));

        String tempUnit = prefs.getTempUnit();
        String shortCity = WidgetPrefs.shortCityName(prefs.getCityName());

        if (prefs.hasWeather()) {
            float tempC = prefs.getTempC();
            int code = prefs.getWeatherCode();
            int isDay = prefs.getIsDay();
            views.setTextViewText(R.id.wf_city_desc, shortCity + " · " + WidgetPrefs.getWeatherLabel(code, isDay));
            views.setTextViewText(R.id.wf_now_temp, WidgetPrefs.formatTemp(tempC, tempUnit, true));
            views.setTextColor(R.id.wf_now_temp, WidgetPrefs.getTempColorInt(tempC));
        } else {
            views.setTextViewText(R.id.wf_city_desc, shortCity + " · 同步中");
            views.setTextViewText(R.id.wf_now_temp, "--" + ("F".equals(tempUnit) ? "°F" : "°C"));
        }

        try {
            JSONArray arr = new JSONArray(prefs.getDailySummaryJson());
            for (int i = 0; i < 5; i++) {
                JSONObject item = i < arr.length() ? arr.optJSONObject(i) : null;
                if (item != null) {
                    String lbl = item.optString("dayLabel", i == 0 ? "今天" : "+" + i + "d");
                    int dCode = item.optInt("weatherCode", 2);
                    float dMin = (float) item.optDouble("minC", 0);
                    float dMax = (float) item.optDouble("maxC", 0);
                    views.setTextViewText(LABEL_IDS[i], lbl);
                    views.setImageViewResource(ICON_IDS[i], WidgetPrefs.getWeatherIconRes(dCode, 1));
                    views.setTextViewText(HI_IDS[i], WidgetPrefs.formatTemp(dMax, tempUnit, false));
                    views.setTextViewText(LO_IDS[i], WidgetPrefs.formatTemp(dMin, tempUnit, false));
                }
            }
        } catch (Exception ignored) {
        }

        Intent launchIntent = new Intent(context, MainActivity.class);
        launchIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent launchPi = PendingIntent.getActivity(
                context,
                30,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        views.setOnClickPendingIntent(R.id.widget_forecast_root, launchPi);

        Intent refreshIntent = new Intent(context, WeatherClockWidgetProvider.class);
        refreshIntent.setAction(WeatherClockWidgetProvider.ACTION_WIDGET_REFRESH);
        PendingIntent refreshPi = PendingIntent.getBroadcast(
                context,
                31,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        views.setOnClickPendingIntent(R.id.wf_btn_refresh, refreshPi);

        return views;
    }
}
