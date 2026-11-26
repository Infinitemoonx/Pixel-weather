package com.pixel.meteo.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class TempUnit(val code: String) {
    @SerialName("C") C("C"),
    @SerialName("F") F("F");

    companion object {
        fun fromCode(code: String?): TempUnit =
            if (code == "F") F else C
    }
}

@Serializable
enum class WindUnit(val code: String) {
    @SerialName("kmh") KMH("kmh"),
    @SerialName("ms") MS("ms"),
    @SerialName("mph") MPH("mph"),
    @SerialName("kn") KN("kn"),
    @SerialName("bft") BFT("bft");

    companion object {
        fun fromCode(code: String?): WindUnit =
            entries.firstOrNull { it.code == code } ?: KMH
    }
}

@Serializable
enum class TimeFormat(val code: String) {
    @SerialName("24h") H24("24h"),
    @SerialName("12h") H12("12h");

    companion object {
        fun fromCode(code: String?): TimeFormat =
            if (code == "12h") H12 else H24
    }
}

@Serializable
enum class DataSource(val code: String, val label: String) {
    @SerialName("qq") QQ("qq", "腾讯天气"),
    @SerialName("metno") METNO("metno", "挪威气象"),
    @SerialName("qweather") QWEATHER("qweather", "和风天气"),
    @SerialName("openmeteo") OPENMETEO("openmeteo", "Open-Meteo");

    companion object {
        fun fromCode(code: String?): DataSource =
            entries.firstOrNull { it.code == code } ?: QQ
    }
}

@Serializable
enum class MapTileSource(val code: String) {
    @SerialName("amap") AMAP("amap"),
    @SerialName("esri") ESRI("esri"),
    @SerialName("osm") OSM("osm");

    companion object {
        fun fromCode(code: String?): MapTileSource =
            entries.firstOrNull { it.code == code } ?: AMAP
    }
}

@Serializable
enum class FpsMode(val code: String, val intervalMs: Long) {
    @SerialName("60") FPS60("60", 16L),
    @SerialName("30") FPS30("30", 33L),
    @SerialName("15") FPS15("15", 66L),
    @SerialName("static") STATIC("static", 0L);

    companion object {
        fun fromCode(code: String?): FpsMode =
            entries.firstOrNull { it.code == code } ?: FPS30
    }
}

@Serializable
enum class WidgetTheme(val code: String) {
    @SerialName("classic") CLASSIC("classic"),
    @SerialName("translucent") TRANSLUCENT("translucent"),
    @SerialName("clear") CLEAR("clear"),
    @SerialName("gameboy") GAMEBOY("gameboy");

    companion object {
        fun fromCode(code: String?): WidgetTheme =
            entries.firstOrNull { it.code == code } ?: CLASSIC
    }
}

@Serializable
enum class LightPhase(val code: String) {
    @SerialName("day") DAY("day"),
    @SerialName("dawn") DAWN("dawn"),
    @SerialName("dusk") DUSK("dusk"),
    @SerialName("night") NIGHT("night")
}

@Serializable
enum class PrecipKind(val code: String) {
    @SerialName("none") NONE("none"),
    @SerialName("drizzle") DRIZZLE("drizzle"),
    @SerialName("rain") RAIN("rain"),
    @SerialName("snow") SNOW("snow"),
    @SerialName("thunder") THUNDER("thunder")
}

@Serializable
enum class AlertLevel(val code: String) {
    @SerialName("red") RED("red"),
    @SerialName("orange") ORANGE("orange"),
    @SerialName("yellow") YELLOW("yellow"),
    @SerialName("blue") BLUE("blue");

    companion object {
        fun fromRaw(rawLevel: String?): AlertLevel {
            val s = rawLevel.orEmpty().lowercase()
            return when {
                "红" in s || "red" in s -> RED
                "橙" in s || "orange" in s -> ORANGE
                "蓝" in s || "blue" in s -> BLUE
                else -> YELLOW
            }
        }
    }
}

enum class BuffKind {
    BUFF, NEUTRAL, WARN, DEBUFF
}

@Serializable
data class GeoInfo(
    val province: String = "",
    val city: String = "",
    val district: String = "",
    val street: String = ""
)

