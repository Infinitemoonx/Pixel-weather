package com.pixel.meteo

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.pixel.meteo.core.format.WeatherFormatter
import com.pixel.meteo.data.local.WeatherPrefsStore
import com.pixel.meteo.data.repository.BackgroundSyncResult
import com.pixel.meteo.domain.calc.WeatherUtils
import java.time.LocalDate
import java.time.LocalTime

object WeatherNotificationHelper {
    const val CHANNEL_ONGOING = "pixel_meteo_ongoing"
    const val CHANNEL_ALERTS = "pixel_meteo_alerts"
    const val CHANNEL_BRIEFING = "pixel_meteo_briefing"

    private const val NOTIF_ID_ONGOING = 4001
    private const val NOTIF_ID_ALERT = 4002
    private const val NOTIF_ID_RAIN = 4003
    private const val NOTIF_ID_BRIEF = 4004

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val ongoing = NotificationChannel(
            CHANNEL_ONGOING,
            "常驻天气状态栏",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "在通知栏常驻显示当前城市实况天气"
            setShowBadge(false)
        }
        nm.createNotificationChannel(ongoing)

        val alerts = NotificationChannel(
            CHANNEL_ALERTS,
            "天气预警与降雨提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "恶劣天气灾害预警及出门前降雨提醒"
        }
        nm.createNotificationChannel(alerts)

