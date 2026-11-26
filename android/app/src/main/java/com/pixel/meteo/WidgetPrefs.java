package com.pixel.meteo;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public final class WidgetPrefs {
    private static final String PREFS_NAME = "pixel_meteo_widget_prefs";

    private static final String KEY_CITY_NAME = "city_name";
    private static final String KEY_LAT = "lat";
    private static final String KEY_LON = "lon";
    private static final String KEY_TEMP_UNIT = "temp_unit";
    private static final String KEY_WIND_UNIT = "wind_unit";
    private static final String KEY_TIME_FORMAT = "time_format";
    private static final String KEY_WIDGET_THEME = "widget_theme";

    private static final String KEY_DATA_SOURCE = "data_source";
    private static final String KEY_QWEATHER_HOST = "qweather_host";
    private static final String KEY_QWEATHER_KEY = "qweather_key";
    private static final String KEY_QQ_PROVINCE = "qq_province";
    private static final String KEY_QQ_CITY = "qq_city";
    private static final String KEY_QQ_COUNTY = "qq_county";

    private static final String KEY_HAS_WEATHER = "has_weather";
    private static final String KEY_TEMP_C = "temp_c";
    private static final String KEY_TEMP_MAX_C = "temp_max_c";
    private static final String KEY_TEMP_MIN_C = "temp_min_c";
    private static final String KEY_WEATHER_CODE = "weather_code";
    private static final String KEY_IS_DAY = "is_day";
    private static final String KEY_WIND_KMH = "wind_kmh";
    private static final String KEY_AQI = "aqi";
    private static final String KEY_AQI_NAME = "aqi_name";
    private static final String KEY_DAILY_SUMMARY_JSON = "daily_summary_json";
    private static final String KEY_ALERT_TITLE = "alert_title";
    private static final String KEY_ALERT_LEVEL = "alert_level";
    private static final String KEY_RAIN_SOON_TEXT = "rain_soon_text";
    private static final String KEY_UPDATED_AT = "updated_at";

    private static final String KEY_NOTIF_ONGOING = "notif_ongoing";
    private static final String KEY_NOTIF_ALERTS = "notif_alerts";
    private static final String KEY_NOTIF_RAIN = "notif_rain";
    private static final String KEY_NOTIF_BRIEFING = "notif_briefing";
    private static final String KEY_LAST_ALERT_SIG = "last_alert_sig";
    private static final String KEY_LAST_RAIN_NOTIFY_AT = "last_rain_notify_at";
    private static final String KEY_LAST_MORNING_DATE = "last_morning_date";
    private static final String KEY_LAST_EVENING_DATE = "last_evening_date";

    private final SharedPreferences prefs;

    public WidgetPrefs(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public void saveSettings(
            String cityName,
            float lat,
            float lon,
            String tempUnit,
            String windUnit,
            String timeFormat,
            String widgetTheme
    ) {
        SharedPreferences.Editor ed = prefs.edit();
        if (cityName != null && !cityName.trim().isEmpty()) {
            ed.putString(KEY_CITY_NAME, cityName.trim());
        }
        ed.putFloat(KEY_LAT, lat);
        ed.putFloat(KEY_LON, lon);
        ed.putString(KEY_TEMP_UNIT, "F".equals(tempUnit) ? "F" : "C");
        ed.putString(KEY_WIND_UNIT, normalizeWindUnit(windUnit));
        ed.putString(KEY_TIME_FORMAT, "12h".equals(timeFormat) ? "12h" : "24h");
        ed.putString(KEY_WIDGET_THEME, normalizeWidgetTheme(widgetTheme));
        ed.apply();
    }

    public void saveDataSourceConfig(
            String dataSource,
            String qweatherHost,
            String qweatherKey,
            String qqProvince,
            String qqCity,
            String qqCounty
    ) {
        SharedPreferences.Editor ed = prefs.edit();
        ed.putString(KEY_DATA_SOURCE, normalizeDataSource(dataSource));
        if (qweatherHost != null) {
            ed.putString(KEY_QWEATHER_HOST, qweatherHost.trim());
        }
        if (qweatherKey != null) {
            ed.putString(KEY_QWEATHER_KEY, qweatherKey.trim());
        }
        if (qqProvince != null && !qqProvince.trim().isEmpty()) {
            ed.putString(KEY_QQ_PROVINCE, qqProvince.trim());
        }
        if (qqCity != null && !qqCity.trim().isEmpty()) {
            ed.putString(KEY_QQ_CITY, qqCity.trim());
        }
        ed.putString(KEY_QQ_COUNTY, qqCounty != null ? qqCounty.trim() : "");
        ed.apply();
    }

    public void saveNotificationSettings(
            boolean notifOngoing,
            boolean notifAlerts,
            boolean notifRain,
            boolean notifBriefing
    ) {
        prefs.edit()
                .putBoolean(KEY_NOTIF_ONGOING, notifOngoing)
                .putBoolean(KEY_NOTIF_ALERTS, notifAlerts)
                .putBoolean(KEY_NOTIF_RAIN, notifRain)
                .putBoolean(KEY_NOTIF_BRIEFING, notifBriefing)
                .apply();
    }

    public void saveWeather(
            float tempC,
            float tempMaxC,
            float tempMinC,
            int weatherCode,
            int isDay,
            float windKmh
    ) {
        prefs.edit()
                .putBoolean(KEY_HAS_WEATHER, true)
                .putFloat(KEY_TEMP_C, tempC)
                .putFloat(KEY_TEMP_MAX_C, tempMaxC)
                .putFloat(KEY_TEMP_MIN_C, tempMinC)
                .putInt(KEY_WEATHER_CODE, weatherCode)
                .putInt(KEY_IS_DAY, isDay)
                .putFloat(KEY_WIND_KMH, windKmh)
                .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
                .apply();
    }

    public void saveExtendedWeather(
            int aqi,
            String aqiName,
            String dailySummaryJson,
            String alertTitle,
            String alertLevel,
            String rainSoonText
    ) {
        SharedPreferences.Editor ed = prefs.edit();
        ed.putInt(KEY_AQI, aqi);
        if (aqiName != null) ed.putString(KEY_AQI_NAME, aqiName);
        if (dailySummaryJson != null && !dailySummaryJson.isEmpty()) {
            ed.putString(KEY_DAILY_SUMMARY_JSON, dailySummaryJson);
        }
        ed.putString(KEY_ALERT_TITLE, alertTitle != null ? alertTitle : "");
        ed.putString(KEY_ALERT_LEVEL, alertLevel != null ? alertLevel : "");
        ed.putString(KEY_RAIN_SOON_TEXT, rainSoonText != null ? rainSoonText : "");
        ed.apply();
    }

    public void clearWeather() {
        prefs.edit().putBoolean(KEY_HAS_WEATHER, false).apply();
    }

    public String getCityName() {
        return prefs.getString(KEY_CITY_NAME, "北京市");
    }

    public float getLat() {
        return prefs.getFloat(KEY_LAT, 39.9042f);
    }

    public float getLon() {
        return prefs.getFloat(KEY_LON, 116.4074f);
    }

    public String getTempUnit() {
        return prefs.getString(KEY_TEMP_UNIT, "C");
    }

    public String getWindUnit() {
        return prefs.getString(KEY_WIND_UNIT, "kmh");
    }

    public String getTimeFormat() {
        return prefs.getString(KEY_TIME_FORMAT, "24h");
    }

    public String getWidgetTheme() {
        return normalizeWidgetTheme(prefs.getString(KEY_WIDGET_THEME, "classic"));
    }

    public String getDataSource() {
        return normalizeDataSource(prefs.getString(KEY_DATA_SOURCE, "qq"));
    }

    public String getQweatherHost() {
        return prefs.getString(KEY_QWEATHER_HOST, "");
    }

    public String getQweatherKey() {
        return prefs.getString(KEY_QWEATHER_KEY, "");
    }

    public String getQqProvince() {
        return prefs.getString(KEY_QQ_PROVINCE, "北京市");
    }

    public String getQqCity() {
        return prefs.getString(KEY_QQ_CITY, "北京市");
    }

    public String getQqCounty() {
        return prefs.getString(KEY_QQ_COUNTY, "");
    }

    public boolean hasWeather() {
        return prefs.getBoolean(KEY_HAS_WEATHER, false);
    }

    public float getTempC() {
        return prefs.getFloat(KEY_TEMP_C, 0f);
    }

    public float getTempMaxC() {
        return prefs.getFloat(KEY_TEMP_MAX_C, 0f);
    }

    public float getTempMinC() {
        return prefs.getFloat(KEY_TEMP_MIN_C, 0f);
    }

    public int getWeatherCode() {
        return prefs.getInt(KEY_WEATHER_CODE, 0);
    }

    public int getIsDay() {
        return prefs.getInt(KEY_IS_DAY, 1);
    }

    public float getWindKmh() {
        return prefs.getFloat(KEY_WIND_KMH, 0f);
    }

    public int getAqi() {
        return prefs.getInt(KEY_AQI, -1);
    }

    public String getAqiName() {
        return prefs.getString(KEY_AQI_NAME, "");
    }

    public String getDailySummaryJson() {
        return prefs.getString(KEY_DAILY_SUMMARY_JSON, "[]");
    }

    public String getAlertTitle() {
        return prefs.getString(KEY_ALERT_TITLE, "");
    }

    public String getAlertLevel() {
        return prefs.getString(KEY_ALERT_LEVEL, "");
    }

    public String getRainSoonText() {
        return prefs.getString(KEY_RAIN_SOON_TEXT, "");
    }

    public boolean isNotifOngoing() {
        return prefs.getBoolean(KEY_NOTIF_ONGOING, false);
    }

    public boolean isNotifAlerts() {
        return prefs.getBoolean(KEY_NOTIF_ALERTS, true);
    }

    public boolean isNotifRain() {
        return prefs.getBoolean(KEY_NOTIF_RAIN, false);
    }

    public boolean isNotifBriefing() {
        return prefs.getBoolean(KEY_NOTIF_BRIEFING, false);
    }

    public boolean hasAnyNotificationEnabled() {
        return isNotifOngoing() || isNotifAlerts() || isNotifRain() || isNotifBriefing();
    }

    public String getLastAlertSig() {
        return prefs.getString(KEY_LAST_ALERT_SIG, "");
    }

    public void setLastAlertSig(String sig) {
        prefs.edit().putString(KEY_LAST_ALERT_SIG, sig != null ? sig : "").apply();
    }

    public long getLastRainNotifyAt() {
        return prefs.getLong(KEY_LAST_RAIN_NOTIFY_AT, 0L);
    }

    public void setLastRainNotifyAt(long ts) {
        prefs.edit().putLong(KEY_LAST_RAIN_NOTIFY_AT, ts).apply();
    }

    public String getLastMorningDate() {
        return prefs.getString(KEY_LAST_MORNING_DATE, "");
    }

    public void setLastMorningDate(String dateStr) {
        prefs.edit().putString(KEY_LAST_MORNING_DATE, dateStr).apply();
    }

    public String getLastEveningDate() {
        return prefs.getString(KEY_LAST_EVENING_DATE, "");
    }

    public void setLastEveningDate(String dateStr) {
        prefs.edit().putString(KEY_LAST_EVENING_DATE, dateStr).apply();
    }

    private static String normalizeWindUnit(String unit) {
        if ("ms".equals(unit) || "mph".equals(unit) || "kn".equals(unit) || "bft".equals(unit)) {
            return unit;
        }
        return "kmh";
    }

    public static String normalizeWidgetTheme(String theme) {
        if ("translucent".equals(theme) || "clear".equals(theme) || "gameboy".equals(theme)) {
            return theme;
        }
        return "classic";
    }

    public static int getWidgetBgRes(String theme) {
        if ("translucent".equals(theme)) return R.drawable.widget_pixel_bg_glass;
        if ("clear".equals(theme)) return R.drawable.widget_pixel_bg_clear;
        if ("gameboy".equals(theme)) return R.drawable.widget_pixel_bg_gameboy;
        return R.drawable.widget_pixel_bg;
    }

    public static String normalizeDataSource(String ds) {
        if ("metno".equals(ds) || "qweather".equals(ds) || "openmeteo".equals(ds)) {
            return ds;
        }
        return "qq";
    }

    public static String formatDayLabelFromDate(String dateStr, int index) {
        if (index == 0) return "今天";
        if (index == 1) return "明天";
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            Date dt = sdf.parse(dateStr);
            if (dt != null) {
                Calendar cal = Calendar.getInstance();
                cal.setTime(dt);
                String[] names = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};
                return names[cal.get(Calendar.DAY_OF_WEEK) - 1];
            }
        } catch (Exception ignored) {
        }
        return "+" + index + "d";
    }

    public static int cmaCodeToWmo(String code) {
        if (code == null) return 2;
        String c = code.trim();
        if (c.length() == 1) c = "0" + c;
        switch (c) {
            case "00":
                return 0;
            case "01":
                return 2;
            case "02":
                return 3;
            case "03":
                return 80;
            case "04":
            case "05":
                return 95;
            case "06":
            case "13":
            case "14":
            case "15":
            case "16":
            case "17":
            case "26":
            case "27":
            case "28":
                return 71;
            case "07":
            case "21":
                return 61;
            case "08":
            case "22":
                return 63;
            case "09":
            case "10":
            case "11":
            case "12":
            case "23":
            case "24":
            case "25":
                return 65;
            case "19":
                return 66;
            case "18":
            case "20":
            case "29":
            case "30":
            case "31":
            case "32":
            case "49":
            case "53":
            case "54":
            case "55":
            case "56":
            case "57":
            case "58":
                return 45;
            default:
                return 2;
        }
    }

    public static int metNoSymbolToWmo(String sym) {
        if (sym == null) return 2;
        String s = sym.toLowerCase(Locale.US)
                .replace("_day", "")
                .replace("_night", "")
                .replace("_polartwilight", "");
        if ("clearsky".equals(s)) return 0;
        if ("fair".equals(s) || "partlycloudy".equals(s)) return 2;
        if ("cloudy".equals(s)) return 3;
        if ("fog".equals(s)) return 45;
        if (s.contains("thunder")) return 95;
        if (s.contains("snow") || s.contains("sleet")) return 71;
        if (s.startsWith("heavyrain")) return 65;
        if (s.startsWith("lightrain")) return 51;
        if (s.contains("rain")) return 61;
        return 2;
    }

    public static int qweatherIconToWmo(String icon) {
        if (icon == null) return 2;
        int code;
        try {
            code = Integer.parseInt(icon.trim());
        } catch (NumberFormatException e) {
            return 2;
        }
        if (code == 100 || code == 150) return 0;
        if ((code >= 101 && code <= 103) || (code >= 151 && code <= 153)) return 2;
        if (code == 104 || code == 154) return 3;
        if (code == 300 || code == 301 || code == 350 || code == 351) return 80;
        if (code >= 302 && code <= 304) return 95;
        if (code == 305 || code == 309) return 51;
        if (code == 306 || code == 314 || code == 315 || code == 399) return 61;
        if (code == 307 || code == 308 || (code >= 310 && code <= 312) || (code >= 316 && code <= 318)) return 65;
        if (code >= 400 && code <= 499) return 71;
        if (code >= 500 && code <= 515) return 45;
        return 2;
    }

    public static float qqWindPowerToKmh(String powerStr) {
        float[] kmhByBeaufort = {1f, 4f, 9f, 15f, 24f, 33f, 44f, 55f, 68f, 81f, 95f, 110f, 125f};
        if (powerStr == null || powerStr.trim().isEmpty()) return 9f;
        String s = powerStr.trim().replace("级", "");
        int level = 2;
        try {
            if (s.contains("-")) {
                String[] parts = s.split("-");
                int a = Integer.parseInt(parts[0].replaceAll("[^0-9]", ""));
                int b = Integer.parseInt(parts[1].replaceAll("[^0-9]", ""));
                level = Math.round((a + b) / 2f);
            } else if (s.startsWith("<") || s.startsWith("≤")) {
                int v = Integer.parseInt(s.replaceAll("[^0-9]", ""));
                level = Math.max(1, v - 1);
            } else {
                level = Integer.parseInt(s.replaceAll("[^0-9]", ""));
            }
        } catch (Exception ignored) {
            level = 2;
        }
        level = Math.max(0, Math.min(kmhByBeaufort.length - 1, level));
        return kmhByBeaufort[level];
    }

    public static String shortCityName(String name) {
        if (name == null || name.trim().isEmpty()) return "北京市";
        String[] parts = name.trim().split("\\s*·\\s*");
        if (parts.length >= 2) {
            for (int i = 1; i < parts.length; i++) {
                String p = parts[i];
                if (p.endsWith("区") || p.endsWith("县") || p.endsWith("旗") || p.endsWith("市")) {
                    return p;
                }
            }
            if (parts[1].matches(".*[\\u4e00-\\u9fa5].*")) {
                return parts[1];
            }
        }
        return parts[0];
    }

    public static String formatTemp(float tempC, String tempUnit, boolean withUnit) {
        float val = "F".equals(tempUnit) ? (tempC * 9f / 5f + 32f) : tempC;
        int rounded = Math.round(val);
        if (!withUnit) {
            return rounded + "°";
        }
        return rounded + ("F".equals(tempUnit) ? "°F" : "°C");
    }

    public static int getWindBeaufortLevel(float kmh) {
        int[] thresholds = {1, 5, 11, 19, 28, 38, 49, 61, 74, 88, 102, 117};
        for (int i = 0; i < thresholds.length; i++) {
            if (kmh <= thresholds[i]) return i;
        }
        return 12;
    }

    public static String formatWind(float kmh, String windUnit) {
        if ("ms".equals(windUnit)) {
            return String.format(Locale.US, "%.1fm/s", kmh / 3.6f);
        }
        if ("mph".equals(windUnit)) {
            return Math.round(kmh * 0.621371f) + "mph";
        }
        if ("kn".equals(windUnit)) {
            return Math.round(kmh * 0.539957f) + "kt";
        }
        if ("bft".equals(windUnit)) {
            return getWindBeaufortLevel(kmh) + "级";
        }
        return Math.round(kmh) + "km/h";
    }

    public static String getWeatherLabel(int code, int isDay) {
        if (code == 0) return isDay != 0 ? "晴朗" : "晴夜";
        if (code == 1 || code == 2) return isDay != 0 ? "少云转多云" : "夜间少云";
        if (code == 3) return "阴天";
        if (code == 45 || code == 48) return "雾 / 冻雾";
        if (code >= 51 && code <= 57) return "毛毛雨";
        if ((code >= 61 && code <= 67) || (code >= 80 && code <= 82)) {
            return (code == 65 || code == 82) ? "强降雨" : "降雨";
        }
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return "降雪";
        if (code >= 95 && code <= 99) return "雷暴";
        return "多云";
    }

    public static int getWeatherIconRes(int code, int isDay) {
        if (code == 0) return isDay != 0 ? R.drawable.ic_pixel_clear_day : R.drawable.ic_pixel_clear_night;
        if (code == 1 || code == 2) {
            return isDay != 0 ? R.drawable.ic_pixel_partly_cloudy : R.drawable.ic_pixel_partly_cloudy_night;
        }
        if (code == 3) return R.drawable.ic_pixel_cloudy;
        if (code == 45 || code == 48) return R.drawable.ic_pixel_fog;
        if (code >= 51 && code <= 57) return R.drawable.ic_pixel_drizzle;
        if ((code >= 61 && code <= 67) || (code >= 80 && code <= 82)) return R.drawable.ic_pixel_rain;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return R.drawable.ic_pixel_snow;
        if (code >= 95 && code <= 99) return R.drawable.ic_pixel_thunderstorm;
        return R.drawable.ic_pixel_cloudy;
    }

    public static int getTempColorInt(float tempC) {
        if (tempC <= 0f) return 0xFF5EC2B7;
        if (tempC <= 14f) return 0xFF84D97C;
        if (tempC <= 26f) return 0xFFF2C14E;
        return 0xFFE06C65;
    }
}
