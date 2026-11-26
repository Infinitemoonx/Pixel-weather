package com.pixel.meteo;

import android.Manifest;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

import androidx.annotation.NonNull;

import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPInputStream;

@CapacitorPlugin(
        name = "PixelWidget",
        permissions = {
                @Permission(
                        alias = "location",
                        strings = {
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                Manifest.permission.ACCESS_FINE_LOCATION
                        }
                ),
                @Permission(
                        alias = "notifications",
                        strings = {
                                Manifest.permission.POST_NOTIFICATIONS
                        }
                )
        }
)
public class PixelWidgetPlugin extends Plugin {
    private static final ExecutorService HTTP_EXECUTOR = Executors.newCachedThreadPool();

    @PluginMethod
    public void httpGet(PluginCall call) {
        String urlStr = call.getString("url", "");
        if (urlStr == null || !urlStr.startsWith("https://")) {
            call.reject("Only https:// URLs are supported");
            return;
        }
        JSObject headersObj = call.getObject("headers");

        HTTP_EXECUTOR.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(urlStr);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);
                conn.setRequestProperty("Accept-Encoding", "gzip");

                boolean hasUserAgent = false;
                if (headersObj != null) {
                    Iterator<String> keys = headersObj.keys();
                    while (keys.hasNext()) {
                        String key = keys.next();
                        String val = headersObj.optString(key, "");
                        if (!val.isEmpty()) {
                            conn.setRequestProperty(key, val);
                            if ("user-agent".equalsIgnoreCase(key)) {
                                hasUserAgent = true;
                            }
                        }
                    }
                }
                if (!hasUserAgent) {
                    conn.setRequestProperty("User-Agent", "PixelMeteoApp/1.0 (Android)");
                }