@Serializable
data class CityLocation(
    val name: String = "北京市",
    val lat: Double = 39.9042,
    val lon: Double = 116.4074,
    val zoom: Int? = null,
    val geo: GeoInfo? = null
)

@Serializable
data class SavedCity(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val isGps: Boolean = false,
    val geo: GeoInfo? = null
)

@Serializable
enum class HomeModuleId(val code: String) {
    @SerialName("rpg_buffs") RPG_BUFFS("rpg_buffs"),
    @SerialName("hourly") HOURLY("hourly"),
    @SerialName("daily") DAILY("daily"),
    @SerialName("astro") ASTRO("astro"),
    @SerialName("metrics") METRICS("metrics");

    companion object {
        val DEFAULT_ORDER: List<HomeModuleId> = listOf(RPG_BUFFS, HOURLY, DAILY, ASTRO, METRICS)

        fun normalizeOrder(order: List<HomeModuleId>): List<HomeModuleId> {
            val result = ArrayList<HomeModuleId>(DEFAULT_ORDER.size)
            for (item in order) {
                if (item !in result) result += item
            }
            for (item in DEFAULT_ORDER) {
                if (item !in result) result += item
            }
            return result
        }

        fun moveItem(order: List<HomeModuleId>, fromIndex: Int, toIndex: Int): List<HomeModuleId> {
            if (fromIndex == toIndex || fromIndex !in order.indices || toIndex !in order.indices) {
                return order
            }
            val copy = order.toMutableList()
            val item = copy.removeAt(fromIndex)
            copy.add(toIndex, item)
            return copy
        }
    }
}

@Serializable
data class UserSettings(
    val homeDefaultCity: CityLocation = CityLocation("北京市", 39.9042, 116.4074),
    val mapDefaultCity: CityLocation = CityLocation("北京市", 39.9042, 116.4074, zoom = 5),
    val tempUnit: TempUnit = TempUnit.C,
    val windUnit: WindUnit = WindUnit.KMH,
    val timeFormat: TimeFormat = TimeFormat.H24,
    val dataSource: DataSource = DataSource.QQ,
    val mapTileSource: MapTileSource = MapTileSource.AMAP,
    val qweatherHost: String = "",
    val qweatherKey: String = "",
    val autoGps: Boolean = false,
    val fpsMode: FpsMode = FpsMode.FPS30,
    val hapticsEnabled: Boolean = true,
    val sfxEnabled: Boolean = false,
    val widgetTheme: WidgetTheme = WidgetTheme.CLASSIC,
    val notifOngoing: Boolean = false,
    val notifAlerts: Boolean = true,
    val notifRain: Boolean = false,
    val notifBriefing: Boolean = false,
    val homeModuleOrder: List<HomeModuleId> = HomeModuleId.DEFAULT_ORDER
)

@Serializable
data class CurrentWeather(
    val time: String,
    val temperature2m: Double,
    val relativeHumidity2m: Double,
    val apparentTemperature: Double,
    val isDay: Int,
    val precipitation: Double,
    val rain: Double,
    val showers: Double = 0.0,
    val snowfall: Double = 0.0,
    val weatherCode: Int,
    val windSpeed10m: Double,
    val windDirection10m: Double
)

@Serializable
data class HourlySlice(
    val isLive: Boolean,
    val offset: Int,
    val time: String,
    val utcMs: Long,
    val sunriseStr: String,
    val sunsetStr: String,
    val solarAltDeg: Double,
    val lightPhase: LightPhase,
    val daylight: Double,
    val isOvercast: Boolean,
    val label: String,
    val temp: Double,
    val apparent: Double,
    val humidity: Double,
    val weatherCode: Int,
    val isDay: Int,
    val windSpeed: Double,
    val windDir: Double,
    val precip: Double,
    val rain: Double,
    val snowfall: Double,
    val precipProb: Double
)

@Serializable
data class DailyForecastItem(
    val date: String,
    val weatherCode: Int,
    val tempMax: Double,
    val tempMin: Double,
    val precipProbMax: Double,
    val windSpeedMax: Double,
    val sunrise: String,
    val sunset: String,
    val uvIndexMax: Double? = null,
    val precipSum: Double? = null
)

