package com.pixel.meteo;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public final class WeatherNotificationHelper {
    public static final String CHANNEL_ONGOING = "pixel_meteo_ongoing";
    public static final String CHANNEL_ALERTS = "pixel_meteo_alerts";
    public static final String CHANNEL_BRIEFING = "pixel_meteo_briefing";

    private static final int NOTIF_ID_ONGOING = 4001;
    private static final int NOTIF_ID_ALERT = 4002;
    private static final int NOTIF_ID_RAIN = 4003;
    private static final int NOTIF_ID_BRIEF = 4004;

    private WeatherNotificationHelper() {}

    public static boolean hasNotificationPermission(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled();
    }

    public static void ensureChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) return;

        NotificationChannel ongoing = new NotificationChannel(
                CHANNEL_ONGOING,
                "常驻天气状态栏",
                NotificationManager.IMPORTANCE_LOW
        );
        ongoing.setDescription("在通知栏常驻显示当前城市实况天气");
        ongoing.setShowBadge(false);
        nm.createNotificationChannel(ongoing);

        NotificationChannel alerts = new NotificationChannel(
                CHANNEL_ALERTS,
                "天气预警与降雨提醒",
                NotificationManager.IMPORTANCE_HIGH
        );
        alerts.setDescription("恶劣天气灾害预警及出门前降雨提醒");
        nm.createNotificationChannel(alerts);

        NotificationChannel briefing = new NotificationChannel(
                CHANNEL_BRIEFING,
                "每日早晚天气简报",
                NotificationManager.IMPORTANCE_DEFAULT
        );
        briefing.setDescription("每天早晚通勤与穿衣温差简报");
        nm.createNotificationChannel(briefing);
    }

    private static PendingIntent buildOpenAppIntent(Context context, int requestCode) {
        Intent launchIntent = new Intent(context, MainActivity.class);
        launchIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(
                context,
                requestCode,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
    }

    public static void updateOngoingNotification(Context context) {
        WidgetPrefs prefs = new WidgetPrefs(context);
        NotificationManagerCompat nm = NotificationManagerCompat.from(context);
        if (!prefs.isNotifOngoing() || !hasNotificationPermission(context)) {
            nm.cancel(NOTIF_ID_ONGOING);
            return;
        }

        ensureChannels(context);
        if (!prefs.hasWeather()) return;

        String city = WidgetPrefs.shortCityName(prefs.getCityName());
        String tempUnit = prefs.getTempUnit();
        String windUnit = prefs.getWindUnit();
        String tempStr = WidgetPrefs.formatTemp(prefs.getTempC(), tempUnit, true);
        String label = WidgetPrefs.getWeatherLabel(prefs.getWeatherCode(), prefs.getIsDay());
        String hiStr = WidgetPrefs.formatTemp(prefs.getTempMaxC(), tempUnit, false);
        String loStr = WidgetPrefs.formatTemp(prefs.getTempMinC(), tempUnit, false);
        String windStr = WidgetPrefs.formatWind(prefs.getWindKmh(), windUnit);

        StringBuilder sub = new StringBuilder();
        sub.append("最高 ").append(hiStr).append(" / 最低 ").append(loStr).append(" · ").append(windStr);
        int aqi = prefs.getAqi();
        if (aqi >= 0) {
            sub.append(" · AQI ").append(aqi);
            if (!prefs.getAqiName().isEmpty()) {
                sub.append(" ").append(prefs.getAqiName());
            }
        }

        Intent refreshIntent = new Intent(context, NotificationRefreshReceiver.class);
        refreshIntent.setAction(NotificationRefreshReceiver.ACTION_REFRESH_WEATHER);
        PendingIntent refreshPi = PendingIntent.getBroadcast(
                context,
                101,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ONGOING)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(city + " " + tempStr + " · " + label)
                .setContentText(sub.toString())
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(buildOpenAppIntent(context, 10))
                .addAction(0, "刷新天气", refreshPi);

        try {
            nm.notify(NOTIF_ID_ONGOING, builder.build());
        } catch (SecurityException ignored) {
        }
    }

    public static void maybeNotifyAlertsAndBriefing(Context context, WeatherNativeFetcher.FetchResult result) {
        if (!hasNotificationPermission(context)) return;
        WidgetPrefs prefs = new WidgetPrefs(context);
        ensureChannels(context);
        NotificationManagerCompat nm = NotificationManagerCompat.from(context);
        String city = WidgetPrefs.shortCityName(prefs.getCityName());

        // 1) 恶劣天气预警推送
        if (prefs.isNotifAlerts() && result != null && !result.alertTitle.isEmpty()) {
            String sig = city + ":" + result.alertTitle;
            if (!sig.equals(prefs.getLastAlertSig())) {
                prefs.setLastAlertSig(sig);
                NotificationCompat.Builder b = new NotificationCompat.Builder(context, CHANNEL_ALERTS)
                        .setSmallIcon(R.mipmap.ic_launcher)
                        .setContentTitle(city + " · " + result.alertTitle)
                        .setContentText("点击查看像素天气详细预警与防御建议")
                        .setAutoCancel(true)
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setContentIntent(buildOpenAppIntent(context, 11));
                try {
                    nm.notify(NOTIF_ID_ALERT, b.build());
                } catch (SecurityException ignored) {}
            }
        }

        // 2) 降雨前提醒（3小时内最多推一次）
        if (prefs.isNotifRain() && result != null && !result.rainSoonText.isEmpty()) {
            long now = System.currentTimeMillis();
            if (now - prefs.getLastRainNotifyAt() > 3 * 60 * 60 * 1000L) {
                prefs.setLastRainNotifyAt(now);
                NotificationCompat.Builder b = new NotificationCompat.Builder(context, CHANNEL_ALERTS)
                        .setSmallIcon(R.mipmap.ic_launcher)
                        .setContentTitle(city + " · 降水提醒")
                        .setContentText(result.rainSoonText)
                        .setAutoCancel(true)
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setContentIntent(buildOpenAppIntent(context, 12));
                try {
                    nm.notify(NOTIF_ID_RAIN, b.build());
                } catch (SecurityException ignored) {}
            }
        }

        // 3) 早晚天气简报
        if (prefs.isNotifBriefing() && prefs.hasWeather()) {
            Calendar cal = Calendar.getInstance();
            int hour = cal.get(Calendar.HOUR_OF_DAY);
            String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
            String hi = WidgetPrefs.formatTemp(prefs.getTempMaxC(), prefs.getTempUnit(), false);
            String lo = WidgetPrefs.formatTemp(prefs.getTempMinC(), prefs.getTempUnit(), false);
            String label = WidgetPrefs.getWeatherLabel(prefs.getWeatherCode(), prefs.getIsDay());

            if (hour >= 7 && hour <= 9 && !today.equals(prefs.getLastMorningDate())) {
                prefs.setLastMorningDate(today);
                sendBriefing(nm, context, city + " · 早安天气简报",
                        "今日" + label + "，气温 " + lo + "~" + hi + "，出门注意温差调整着装。");
            } else if (hour >= 19 && hour <= 21 && !today.equals(prefs.getLastEveningDate())) {
                prefs.setLastEveningDate(today);
                sendBriefing(nm, context, city + " · 晚间天气简报",
                        "当前" + label + " " + WidgetPrefs.formatTemp(prefs.getTempC(), prefs.getTempUnit(), true)
                                + "，祝您晚安。");
            }
        }
    }

    public static boolean sendTestNotification(Context context) {
        if (!hasNotificationPermission(context)) return false;
        ensureChannels(context);
        WidgetPrefs prefs = new WidgetPrefs(context);
        String city = WidgetPrefs.shortCityName(prefs.getCityName());
        String body = prefs.hasWeather()
                ? WidgetPrefs.getWeatherLabel(prefs.getWeatherCode(), prefs.getIsDay())
                        + " " + WidgetPrefs.formatTemp(prefs.getTempC(), prefs.getTempUnit(), true)
                        + " · 后台 WorkManager 提醒通道运行正常"
                : "像素天气通知通道运行正常，可及时接收预警与简报";

        NotificationCompat.Builder b = new NotificationCompat.Builder(context, CHANNEL_BRIEFING)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(city + " · 像素天气测试通知")
                .setContentText(body)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(buildOpenAppIntent(context, 13));
        try {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_BRIEF, b.build());
            updateOngoingNotification(context);
            return true;
        } catch (SecurityException e) {
            return false;
        }
    }

    private static void sendBriefing(NotificationManagerCompat nm, Context context, String title, String content) {
        NotificationCompat.Builder b = new NotificationCompat.Builder(context, CHANNEL_BRIEFING)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(content)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(buildOpenAppIntent(context, 14));
        try {
            nm.notify(NOTIF_ID_BRIEF, b.build());
        } catch (SecurityException ignored) {}
    }
}