                int status = conn.getResponseCode();
                InputStream rawStream = status < 400 ? conn.getInputStream() : conn.getErrorStream();
                String body = "";
                if (rawStream != null) {
                    String encoding = conn.getContentEncoding();
                    InputStream decoded = (encoding != null && encoding.toLowerCase().contains("gzip"))
                            ? new GZIPInputStream(rawStream)
                            : rawStream;
                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(decoded, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            sb.append(line);
                        }
                    }
                    body = sb.toString();
                }

                JSObject ret = new JSObject();
                ret.put("status", status);
                ret.put("ok", status >= 200 && status < 300);
                ret.put("body", body);
                call.resolve(ret);
            } catch (Exception e) {
                call.reject("HTTP request failed: " + e.getMessage(), e);
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        });
    }

    @PluginMethod
    public void getCurrentLocation(PluginCall call) {
        if (getPermissionState("location") != PermissionState.GRANTED) {
            requestPermissionForAlias("location", call, "locationPermsCallback");
            return;
        }
        performLocationLookup(call);
    }

    @PermissionCallback
    private void locationPermsCallback(PluginCall call) {
        if (getPermissionState("location") == PermissionState.GRANTED) {
            performLocationLookup(call);
        } else {
            call.reject("未授予位置权限，请在系统设置中开启定位权限");
        }
    }

    @SuppressWarnings("MissingPermission")
    private void performLocationLookup(PluginCall call) {
        Context ctx = getContext();
        LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) {
            call.reject("系统定位服务不可用");
            return;
        }

        // 先尝试 5 分钟内有效缓存位置
        Location bestLast = null;
        String[] providers = {LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER};
        for (String p : providers) {
            try {
                if (!lm.isProviderEnabled(p)) continue;
                Location loc = lm.getLastKnownLocation(p);
                if (loc != null) {
                    if (bestLast == null || loc.getTime() > bestLast.getTime()) {
                        bestLast = loc;
                    }
                }
            } catch (Exception ignored) {
            }
        }

        if (bestLast != null
                && (System.currentTimeMillis() - bestLast.getTime() < 5 * 60 * 1000L)
                && (!bestLast.hasAccuracy() || bestLast.getAccuracy() <= 500f)) {
            resolveLocationWithGeocode(ctx, bestLast, call);
            return;
        }

        String activeProvider = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)) {
            activeProvider = LocationManager.FUSED_PROVIDER;
        } else if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            activeProvider = LocationManager.NETWORK_PROVIDER;
        } else if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            activeProvider = LocationManager.GPS_PROVIDER;
        }

        if (activeProvider == null) {
            if (bestLast != null) {
                resolveLocationWithGeocode(ctx, bestLast, call);
            } else {
                call.reject("请先开启手机定位 (GPS) 服务");
            }
            return;
        }

        final AtomicBoolean done = new AtomicBoolean(false);
        final Location fallbackLast = bestLast;
        final Handler mainHandler = new Handler(Looper.getMainLooper());

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            CancellationSignal signal = new CancellationSignal();
            mainHandler.postDelayed(() -> {
                if (done.compareAndSet(false, true)) {
                    signal.cancel();
                    if (fallbackLast != null) {
                        resolveLocationWithGeocode(ctx, fallbackLast, call);
                    } else {
                        call.reject("定位请求超时，请检查室外 GPS 信号或网络");
                    }
                }
            }, 8000);

            lm.getCurrentLocation(activeProvider, signal, ctx.getMainExecutor(), location -> {
                if (done.compareAndSet(false, true)) {
                    if (location != null) {
                        resolveLocationWithGeocode(ctx, location, call);
                    } else if (fallbackLast != null) {
                        resolveLocationWithGeocode(ctx, fallbackLast, call);
                    } else {
                        call.reject("未能获取到有效坐标");
                    }
                }
            });
        } else {
            final LocationListener listener = new LocationListener() {
                @Override
                public void onLocationChanged(@NonNull Location location) {
                    if (done.compareAndSet(false, true)) {
                        try { lm.removeUpdates(this); } catch (Exception ignored) {}
                        resolveLocationWithGeocode(ctx, location, call);
                    }
                }

                @Override
                public void onStatusChanged(String provider, int status, Bundle extras) {}

                @Override
                public void onProviderEnabled(@NonNull String provider) {}

                @Override
                public void onProviderDisabled(@NonNull String provider) {}
            };

            mainHandler.postDelayed(() -> {
                if (done.compareAndSet(false, true)) {
                    try { lm.removeUpdates(listener); } catch (Exception ignored) {}
                    if (fallbackLast != null) {
                        resolveLocationWithGeocode(ctx, fallbackLast, call);
                    } else {
                        call.reject("定位请求超时");
                    }
                }
            }, 8000);

            mainHandler.post(() -> {
                try {
                    lm.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, listener, Looper.getMainLooper());
                } catch (Exception e) {
                    try {
                        lm.requestSingleUpdate(LocationManager.GPS_PROVIDER, listener, Looper.getMainLooper());
                    } catch (Exception ex) {
                        if (done.compareAndSet(false, true)) {
                            call.reject("无法启动定位: " + ex.getMessage());
                        }
                    }
                }
            });
        }
    }

    private void resolveLocationWithGeocode(Context ctx, Location loc, PluginCall call) {
        HTTP_EXECUTOR.execute(() -> {
            String cityName = "";
            String province = "";
            String city = "";
            String district = "";
            String street = "";
            try {
                if (Geocoder.isPresent()) {
                    Geocoder geocoder = new Geocoder(ctx, Locale.SIMPLIFIED_CHINESE);
                    @SuppressWarnings("deprecation")
                    List<Address> list = geocoder.getFromLocation(loc.getLatitude(), loc.getLongitude(), 1);
                    if (list != null && !list.isEmpty()) {
                        Address addr = list.get(0);
                        String admin = addr.getAdminArea();
                        String locality = addr.getLocality();
                        String sub = addr.getSubLocality();
                        String thoroughfare = addr.getThoroughfare();
                        String feature = addr.getFeatureName();

                        province = admin != null ? admin.trim() : "";
                        city = (locality != null && !locality.trim().isEmpty()) ? locality.trim() : province;
                        district = sub != null ? sub.trim() : "";
                        if (thoroughfare != null && !thoroughfare.trim().isEmpty()) {
                            street = thoroughfare.trim();
                        } else if (feature != null && !feature.trim().isEmpty()
                                && !feature.trim().matches("^\\d+$")
                                && !feature.trim().equals(district)
                                && !feature.trim().equals(city)) {
                            street = feature.trim();
                        }

                        StringBuilder sb = new StringBuilder();
                        if (!city.isEmpty()) sb.append(city);
                        else if (!province.isEmpty()) sb.append(province);

                        if (!district.isEmpty() && !district.equals(city)) {
                            if (sb.length() > 0) sb.append(" · ");
                            sb.append(district);
                        }
                        if (!street.isEmpty() && !street.equals(district) && !street.equals(city)) {
                            if (sb.length() > 0) sb.append(" · ");
                            sb.append(street);
                        }
                        cityName = sb.toString();
                    }
                }
            } catch (Exception ignored) {
            }

            JSObject ret = new JSObject();
            ret.put("lat", loc.getLatitude());
            ret.put("lon", loc.getLongitude());
            ret.put("accuracy", loc.getAccuracy());
            ret.put("cityName", cityName);
            ret.put("province", province);
            ret.put("city", city);
            ret.put("district", district);
            ret.put("street", street);
            call.resolve(ret);
        });
    }

    @PluginMethod
    public void vibrate(PluginCall call) {
        String style = call.getString("style", "light");
        Context ctx = getContext();
        try {
            Vibrator vibrator;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                VibratorManager vm = (VibratorManager) ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                vibrator = vm != null ? vm.getDefaultVibrator() : null;
            } else {
                @SuppressWarnings("deprecation")
                Vibrator v = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
                vibrator = v;
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                long ms = "heavy".equals(style) ? 28 : ("medium".equals(style) ? 18 : ("tick".equals(style) ? 6 : 12));
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    int amp = "heavy".equals(style) ? 190 : ("medium".equals(style) ? 140 : 90);
                    vibrator.vibrate(VibrationEffect.createOneShot(ms, amp));
                } else {
                    @SuppressWarnings("deprecation")
                    long d = ms;
                    vibrator.vibrate(d);
                }
            }
        } catch (Exception ignored) {
        }
        call.resolve();
    }

    @PluginMethod
    public void syncWidgetData(PluginCall call) {
        Context ctx = getContext();
        WidgetPrefs prefs = new WidgetPrefs(ctx);

        String cityName = call.getString("cityName", prefs.getCityName());
        Double latObj = call.getDouble("lat", (double) prefs.getLat());
        Double lonObj = call.getDouble("lon", (double) prefs.getLon());
        float lat = latObj != null ? latObj.floatValue() : prefs.getLat();
        float lon = lonObj != null ? lonObj.floatValue() : prefs.getLon();
        String tempUnit = call.getString("tempUnit", prefs.getTempUnit());
        String windUnit = call.getString("windUnit", prefs.getWindUnit());
        String timeFormat = call.getString("timeFormat", prefs.getTimeFormat());
        String widgetTheme = call.getString("widgetTheme", prefs.getWidgetTheme());

        prefs.saveSettings(cityName, lat, lon, tempUnit, windUnit, timeFormat, widgetTheme);

        String dataSource = call.getString("dataSource", prefs.getDataSource());
        String qweatherHost = call.getString("qweatherHost", prefs.getQweatherHost());
        String qweatherKey = call.getString("qweatherKey", prefs.getQweatherKey());
        String qqProvince = call.getString("qqProvince", prefs.getQqProvince());
        String qqCity = call.getString("qqCity", prefs.getQqCity());
        String qqCounty = call.getString("qqCounty", "");
        prefs.saveDataSourceConfig(dataSource, qweatherHost, qweatherKey, qqProvince, qqCity, qqCounty);

        boolean notifOngoing = Boolean.TRUE.equals(call.getBoolean("notifOngoing", prefs.isNotifOngoing()));
        boolean notifAlerts = Boolean.TRUE.equals(call.getBoolean("notifAlerts", prefs.isNotifAlerts()));
        boolean notifRain = Boolean.TRUE.equals(call.getBoolean("notifRain", prefs.isNotifRain()));
        boolean notifBriefing = Boolean.TRUE.equals(call.getBoolean("notifBriefing", prefs.isNotifBriefing()));
        prefs.saveNotificationSettings(notifOngoing, notifAlerts, notifRain, notifBriefing);

        boolean hasWeather = Boolean.TRUE.equals(call.getBoolean("hasWeather", false));
        boolean fetchNow = Boolean.TRUE.equals(call.getBoolean("fetchNow", false));

        if (hasWeather) {
            Double tempObj = call.getDouble("tempC", 0.0);
            Double maxObj = call.getDouble("tempMaxC", tempObj);
            Double minObj = call.getDouble("tempMinC", tempObj);
            Integer codeObj = call.getInt("weatherCode", 0);
            Integer isDayObj = call.getInt("isDay", 1);
            Double windObj = call.getDouble("windKmh", 0.0);

            prefs.saveWeather(
                    tempObj != null ? tempObj.floatValue() : 0f,
                    maxObj != null ? maxObj.floatValue() : 0f,
                    minObj != null ? minObj.floatValue() : 0f,
                    codeObj != null ? codeObj : 0,
                    isDayObj != null ? isDayObj : 1,
                    windObj != null ? windObj.floatValue() : 0f
            );

            Integer aqiObj = call.getInt("aqi", prefs.getAqi());
            String aqiName = call.getString("aqiName", prefs.getAqiName());
            String dailyJson = call.getString("dailySummaryJson", prefs.getDailySummaryJson());
            String alertTitle = call.getString("alertTitle", "");
            String alertLevel = call.getString("alertLevel", "");
            String rainSoonText = call.getString("rainSoonText", "");
            prefs.saveExtendedWeather(
                    aqiObj != null ? aqiObj : -1,
                    aqiName,
                    dailyJson,
                    alertTitle,
                    alertLevel,
                    rainSoonText
            );
        } else if (fetchNow) {
            prefs.clearWeather();
        }

        WeatherClockWidgetProvider.updateAllWidgetTypes(ctx);
        WeatherNotificationHelper.updateOngoingNotification(ctx);
        WeatherSyncWorker.syncSchedule(ctx);

        if (!hasWeather || fetchNow) {
            WeatherClockWidgetProvider.fetchWeatherAsync(ctx);
        }

        JSObject ret = new JSObject();
        ret.put("ok", true);
        ret.put("widgetCount", WeatherClockWidgetProvider.getTotalActiveWidgetCount(ctx));
        call.resolve(ret);
    }

    @PluginMethod
    public void updateNotificationSettings(PluginCall call) {
        Context ctx = getContext();
        WidgetPrefs prefs = new WidgetPrefs(ctx);
        boolean notifOngoing = Boolean.TRUE.equals(call.getBoolean("notifOngoing", prefs.isNotifOngoing()));
        boolean notifAlerts = Boolean.TRUE.equals(call.getBoolean("notifAlerts", prefs.isNotifAlerts()));
        boolean notifRain = Boolean.TRUE.equals(call.getBoolean("notifRain", prefs.isNotifRain()));
        boolean notifBriefing = Boolean.TRUE.equals(call.getBoolean("notifBriefing", prefs.isNotifBriefing()));

        prefs.saveNotificationSettings(notifOngoing, notifAlerts, notifRain, notifBriefing);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && prefs.hasAnyNotificationEnabled()
                && getPermissionState("notifications") != PermissionState.GRANTED) {
            requestPermissionForAlias("notifications", call, "notifPermsCallback");
            return;
        }

        WeatherNotificationHelper.updateOngoingNotification(ctx);
        WeatherSyncWorker.syncSchedule(ctx);
        JSObject ret = new JSObject();
        ret.put("ok", true);
        call.resolve(ret);
    }

    @PermissionCallback
    private void notifPermsCallback(PluginCall call) {
        Context ctx = getContext();
        WeatherNotificationHelper.updateOngoingNotification(ctx);
        WeatherSyncWorker.syncSchedule(ctx);
        JSObject ret = new JSObject();
        ret.put("ok", true);
        ret.put("granted", WeatherNotificationHelper.hasNotificationPermission(ctx));
        call.resolve(ret);
    }

    @PluginMethod
    public void triggerTestNotification(PluginCall call) {
        Context ctx = getContext();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && getPermissionState("notifications") != PermissionState.GRANTED) {
            requestPermissionForAlias("notifications", call, "testNotifPermsCallback");
            return;
        }
        boolean sent = WeatherNotificationHelper.sendTestNotification(ctx);
        JSObject ret = new JSObject();
        ret.put("ok", sent);
        call.resolve(ret);
    }

    @PermissionCallback
    private void testNotifPermsCallback(PluginCall call) {
        boolean sent = WeatherNotificationHelper.sendTestNotification(getContext());
        JSObject ret = new JSObject();
        ret.put("ok", sent);
        call.resolve(ret);
    }

    @PluginMethod
    public void requestPinWidget(PluginCall call) {
        Context ctx = getContext();
        String widgetType = call.getString("widgetType", "clock");
        Class<?> providerCls = WeatherClockWidgetProvider.class;
        if ("compact".equals(widgetType)) {
            providerCls = WeatherCompactWidgetProvider.class;
        } else if ("forecast".equals(widgetType)) {
            providerCls = WeatherForecastWidgetProvider.class;
        }

        boolean supported = false;
        boolean requested = false;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            if (mgr != null && mgr.isRequestPinAppWidgetSupported()) {
                supported = true;
                ComponentName provider = new ComponentName(ctx, providerCls);
                requested = mgr.requestPinAppWidget(provider, null, null);
            }
        }

        JSObject ret = new JSObject();
        ret.put("supported", supported);
        ret.put("requested", requested);
        call.resolve(ret);
    }

    @PluginMethod
    public void getWidgetStatus(PluginCall call) {
        Context ctx = getContext();
        boolean supported = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            supported = mgr != null && mgr.isRequestPinAppWidgetSupported();
        }

        JSObject ret = new JSObject();
        ret.put("supported", supported);
        ret.put("clockCount", WeatherClockWidgetProvider.getActiveWidgetCount(ctx));
        ret.put("compactCount", WeatherCompactWidgetProvider.getActiveWidgetCount(ctx));
        ret.put("forecastCount", WeatherForecastWidgetProvider.getActiveWidgetCount(ctx));
        ret.put("widgetCount", WeatherClockWidgetProvider.getTotalActiveWidgetCount(ctx));
        call.resolve(ret);
    }
}