@Serializable
data class WeatherAlert(
    val title: String,
    val level: AlertLevel,
    val detail: String,
    val time: String = ""
)

@Serializable
data class MinutelyBin(
    val label: String,
    val precipMm: Double,
    val prob: Int
)

@Serializable
data class MinutelyForecast(
    val hasRain: Boolean,
    val summary: String,
    val bins: List<MinutelyBin>
)

@Serializable
data class LifeIndex(
    val name: String,
    val info: String,
    val detail: String = ""
)

@Serializable
data class WeatherExtras(
    val aqi: Int? = null,
    val pm25: Double? = null,
    val pm10: Double? = null,
    val aqiName: String = "",
    val uvIndex: Double? = null,
    val uvEstimated: Boolean = false,
    val pressure: Int? = null,
    val visibility: Double? = null,
    val dewPoint: Double? = null,
    val alerts: List<WeatherAlert> = emptyList(),
    val minutely: MinutelyForecast? = null,
    val lifeIndices: List<LifeIndex> = emptyList()
)

@Serializable
data class WeatherSnapshot(
    val sourceName: String,
    val utcOffsetSeconds: Int,
    val current: CurrentWeather,
    val hourlySlices: List<HourlySlice>,
    val daily: List<DailyForecastItem>,
    val extras: WeatherExtras
)

@Serializable
data class CachedWeatherEntry(
    val lat: Double,
    val lon: Double,
    val dataSource: DataSource,
    val resolvedName: String = "",
    val savedAtMs: Long,
    val snapshot: WeatherSnapshot
)

@Serializable
data class WidgetDailySummary(
    val dayLabel: String,
    val weatherCode: Int,
    val minC: Float,
    val maxC: Float
)

data class CitySearchResult(
    val name: String,
    val admin1: String = "",
    val country: String = "",
    val latitude: Double,
    val longitude: Double,
    val qqProvince: String = "",
    val qqCity: String = ""
)

data class ReverseGeocodeResult(
    val province: String = "",
    val city: String = "",
    val district: String = "",
    val street: String = "",
    val displayName: String = ""
) {
    fun toGeoInfo(): GeoInfo = GeoInfo(province, city, district, street)
}

data class WeatherMeta(
    val label: String,
    val icon: String,
    val precipKind: PrecipKind
)

data class LightPhaseMeta(
    val label: String,
    val colorInt: Int
)

data class AqiMeta(
    val tier: Int,
    val label: String,
    val colorInt: Int,
    val advice: String
)

data class UvMeta(
    val tier: Int,
    val label: String,
    val colorInt: Int,
    val advice: String
)

data class MoonPhaseInfo(
    val ageDays: Double,
    val illumination: Int,
    val fraction: Double,
    val name: String,
    val icon: String
)

data class RpgBuff(
    val id: String,
    val tag: String,
    val kind: BuffKind,
    val icon: String,
    val detail: String
)

data class SubsolarPoint(
    val declRad: Double,
    val sinDecl: Double,
    val cosDecl: Double,
    val subLonDeg: Double,
    val subLonRad: Double
)

data class SolarAltitudeInfo(
    val sinAlt: Double,
    val altDeg: Double,
    val isMorning: Boolean
)

data class SliceLighting(
    val solarAltDeg: Double,
    val lightPhase: LightPhase,
    val daylight: Double,
    val isOvercast: Boolean
)

data class SunriseSunset(
    val sunrise: String,
    val sunset: String
)

data class WindGrid(
    val cols: Int,
    val rows: Int,
    val latMin: Double,
    val latMax: Double,
    val lonMin: Double,
    val lonMax: Double,
    val uGrid: DoubleArray,
    val vGrid: DoubleArray
)

data class CityTempSummary(
    val name: String,
    val lat: Double,
    val lon: Double,
    val tempC: Double,
    val weatherCode: Int,
    val isDay: Int,
    val fetchedAtMs: Long
)

data class MapLayerState(
    val temp: Boolean = true,
    val wind: Boolean = true,
    val precip: Boolean = true,
    val light: Boolean = true
)

enum class MapLayerType {
    TEMP, WIND, PRECIP, LIGHT
}
