package com.pixel.meteo;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.GZIPInputStream;

public final class WeatherNativeFetcher {

    public static final class FetchResult {
        public final boolean updated;
        public final String alertTitle;
        public final String alertLevel;
        public final String rainSoonText;

        public FetchResult(boolean updated, String alertTitle, String alertLevel, String rainSoonText) {
            this.updated = updated;
            this.alertTitle = alertTitle != null ? alertTitle : "";
            this.alertLevel = alertLevel != null ? alertLevel : "";
            this.rainSoonText = rainSoonText != null ? rainSoonText : "";
        }
    }

    private WeatherNativeFetcher() {}

    public static FetchResult fetchAndSave(Context context) {
        WidgetPrefs prefs = new WidgetPrefs(context);
        String ds = prefs.getDataSource();
        FetchResult res;

        if ("qq".equals(ds)) {
            res = fetchQq(prefs);
            if (!res.updated) {
                res = fetchMetNo(prefs);
            }
        } else if ("metno".equals(ds)) {
            res = fetchMetNo(prefs);
        } else if ("qweather".equals(ds)) {
            res = fetchQWeather(prefs);
            if (!res.updated) {
                res = fetchQq(prefs);
                if (!res.updated) {
                    res = fetchMetNo(prefs);
                }
            }
        } else {
            res = fetchOpenMeteo(prefs);
            if (!res.updated) {
                res = fetchMetNo(prefs);
            }
        }
        return res;
    }

