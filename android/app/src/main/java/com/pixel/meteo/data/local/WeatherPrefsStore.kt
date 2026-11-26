package com.pixel.meteo.data.local

import android.content.Context
import android.content.SharedPreferences
import com.pixel.meteo.R
import com.pixel.meteo.core.format.WeatherFormatter
import com.pixel.meteo.data.city.BuiltinCities
import com.pixel.meteo.domain.calc.WeatherUtils
import com.pixel.meteo.domain.model.CachedWeatherEntry
import com.pixel.meteo.domain.model.DataSource
import com.pixel.meteo.domain.model.SavedCity
import com.pixel.meteo.domain.model.UserSettings
import com.pixel.meteo.domain.model.WeatherSnapshot
import com.pixel.meteo.domain.model.WidgetDailySummary
import com.pixel.meteo.domain.model.WidgetTheme
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale
import kotlin.math.abs

class WeatherPrefsStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    // -------------------------------------------------------------------------
    // UserSettings（兼容旧版字段 + 完整 JSON 持久化）
    // -------------------------------------------------------------------------
    fun loadSettings(): UserSettings {
        val raw = prefs.getString(KEY_SETTINGS_JSON, null)
        if (!raw.isNullOrBlank()) {
            try {
                return json.decodeFromString<UserSettings>(raw)
            } catch (_: Exception) {
                // fallback to legacy scalar keys
            }
        }
        return UserSettings(
            homeDefaultCity = BuiltinCities.DEFAULT_HOME_CITY.copy(
                name = getCityName(),
                lat = getLat().toDouble(),
                lon = getLon().toDouble()
            ),
            mapDefaultCity = BuiltinCities.DEFAULT_MAP_CITY.copy(
                name = getCityName(),
                lat = getLat().toDouble(),
                lon = getLon().toDouble()
            ),
            tempUnit = com.pixel.meteo.domain.model.TempUnit.fromCode(getTempUnit()),
            windUnit = com.pixel.meteo.domain.model.WindUnit.fromCode(getWindUnit()),
            timeFormat = com.pixel.meteo.domain.model.TimeFormat.fromCode(getTimeFormat()),
            dataSource = DataSource.fromCode(getDataSource()),
            qweatherHost = getQweatherHost(),
            qweatherKey = getQweatherKey(),
            widgetTheme = WidgetTheme.fromCode(getWidgetTheme()),
            notifOngoing = isNotifOngoing(),
            notifAlerts = isNotifAlerts(),
            notifRain = isNotifRain(),
            notifBriefing = isNotifBriefing()
        )
    }

    fun saveSettings(settings: UserSettings) {
        val encoded = json.encodeToString(settings)
        val home = settings.homeDefaultCity
        val chinaMatch = BuiltinCities.findBuiltinChinaCity(home.lat, home.lon, home.name)
        prefs.edit()
            .putString(KEY_SETTINGS_JSON, encoded)
            .putString(KEY_CITY_NAME, home.name.trim().ifEmpty { "北京市" })
            .putFloat(KEY_LAT, home.lat.toFloat())
            .putFloat(KEY_LON, home.lon.toFloat())
            .putString(KEY_TEMP_UNIT, settings.tempUnit.code)
            .putString(KEY_WIND_UNIT, settings.windUnit.code)
            .putString(KEY_TIME_FORMAT, settings.timeFormat.code)
            .putString(KEY_WIDGET_THEME, settings.widgetTheme.code)
            .putString(KEY_DATA_SOURCE, settings.dataSource.code)
            .putString(KEY_QWEATHER_HOST, settings.qweatherHost.trim())
            .putString(KEY_QWEATHER_KEY, settings.qweatherKey.trim())
            .putBoolean(KEY_NOTIF_ONGOING, settings.notifOngoing)
            .putBoolean(KEY_NOTIF_ALERTS, settings.notifAlerts)
            .putBoolean(KEY_NOTIF_RAIN, settings.notifRain)
            .putBoolean(KEY_NOTIF_BRIEFING, settings.notifBriefing)
            .apply {
                val geo = home.geo
                if (geo != null && (geo.province.isNotEmpty() || geo.city.isNotEmpty())) {
                    putString(KEY_QQ_PROVINCE, geo.province.ifEmpty { geo.city })
                    putString(KEY_QQ_CITY, geo.city.ifEmpty { geo.province })
                    putString(KEY_QQ_COUNTY, geo.district)
                } else if (chinaMatch != null) {
                    putString(KEY_QQ_PROVINCE, chinaMatch.province)
                    putString(KEY_QQ_CITY, chinaMatch.city)
                    putString(KEY_QQ_COUNTY, "")
                }
            }
            .apply()
    }

    // -------------------------------------------------------------------------
    // SavedCities（多城市收藏夹）
    // -------------------------------------------------------------------------
    fun loadSavedCities(homeDefaultCity: com.pixel.meteo.domain.model.CityLocation = loadSettings().homeDefaultCity): List<SavedCity> {
        val fallback = listOf(
            SavedCity(
                id = makeCityId(homeDefaultCity.lat, homeDefaultCity.lon),
                name = homeDefaultCity.name,
                lat = homeDefaultCity.lat,
                lon = homeDefaultCity.lon,
                isGps = false,
                geo = homeDefaultCity.geo
            ),
            SavedCity(
                id = makeCityId(31.2304, 121.4737),
                name = "上海市",
                lat = 31.2304,
                lon = 121.4737,
                isGps = false
            ),
            SavedCity(
                id = makeCityId(23.1291, 113.2644),
                name = "广州",
                lat = 23.1291,
                lon = 113.2644,
                isGps = false
            )
        )
        val raw = prefs.getString(KEY_SAVED_CITIES_JSON, null)
        if (raw.isNullOrBlank()) return dedupeCities(fallback)
        return try {
            val decoded = json.decodeFromString<List<SavedCity>>(raw)
            if (decoded.isEmpty()) dedupeCities(fallback) else dedupeCities(decoded)
        } catch (_: Exception) {
            dedupeCities(fallback)
        }
    }

    fun saveSavedCities(list: List<SavedCity>) {
        val deduped = dedupeCities(list)
        prefs.edit().putString(KEY_SAVED_CITIES_JSON, json.encodeToString(deduped)).apply()
    }

    private fun dedupeCities(list: List<SavedCity>): List<SavedCity> {
        val out = mutableListOf<SavedCity>()
        for (item in list) {
            val exists = out.any { x ->
                (item.isGps && x.isGps) ||
                    (!item.isGps && !x.isGps && abs(x.lat - item.lat) < 0.12 && abs(x.lon - item.lon) < 0.12)
            }
            if (!exists) out += item
        }
        return out
    }

    fun findCityIndex(list: List<SavedCity>, lat: Double, lon: Double, preferredName: String = ""): Int {
        val exact = list.indexOfFirst { abs(it.lat - lat) < 0.005 && abs(it.lon - lon) < 0.005 }
        if (exact >= 0) return exact
        if (preferredName.isNotBlank()) {
            val byName = list.indexOfFirst {
                it.name == preferredName && abs(it.lat - lat) < 0.12 && abs(it.lon - lon) < 0.12
            }
            if (byName >= 0) return byName
        }
        return list.indexOfFirst { abs(it.lat - lat) < 0.12 && abs(it.lon - lon) < 0.12 }
    }

    fun makeCityId(lat: Double, lon: Double): String =
        String.format(Locale.US, "%.2f,%.2f", lat, lon)

    // -------------------------------------------------------------------------
    // 气象快照缓存（最多 12 城市，离线秒开）
    // -------------------------------------------------------------------------
    private fun readCacheStore(): MutableMap<String, CachedWeatherEntry> {
        val raw = prefs.getString(KEY_WEATHER_CACHE_JSON, null) ?: return mutableMapOf()
        return try {
            json.decodeFromString<Map<String, CachedWeatherEntry>>(raw).toMutableMap()
        } catch (_: Exception) {
            mutableMapOf()
        }
    }

    private fun writeCacheStore(store: Map<String, CachedWeatherEntry>) {
        val trimmed = store.entries
            .sortedByDescending { it.value.savedAtMs }
            .take(MAX_CACHED_CITIES)
            .associate { it.key to it.value }
        prefs.edit().putString(KEY_WEATHER_CACHE_JSON, json.encodeToString(trimmed)).apply()
    }

    fun makeCacheKey(lat: Double, lon: Double, dataSource: DataSource): String =
        String.format(Locale.US, "%s:%.2f,%.2f", dataSource.code, lat, lon)

    fun getCachedWeather(lat: Double, lon: Double, dataSource: DataSource): CachedWeatherEntry? {
        val store = readCacheStore()
        val exactKey = makeCacheKey(lat, lon, dataSource)
        store[exactKey]?.let { return it }
        for ((_, value) in store) {
            if (value.dataSource == dataSource &&
                abs(value.lat - lat) < 0.03 &&
                abs(value.lon - lon) < 0.03
            ) {
                return value
            }
        }
        return null
    }

    fun getAnyCachedSummary(lat: Double, lon: Double): CachedWeatherEntry? {
        val store = readCacheStore()
        var best: CachedWeatherEntry? = null
        for (value in store.values) {
            if (abs(value.lat - lat) < 0.18 && abs(value.lon - lon) < 0.18) {
                if (best == null || value.savedAtMs > best.savedAtMs) {
                    best = value
                }
            }
        }
        return best
    }

    fun setCachedWeather(
        lat: Double,
        lon: Double,
        dataSource: DataSource,
        snapshot: WeatherSnapshot,
        resolvedName: String = ""
    ) {
        val store = readCacheStore()
        val key = makeCacheKey(lat, lon, dataSource)
        store[key] = CachedWeatherEntry(
            lat = lat,
            lon = lon,
            dataSource = dataSource,
            resolvedName = resolvedName,
            savedAtMs = System.currentTimeMillis(),
            snapshot = snapshot
        )
        writeCacheStore(store)
    }

    // -------------------------------------------------------------------------
    // 小组件与通知共享实况快照读写（兼容原有 WidgetPrefs.java keys）
    // -------------------------------------------------------------------------
    fun saveWeatherForWidget(snapshot: WeatherSnapshot) {
        val cur = snapshot.current
        val today = snapshot.daily.firstOrNull()
        val maxC = (today?.tempMax ?: cur.temperature2m).toFloat()
        val minC = (today?.tempMin ?: cur.temperature2m).toFloat()
        val aqi = snapshot.extras.aqi ?: -1
        val aqiName = snapshot.extras.aqiName.ifEmpty {
            if (aqi >= 0) WeatherUtils.getAqiMeta(aqi).label else ""
        }
        val dailySummaries = snapshot.daily.take(5).mapIndexed { index, item ->
            WidgetDailySummary(
                dayLabel = WeatherUtils.formatDayLabel(item.date, index),
                weatherCode = item.weatherCode,
                minC = item.tempMin.toFloat(),
                maxC = item.tempMax.toFloat()
            )
        }
        val dailySummaryJson = json.encodeToString(dailySummaries)
        val firstAlert = snapshot.extras.alerts.firstOrNull()
        val rainSoonText = if (snapshot.extras.minutely?.hasRain == true) {
            snapshot.extras.minutely.summary
        } else {
            ""
        }

        prefs.edit()
            .putBoolean(KEY_HAS_WEATHER, true)
            .putFloat(KEY_TEMP_C, cur.temperature2m.toFloat())
            .putFloat(KEY_TEMP_MAX_C, maxC)
            .putFloat(KEY_TEMP_MIN_C, minC)
            .putInt(KEY_WEATHER_CODE, cur.weatherCode)
            .putInt(KEY_IS_DAY, cur.isDay)
            .putFloat(KEY_WIND_KMH, cur.windSpeed10m.toFloat())
            .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
            .putInt(KEY_AQI, aqi)
            .putString(KEY_AQI_NAME, aqiName)
            .putString(KEY_DAILY_SUMMARY_JSON, dailySummaryJson)
            .putString(KEY_ALERT_TITLE, firstAlert?.title.orEmpty())
            .putString(KEY_ALERT_LEVEL, firstAlert?.level?.code.orEmpty())
            .putString(KEY_RAIN_SOON_TEXT, rainSoonText)
            .apply()
    }

    fun getWidgetDailySummaries(): List<WidgetDailySummary> {
        val raw = prefs.getString(KEY_DAILY_SUMMARY_JSON, "[]").orEmpty()
        return try {
            json.decodeFromString<List<WidgetDailySummary>>(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getCityName(): String = prefs.getString(KEY_CITY_NAME, "北京市") ?: "北京市"
    fun getLat(): Float = prefs.getFloat(KEY_LAT, 39.9042f)
    fun getLon(): Float = prefs.getFloat(KEY_LON, 116.4074f)
    fun getTempUnit(): String = prefs.getString(KEY_TEMP_UNIT, "C") ?: "C"
    fun getWindUnit(): String = prefs.getString(KEY_WIND_UNIT, "kmh") ?: "kmh"
    fun getTimeFormat(): String = prefs.getString(KEY_TIME_FORMAT, "24h") ?: "24h"
    fun getWidgetTheme(): String = normalizeWidgetTheme(prefs.getString(KEY_WIDGET_THEME, "classic"))
    fun getDataSource(): String = DataSource.fromCode(prefs.getString(KEY_DATA_SOURCE, "qq")).code
    fun getQweatherHost(): String = prefs.getString(KEY_QWEATHER_HOST, "") ?: ""
    fun getQweatherKey(): String = prefs.getString(KEY_QWEATHER_KEY, "") ?: ""
    fun getQqProvince(): String = prefs.getString(KEY_QQ_PROVINCE, "北京市") ?: "北京市"
    fun getQqCity(): String = prefs.getString(KEY_QQ_CITY, "北京市") ?: "北京市"
    fun getQqCounty(): String = prefs.getString(KEY_QQ_COUNTY, "") ?: ""

    fun hasWeather(): Boolean = prefs.getBoolean(KEY_HAS_WEATHER, false)
    fun getTempC(): Float = prefs.getFloat(KEY_TEMP_C, 0f)
    fun getTempMaxC(): Float = prefs.getFloat(KEY_TEMP_MAX_C, 0f)
    fun getTempMinC(): Float = prefs.getFloat(KEY_TEMP_MIN_C, 0f)
    fun getWeatherCode(): Int = prefs.getInt(KEY_WEATHER_CODE, 0)
    fun getIsDay(): Int = prefs.getInt(KEY_IS_DAY, 1)
    fun getWindKmh(): Float = prefs.getFloat(KEY_WIND_KMH, 0f)
    fun getAqi(): Int = prefs.getInt(KEY_AQI, -1)
    fun getAqiName(): String = prefs.getString(KEY_AQI_NAME, "") ?: ""
    fun getAlertTitle(): String = prefs.getString(KEY_ALERT_TITLE, "") ?: ""
    fun getAlertLevel(): String = prefs.getString(KEY_ALERT_LEVEL, "") ?: ""
    fun getRainSoonText(): String = prefs.getString(KEY_RAIN_SOON_TEXT, "") ?: ""

    fun isNotifOngoing(): Boolean = prefs.getBoolean(KEY_NOTIF_ONGOING, false)
    fun isNotifAlerts(): Boolean = prefs.getBoolean(KEY_NOTIF_ALERTS, true)
    fun isNotifRain(): Boolean = prefs.getBoolean(KEY_NOTIF_RAIN, false)
    fun isNotifBriefing(): Boolean = prefs.getBoolean(KEY_NOTIF_BRIEFING, false)
    fun hasAnyNotificationEnabled(): Boolean =
        isNotifOngoing() || isNotifAlerts() || isNotifRain() || isNotifBriefing()

    fun getLastAlertSig(): String = prefs.getString(KEY_LAST_ALERT_SIG, "") ?: ""
    fun setLastAlertSig(sig: String) {
        prefs.edit().putString(KEY_LAST_ALERT_SIG, sig).apply()
    }

    fun getLastRainNotifyAt(): Long = prefs.getLong(KEY_LAST_RAIN_NOTIFY_AT, 0L)
    fun setLastRainNotifyAt(ts: Long) {
        prefs.edit().putLong(KEY_LAST_RAIN_NOTIFY_AT, ts).apply()
    }

    fun getLastMorningDate(): String = prefs.getString(KEY_LAST_MORNING_DATE, "") ?: ""
    fun setLastMorningDate(dateStr: String) {
        prefs.edit().putString(KEY_LAST_MORNING_DATE, dateStr).apply()
    }

    fun getLastEveningDate(): String = prefs.getString(KEY_LAST_EVENING_DATE, "") ?: ""
    fun setLastEveningDate(dateStr: String) {
        prefs.edit().putString(KEY_LAST_EVENING_DATE, dateStr).apply()
    }

    companion object {
        private const val PREFS_NAME = "pixel_meteo_widget_prefs"
        private const val MAX_CACHED_CITIES = 12

        private const val KEY_SETTINGS_JSON = "app_settings_json_v1"
        private const val KEY_SAVED_CITIES_JSON = "saved_cities_json_v1"
        private const val KEY_WEATHER_CACHE_JSON = "weather_cache_json_v2"

        private const val KEY_CITY_NAME = "city_name"
        private const val KEY_LAT = "lat"
        private const val KEY_LON = "lon"
        private const val KEY_TEMP_UNIT = "temp_unit"
        private const val KEY_WIND_UNIT = "wind_unit"
        private const val KEY_TIME_FORMAT = "time_format"
        private const val KEY_WIDGET_THEME = "widget_theme"

        private const val KEY_DATA_SOURCE = "data_source"
        private const val KEY_QWEATHER_HOST = "qweather_host"
        private const val KEY_QWEATHER_KEY = "qweather_key"
        private const val KEY_QQ_PROVINCE = "qq_province"
        private const val KEY_QQ_CITY = "qq_city"
        private const val KEY_QQ_COUNTY = "qq_county"

        private const val KEY_HAS_WEATHER = "has_weather"
        private const val KEY_TEMP_C = "temp_c"
        private const val KEY_TEMP_MAX_C = "temp_max_c"
        private const val KEY_TEMP_MIN_C = "temp_min_c"
        private const val KEY_WEATHER_CODE = "weather_code"
        private const val KEY_IS_DAY = "is_day"
        private const val KEY_WIND_KMH = "wind_kmh"
        private const val KEY_AQI = "aqi"
        private const val KEY_AQI_NAME = "aqi_name"
        private const val KEY_DAILY_SUMMARY_JSON = "daily_summary_json"
        private const val KEY_ALERT_TITLE = "alert_title"
        private const val KEY_ALERT_LEVEL = "alert_level"
        private const val KEY_RAIN_SOON_TEXT = "rain_soon_text"
        private const val KEY_UPDATED_AT = "updated_at"

        private const val KEY_NOTIF_ONGOING = "notif_ongoing"
        private const val KEY_NOTIF_ALERTS = "notif_alerts"
        private const val KEY_NOTIF_RAIN = "notif_rain"
        private const val KEY_NOTIF_BRIEFING = "notif_briefing"
        private const val KEY_LAST_ALERT_SIG = "last_alert_sig"
        private const val KEY_LAST_RAIN_NOTIFY_AT = "last_rain_notify_at"
        private const val KEY_LAST_MORNING_DATE = "last_morning_date"
        private const val KEY_LAST_EVENING_DATE = "last_evening_date"

        fun normalizeWidgetTheme(theme: String?): String = when (theme) {
            "translucent", "clear", "gameboy" -> theme
            else -> "classic"
        }

        fun getWidgetBgRes(theme: String?): Int = when (theme) {
            "translucent" -> R.drawable.widget_pixel_bg_glass
            "clear" -> R.drawable.widget_pixel_bg_clear
            "gameboy" -> R.drawable.widget_pixel_bg_gameboy
            else -> R.drawable.widget_pixel_bg
        }

        fun getWeatherIconRes(code: Int, isDay: Int): Int = when {
            code == 0 -> if (isDay != 0) R.drawable.ic_pixel_clear_day else R.drawable.ic_pixel_clear_night
            code == 1 || code == 2 -> if (isDay != 0) R.drawable.ic_pixel_partly_cloudy else R.drawable.ic_pixel_partly_cloudy_night
            code == 3 -> R.drawable.ic_pixel_cloudy
            code == 45 || code == 48 -> R.drawable.ic_pixel_fog
            code in 51..57 -> R.drawable.ic_pixel_drizzle
            code in 61..67 || code in 80..82 -> R.drawable.ic_pixel_rain
            code in 71..77 || code == 85 || code == 86 -> R.drawable.ic_pixel_snow
            code in 95..99 -> R.drawable.ic_pixel_thunderstorm
            else -> R.drawable.ic_pixel_cloudy
        }

        fun formatWidgetTemp(tempC: Float, tempUnit: String, withUnit: Boolean): String {
            val unit = com.pixel.meteo.domain.model.TempUnit.fromCode(tempUnit)
            return WeatherFormatter.formatTemp(tempC.toDouble(), unit, 0, withUnit)
        }

        fun formatWidgetWind(kmh: Float, windUnit: String): String {
            val unit = com.pixel.meteo.domain.model.WindUnit.fromCode(windUnit)
            return WeatherFormatter.formatWindSpeed(kmh.toDouble(), unit).replace(" ", "")
        }
    }
}