        val briefing = NotificationChannel(
            CHANNEL_BRIEFING,
            "每日早晚天气简报",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "每天早晚通勤与穿衣温差简报"
        }
        nm.createNotificationChannel(briefing)
    }

    private fun buildOpenAppIntent(context: Context, requestCode: Int): PendingIntent {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun updateOngoingNotification(context: Context) {
        val prefs = WeatherPrefsStore(context)
        val nm = NotificationManagerCompat.from(context)
        if (!prefs.isNotifOngoing() || !hasNotificationPermission(context)) {
            nm.cancel(NOTIF_ID_ONGOING)
            return
        }

        ensureChannels(context)
        if (!prefs.hasWeather()) return

        val city = WeatherFormatter.shortCityName(prefs.getCityName())
        val tempUnit = prefs.getTempUnit()
        val windUnit = prefs.getWindUnit()
        val tempStr = WeatherPrefsStore.formatWidgetTemp(prefs.getTempC(), tempUnit, true)
        val label = WeatherUtils.getWeatherMeta(prefs.getWeatherCode(), prefs.getIsDay()).label
        val hiStr = WeatherPrefsStore.formatWidgetTemp(prefs.getTempMaxC(), tempUnit, false)
        val loStr = WeatherPrefsStore.formatWidgetTemp(prefs.getTempMinC(), tempUnit, false)
        val windStr = WeatherPrefsStore.formatWidgetWind(prefs.getWindKmh(), windUnit)

        val sub = buildString {
            append("最高 ").append(hiStr).append(" / 最低 ").append(loStr).append(" · ").append(windStr)
            val aqi = prefs.getAqi()
            if (aqi >= 0) {
                append(" · AQI ").append(aqi)
                val aqiName = prefs.getAqiName()
                if (aqiName.isNotEmpty()) {
                    append(" ").append(aqiName)
                }
            }
        }

        val refreshIntent = Intent(context, NotificationRefreshReceiver::class.java).apply {
            action = NotificationRefreshReceiver.ACTION_REFRESH_WEATHER
        }
        val refreshPi = PendingIntent.getBroadcast(
            context,
            101,
            refreshIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ONGOING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("$city $tempStr · $label")
            .setContentText(sub)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(buildOpenAppIntent(context, 10))
            .addAction(0, "刷新天气", refreshPi)

        try {
            nm.notify(NOTIF_ID_ONGOING, builder.build())
        } catch (_: SecurityException) {
        }
    }

    fun maybeNotifyAlertsAndBriefing(context: Context, result: BackgroundSyncResult?) {
        if (!hasNotificationPermission(context)) return
        val prefs = WeatherPrefsStore(context)
        ensureChannels(context)
        val nm = NotificationManagerCompat.from(context)
        val city = WeatherFormatter.shortCityName(prefs.getCityName())

        // 1) 恶劣天气预警推送
        if (prefs.isNotifAlerts() && result != null && result.alertTitle.isNotEmpty()) {
            val sig = "$city:${result.alertTitle}"
            if (sig != prefs.getLastAlertSig()) {
                prefs.setLastAlertSig(sig)
                val b = NotificationCompat.Builder(context, CHANNEL_ALERTS)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("$city · ${result.alertTitle}")
                    .setContentText("点击查看像素天气详细预警与防御建议")
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setContentIntent(buildOpenAppIntent(context, 11))
                try {
                    nm.notify(NOTIF_ID_ALERT, b.build())
                } catch (_: SecurityException) {
                }
            }
        }

        // 2) 降雨前提醒（3小时内最多推一次）
        if (prefs.isNotifRain() && result != null && result.rainSoonText.isNotEmpty()) {
            val now = System.currentTimeMillis()
            if (now - prefs.getLastRainNotifyAt() > 3 * 60 * 60 * 1000L) {
                prefs.setLastRainNotifyAt(now)
                val b = NotificationCompat.Builder(context, CHANNEL_ALERTS)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("$city · 降水提醒")
                    .setContentText(result.rainSoonText)
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setContentIntent(buildOpenAppIntent(context, 12))
                try {
                    nm.notify(NOTIF_ID_RAIN, b.build())
                } catch (_: SecurityException) {
                }
            }
        }

        // 3) 早晚天气简报
        if (prefs.isNotifBriefing() && prefs.hasWeather()) {
            val hour = LocalTime.now().hour
            val today = LocalDate.now().toString()
            val hi = WeatherPrefsStore.formatWidgetTemp(prefs.getTempMaxC(), prefs.getTempUnit(), false)
            val lo = WeatherPrefsStore.formatWidgetTemp(prefs.getTempMinC(), prefs.getTempUnit(), false)
            val label = WeatherUtils.getWeatherMeta(prefs.getWeatherCode(), prefs.getIsDay()).label

            if (hour in 7..9 && today != prefs.getLastMorningDate()) {
                prefs.setLastMorningDate(today)
                sendBriefing(
                    nm,
                    context,
                    "$city · 早安天气简报",
                    "今日${label}，气温 ${lo}~${hi}，出门注意温差调整着装。"
                )
            } else if (hour in 19..21 && today != prefs.getLastEveningDate()) {
                prefs.setLastEveningDate(today)
                val nowStr = WeatherPrefsStore.formatWidgetTemp(prefs.getTempC(), prefs.getTempUnit(), true)
                sendBriefing(
                    nm,
                    context,
                    "$city · 晚间天气简报",
                    "当前$label $nowStr，祝您晚安。"
                )
            }
        }
    }

    fun sendTestNotification(context: Context): Boolean {
        if (!hasNotificationPermission(context)) return false
        ensureChannels(context)
        val prefs = WeatherPrefsStore(context)
        val city = WeatherFormatter.shortCityName(prefs.getCityName())
        val body = if (prefs.hasWeather()) {
            val label = WeatherUtils.getWeatherMeta(prefs.getWeatherCode(), prefs.getIsDay()).label
            val tempStr = WeatherPrefsStore.formatWidgetTemp(prefs.getTempC(), prefs.getTempUnit(), true)
            "$label $tempStr · 后台 WorkManager 提醒通道运行正常"
        } else {
            "像素天气通知通道运行正常，可及时接收预警与简报"
        }

        val b = NotificationCompat.Builder(context, CHANNEL_BRIEFING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("$city · 像素天气测试通知")
            .setContentText(body)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(buildOpenAppIntent(context, 13))
        return try {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_BRIEF, b.build())
            updateOngoingNotification(context)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun sendBriefing(
        nm: NotificationManagerCompat,
        context: Context,
        title: String,
        content: String
    ) {
        val b = NotificationCompat.Builder(context, CHANNEL_BRIEFING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(content)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(buildOpenAppIntent(context, 14))
        try {
            nm.notify(NOTIF_ID_BRIEF, b.build())
        } catch (_: SecurityException) {
        }
    }
}