    private static String httpGetString(String urlStr, Map<String, String> headers) throws Exception {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("Accept-Encoding", "gzip");
            boolean hasUa = false;
            if (headers != null) {
                for (Map.Entry<String, String> entry : headers.entrySet()) {
                    conn.setRequestProperty(entry.getKey(), entry.getValue());
                    if ("user-agent".equalsIgnoreCase(entry.getKey())) {
                        hasUa = true;
                    }
                }
            }
            if (!hasUa) {
                conn.setRequestProperty("User-Agent", "PixelMeteoApp/1.0 (Android)");
            }

            int status = conn.getResponseCode();
            if (status < 200 || status >= 300) {
                return null;
            }
            InputStream raw = conn.getInputStream();
            String encoding = conn.getContentEncoding();
            InputStream decoded = (encoding != null && encoding.toLowerCase(Locale.US).contains("gzip"))
                    ? new GZIPInputStream(raw)
                    : raw;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(decoded, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
            }
            return sb.toString();
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static FetchResult fetchQq(WidgetPrefs prefs) {
        try {
            String province = URLEncoder.encode(prefs.getQqProvince(), "UTF-8");
            String city = URLEncoder.encode(prefs.getQqCity(), "UTF-8");
            String countyRaw = prefs.getQqCounty();
            String baseUrl = "https://wis.qq.com/weather/common?source=pc&weather_type=observe|forecast_1h|forecast_24h|air|alarm&province="
                    + province + "&city=" + city;
            String body = null;
            if (countyRaw != null && !countyRaw.isEmpty()) {
                String countyUrl = baseUrl + "&county=" + URLEncoder.encode(countyRaw, "UTF-8");
                body = httpGetString(countyUrl, null);
                if (body != null) {
                    try {
                        JSONObject testJson = new JSONObject(body);
                        if (testJson.optInt("status", 0) != 200
                                || testJson.optJSONObject("data") == null
                                || testJson.optJSONObject("data").optJSONObject("observe") == null) {
                            body = null;
                        }
                    } catch (Exception ignored) {
                        body = null;
                    }
                }
            }
            if (body == null) {
                body = httpGetString(baseUrl, null);
            }
            if (body == null) return new FetchResult(false, "", "", "");

            JSONObject json = new JSONObject(body);
            if (json.optInt("status", 0) != 200) return new FetchResult(false, "", "", "");
            JSONObject data = json.optJSONObject("data");
            if (data == null) return new FetchResult(false, "", "", "");
            JSONObject observe = data.optJSONObject("observe");
            if (observe == null) return new FetchResult(false, "", "", "");
            String degStr = observe.optString("degree", "");
            if (degStr.isEmpty()) return new FetchResult(false, "", "", "");

            float tempC = Float.parseFloat(degStr);
            int code = WidgetPrefs.cmaCodeToWmo(observe.optString("weather_code", "01"));
            float windKmh = WidgetPrefs.qqWindPowerToKmh(observe.optString("wind_power", "2"));
            int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            int isDay = (hour >= 6 && hour < 18) ? 1 : 0;

            float maxC = tempC;
            float minC = tempC;
            JSONArray summaryArr = new JSONArray();
            JSONObject f24 = data.optJSONObject("forecast_24h");
            if (f24 != null) {
                String todayStr = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
                List<JSONObject> days = new ArrayList<>();
                for (int i = 0; i < 8; i++) {
                    JSONObject item = f24.optJSONObject(String.valueOf(i));
                    if (item != null && item.optString("time", "").compareTo(todayStr) >= 0) {
                        days.add(item);
                    }
                }
                if (days.isEmpty()) {
                    for (int i = 1; i <= 5; i++) {
                        JSONObject item = f24.optJSONObject(String.valueOf(i));
                        if (item != null) days.add(item);
                    }
                }
                for (int idx = 0; idx < Math.min(5, days.size()); idx++) {
                    JSONObject dItem = days.get(idx);
                    float dMax = Float.parseFloat(dItem.optString("max_degree", String.valueOf(tempC)));
                    float dMin = Float.parseFloat(dItem.optString("min_degree", String.valueOf(tempC)));
                    int dCode = WidgetPrefs.cmaCodeToWmo(dItem.optString("day_weather_code", "01"));
                    if (idx == 0) {
                        maxC = dMax;
                        minC = dMin;
                    }
                    JSONObject obj = new JSONObject();
                    obj.put("dayLabel", WidgetPrefs.formatDayLabelFromDate(dItem.optString("time", ""), idx));
                    obj.put("weatherCode", dCode);
                    obj.put("minC", Math.round(dMin));
                    obj.put("maxC", Math.round(dMax));
                    summaryArr.put(obj);
                }
            }

            // AQI（区县查询时 data.air 可能为 null，自动补拉市级空气质量）
            int aqi = -1;
            String aqiName = "";
            JSONObject air = data.optJSONObject("air");
            if (air == null && countyRaw != null && !countyRaw.isEmpty()) {
                try {
                    String airBody = httpGetString(
                            "https://wis.qq.com/weather/common?source=pc&weather_type=air&province="
                                    + province + "&city=" + city,
                            null
                    );
                    if (airBody != null) {
                        JSONObject airJson = new JSONObject(airBody);
                        if (airJson.optInt("status", 0) == 200 && airJson.optJSONObject("data") != null) {
                            air = airJson.optJSONObject("data").optJSONObject("air");
                        }
                    }
                } catch (Exception ignored) {
                }
            }
            if (air != null) {
                aqi = air.optInt("aqi", -1);
                aqiName = air.optString("aqi_name", "");
            }

            // Alert
            String alertTitle = "";
            String alertLevel = "";
            JSONObject alarmObj = data.optJSONObject("alarm");
            JSONArray alarmArr = data.optJSONArray("alarm");
            JSONObject firstAlarm = null;
            if (alarmArr != null && alarmArr.length() > 0) {
                firstAlarm = alarmArr.optJSONObject(0);
            } else if (alarmObj != null && alarmObj.keys().hasNext()) {
                String firstKey = alarmObj.keys().next();
                firstAlarm = alarmObj.optJSONObject(firstKey);
            }
            if (firstAlarm != null) {
                alertTitle = firstAlarm.optString("type_name", "") + firstAlarm.optString("level_name", "");
                if (!alertTitle.isEmpty()) alertTitle += "预警";
                alertLevel = firstAlarm.optString("level_name", "yellow");
            }

            // Rain check in next 3 hours
            String rainSoon = "";
            if (code >= 51) {
                rainSoon = "当前正在" + WidgetPrefs.getWeatherLabel(code, isDay) + "，外出请携带雨具";
            } else {
                JSONObject f1h = data.optJSONObject("forecast_1h");
                if (f1h != null) {
                    for (int i = 0; i < 3; i++) {
                        JSONObject hItem = f1h.optJSONObject(String.valueOf(i));
                        if (hItem != null) {
                            int hWmo = WidgetPrefs.cmaCodeToWmo(hItem.optString("weather_code", "01"));
                            if (hWmo >= 51) {
                                rainSoon = "未来 3 小时内可能出现降水，建议备伞出行";
                                break;
                            }
                        }
                    }
                }
            }

            prefs.saveWeather(tempC, maxC, minC, code, isDay, windKmh);
            prefs.saveExtendedWeather(aqi, aqiName, summaryArr.toString(), alertTitle, alertLevel, rainSoon);
            return new FetchResult(true, alertTitle, alertLevel, rainSoon);
        } catch (Exception ignored) {
            return new FetchResult(false, "", "", "");
        }
    }

    private static FetchResult fetchMetNo(WidgetPrefs prefs) {
        try {
            String url = String.format(
                    Locale.US,
                    "https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=%.4f&lon=%.4f",
                    prefs.getLat(),
                    prefs.getLon()
            );
            Map<String, String> headers = Collections.singletonMap(
                    "User-Agent",
                    "PixelMeteoApp/1.0 (https://github.com/pixel-meteo)"
            );
            String body = httpGetString(url, headers);
            if (body == null) return new FetchResult(false, "", "", "");

            JSONObject json = new JSONObject(body);
            JSONObject props = json.optJSONObject("properties");
            if (props == null) return new FetchResult(false, "", "", "");
            JSONArray ts = props.optJSONArray("timeseries");
            if (ts == null || ts.length() == 0) return new FetchResult(false, "", "", "");

            JSONObject first = ts.getJSONObject(0);
            JSONObject firstData = first.getJSONObject("data");
            JSONObject details = firstData.getJSONObject("instant").getJSONObject("details");
            float tempC = (float) details.getDouble("air_temperature");
            float windKmh = (float) (details.optDouble("wind_speed", 0.0) * 3.6);

            String sym = "";
            JSONObject next1h = firstData.optJSONObject("next_1_hours");
            if (next1h != null && next1h.optJSONObject("summary") != null) {
                sym = next1h.getJSONObject("summary").optString("symbol_code", "");
            } else if (firstData.optJSONObject("next_6_hours") != null
                    && firstData.getJSONObject("next_6_hours").optJSONObject("summary") != null) {
                sym = firstData.getJSONObject("next_6_hours").getJSONObject("summary").optString("symbol_code", "");
            }

            int code = WidgetPrefs.metNoSymbolToWmo(sym);
            int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            int isDay = sym.contains("_night") ? 0 : (sym.contains("_day") ? 1 : (hour >= 6 && hour < 18 ? 1 : 0));

            TreeMap<String, float[]> dayStats = new TreeMap<>();
            String rainSoon = code >= 51 ? "当前有降水天气，外出注意防雨" : "";
            for (int i = 0; i < ts.length(); i++) {
                JSONObject item = ts.getJSONObject(i);
                String dateKey = item.optString("time", "").length() >= 10 ? item.getString("time").substring(0, 10) : "";
                if (dateKey.isEmpty()) continue;
                JSONObject itemData = item.getJSONObject("data");
                float t = (float) itemData.getJSONObject("instant").getJSONObject("details").optDouble("air_temperature", tempC);
                JSONObject n1 = itemData.optJSONObject("next_1_hours");
                String s1 = n1 != null && n1.optJSONObject("summary") != null ? n1.getJSONObject("summary").optString("symbol_code", "") : "";
                int wmo = s1.isEmpty() ? code : WidgetPrefs.metNoSymbolToWmo(s1);
                if (i < 3 && rainSoon.isEmpty() && wmo >= 51) {
                    rainSoon = "未来 3 小时预计有降水，记得携带雨具";
                }
                float[] agg = dayStats.get(dateKey);
                if (agg == null) {
                    dayStats.put(dateKey, new float[]{t, t, wmo});
                } else {
                    if (t < agg[0]) agg[0] = t;
                    if (t > agg[1]) agg[1] = t;
                    if (wmo > agg[2]) agg[2] = wmo;
                }
            }

            float maxC = tempC;
            float minC = tempC;
            JSONArray summaryArr = new JSONArray();
            int dayIdx = 0;
            for (Map.Entry<String, float[]> e : dayStats.entrySet()) {
                if (dayIdx >= 5) break;
                float[] agg = e.getValue();
                if (dayIdx == 0) {
                    minC = agg[0];
                    maxC = agg[1];
                }
                JSONObject obj = new JSONObject();
                obj.put("dayLabel", WidgetPrefs.formatDayLabelFromDate(e.getKey(), dayIdx));
                obj.put("weatherCode", (int) agg[2]);
                obj.put("minC", Math.round(agg[0]));
                obj.put("maxC", Math.round(agg[1]));
                summaryArr.put(obj);
                dayIdx++;
            }

            prefs.saveWeather(tempC, maxC, minC, code, isDay, windKmh);
            prefs.saveExtendedWeather(-1, "", summaryArr.toString(), "", "", rainSoon);
            return new FetchResult(true, "", "", rainSoon);
        } catch (Exception ignored) {
            return new FetchResult(false, "", "", "");
        }
    }

    private static FetchResult fetchQWeather(WidgetPrefs prefs) {
        String host = prefs.getQweatherHost()
                .replace("https://", "")
                .replace("http://", "")
                .replaceAll("/+$", "");
        String key = prefs.getQweatherKey();
        if (host.isEmpty() || key.isEmpty()) return new FetchResult(false, "", "", "");

        try {
            String loc = String.format(Locale.US, "%.2f,%.2f", prefs.getLon(), prefs.getLat());
            Map<String, String> headers = new HashMap<>();
            headers.put("X-QW-Api-Key", key);

            String nowBody = httpGetString("https://" + host + "/v7/weather/now?location=" + loc + "&lang=zh", headers);
            if (nowBody == null) return new FetchResult(false, "", "", "");
            JSONObject nowJson = new JSONObject(nowBody);
            if (!"200".equals(nowJson.optString("code"))) return new FetchResult(false, "", "", "");
            JSONObject now = nowJson.getJSONObject("now");
            float tempC = Float.parseFloat(now.getString("temp"));
            int code = WidgetPrefs.qweatherIconToWmo(now.optString("icon", "101"));
            float windKmh = Float.parseFloat(now.optString("windSpeed", "8"));
            int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            int isDay = (hour >= 6 && hour < 18) ? 1 : 0;

            float maxC = tempC;
            float minC = tempC;
            JSONArray summaryArr = new JSONArray();
            String d7Body = httpGetString("https://" + host + "/v7/weather/7d?location=" + loc + "&lang=zh", headers);
            if (d7Body != null) {
                JSONObject d7Json = new JSONObject(d7Body);
                if ("200".equals(d7Json.optString("code"))) {
                    JSONArray daily = d7Json.optJSONArray("daily");
                    if (daily != null) {
                        for (int i = 0; i < Math.min(5, daily.length()); i++) {
                            JSONObject d = daily.getJSONObject(i);
                            float dMax = Float.parseFloat(d.optString("tempMax", String.valueOf(tempC)));
                            float dMin = Float.parseFloat(d.optString("tempMin", String.valueOf(tempC)));
                            int dCode = WidgetPrefs.qweatherIconToWmo(d.optString("iconDay", "101"));
                            if (i == 0) {
                                maxC = dMax;
                                minC = dMin;
                            }
                            JSONObject obj = new JSONObject();
                            obj.put("dayLabel", WidgetPrefs.formatDayLabelFromDate(d.optString("fxDate", ""), i));
                            obj.put("weatherCode", dCode);
                            obj.put("minC", Math.round(dMin));
                            obj.put("maxC", Math.round(dMax));
                            summaryArr.put(obj);
                        }
                    }
                }
            }

            int aqi = -1;
            String aqiName = "";
            try {
                String airBody = httpGetString("https://" + host + "/v7/air/now?location=" + loc + "&lang=zh", headers);
                if (airBody != null) {
                    JSONObject airJson = new JSONObject(airBody);
                    if ("200".equals(airJson.optString("code")) && airJson.optJSONObject("now") != null) {
                        aqi = Integer.parseInt(airJson.getJSONObject("now").optString("aqi", "-1"));
                        aqiName = airJson.getJSONObject("now").optString("category", "");
                    }
                }
            } catch (Exception ignored) {}

            String alertTitle = "";
            String alertLevel = "";
            try {
                String warnBody = httpGetString("https://" + host + "/v7/warning/now?location=" + loc + "&lang=zh", headers);
                if (warnBody != null) {
                    JSONObject warnJson = new JSONObject(warnBody);
                    JSONArray arr = warnJson.optJSONArray("warning");
                    if (arr != null && arr.length() > 0) {
                        JSONObject w0 = arr.getJSONObject(0);
                        alertTitle = w0.optString("title", "气象灾害预警");
                        alertLevel = w0.optString("level", "yellow");
                    }
                }
            } catch (Exception ignored) {}

            String rainSoon = code >= 51 ? "当前正在降水，出门请注意防雨" : "";
            prefs.saveWeather(tempC, maxC, minC, code, isDay, windKmh);
            prefs.saveExtendedWeather(aqi, aqiName, summaryArr.toString(), alertTitle, alertLevel, rainSoon);
            return new FetchResult(true, alertTitle, alertLevel, rainSoon);
        } catch (Exception ignored) {
            return new FetchResult(false, "", "", "");
        }
    }

    private static FetchResult fetchOpenMeteo(WidgetPrefs prefs) {
        try {
            String urlStr = String.format(
                    Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code,is_day,wind_speed_10m&daily=weather_code,temperature_2m_max,temperature_2m_min&forecast_days=5&timezone=auto",
                    prefs.getLat(),
                    prefs.getLon()
            );
            String body = httpGetString(urlStr, null);
            if (body == null) return new FetchResult(false, "", "", "");

            JSONObject json = new JSONObject(body);
            JSONObject current = json.getJSONObject("current");
            float tempC = (float) current.getDouble("temperature_2m");
            int weatherCode = current.getInt("weather_code");
            int isDay = current.optInt("is_day", 1);
            float windKmh = (float) current.optDouble("wind_speed_10m", 0.0);

            float maxC = tempC;
            float minC = tempC;
            JSONArray summaryArr = new JSONArray();
            JSONObject daily = json.optJSONObject("daily");
            if (daily != null) {
                JSONArray timeArr = daily.optJSONArray("time");
                JSONArray codeArr = daily.optJSONArray("weather_code");
                JSONArray maxArr = daily.optJSONArray("temperature_2m_max");
                JSONArray minArr = daily.optJSONArray("temperature_2m_min");
                int len = timeArr != null ? Math.min(5, timeArr.length()) : 0;
                for (int i = 0; i < len; i++) {
                    float dMax = maxArr != null ? (float) maxArr.optDouble(i, tempC) : tempC;
                    float dMin = minArr != null ? (float) minArr.optDouble(i, tempC) : tempC;
                    int dCode = codeArr != null ? codeArr.optInt(i, weatherCode) : weatherCode;
                    if (i == 0) {
                        maxC = dMax;
                        minC = dMin;
                    }
                    JSONObject obj = new JSONObject();
                    obj.put("dayLabel", WidgetPrefs.formatDayLabelFromDate(timeArr.optString(i, ""), i));
                    obj.put("weatherCode", dCode);
                    obj.put("minC", Math.round(dMin));
                    obj.put("maxC", Math.round(dMax));
                    summaryArr.put(obj);
                }
            }

            String rainSoon = weatherCode >= 51 ? "当前正在降水，出门请备伞" : "";
            prefs.saveWeather(tempC, maxC, minC, weatherCode, isDay, windKmh);
            prefs.saveExtendedWeather(-1, "", summaryArr.toString(), "", "", rainSoon);
            return new FetchResult(true, "", "", rainSoon);
        } catch (Exception ignored) {
            return new FetchResult(false, "", "", "");
        }
    }
}
