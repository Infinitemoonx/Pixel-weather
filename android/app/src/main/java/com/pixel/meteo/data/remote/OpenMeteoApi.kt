package com.pixel.meteo.data.remote

import com.pixel.meteo.data.city.BuiltinCities
import com.pixel.meteo.domain.calc.WeatherUtils
import com.pixel.meteo.domain.model.CityLocation
import com.pixel.meteo.domain.model.CityTempSummary
import com.pixel.meteo.domain.model.CurrentWeather
import com.pixel.meteo.domain.model.DailyForecastItem
import com.pixel.meteo.domain.model.MinutelyBin
import com.pixel.meteo.domain.model.MinutelyForecast
import com.pixel.meteo.domain.model.WeatherExtras
import com.pixel.meteo.domain.model.WeatherSnapshot
import com.pixel.meteo.domain.model.WindGrid
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonObject
import java.io.IOException
import java.util.Locale
import kotlin.math.roundToInt

class OpenMeteoApi(private val httpClient: HttpClient) {

    suspend fun fetchNormalized(lat: Double, lon: Double): WeatherSnapshot = coroutineScope {
        val currentVars = listOf(
            "temperature_2m", "relative_humidity_2m", "apparent_temperature", "is_day",
            "precipitation", "rain", "showers", "snowfall", "weather_code",
            "wind_speed_10m", "wind_direction_10m", "surface_pressure", "visibility",
            "uv_index", "dew_point_2m"
        ).joinToString(",")
        val hourlyVars = listOf(
            "temperature_2m", "relative_humidity_2m", "apparent_temperature",
            "precipitation_probability", "precipitation", "rain", "snowfall",
            "weather_code", "wind_speed_10m", "wind_direction_10m", "is_day", "uv_index"
        ).joinToString(",")
        val dailyVars = listOf(
            "weather_code", "temperature_2m_max", "temperature_2m_min",
            "precipitation_probability_max", "wind_speed_10m_max",
            "sunrise", "sunset", "uv_index_max", "precipitation_sum"
        ).joinToString(",")

        val wxUrl = String.format(
            Locale.US,
            "%s?latitude=%.4f&longitude=%.4f&current=%s&hourly=%s&daily=%s&minutely_15=precipitation&forecast_minutely_15=8&forecast_days=7&timezone=auto",
            BuiltinCities.FORECAST_API,
            lat,
            lon,
            currentVars,
            hourlyVars,
            dailyVars
        )
        val aqiUrl = String.format(
            Locale.US,
            "%s?latitude=%.4f&longitude=%.4f&current=us_aqi,pm2_5,pm10",
            BuiltinCities.AIR_QUALITY_API,
            lat,
            lon
        )

        val wxDeferred = async { httpClient.getJsonObject(wxUrl) }
        val aqiDeferred = async { runCatching { httpClient.getJsonObject(aqiUrl, timeoutMs = 5000L) }.getOrNull() }

        val data = wxDeferred.await()
        val curObj = data["current"].asObjOrNull() ?: throw IOException("Open-Meteo 返回为空")
        val aqiCur = aqiDeferred.await()?.get("current").asObjOrNull()

        val utcOffset = data["utc_offset_seconds"].intOrNull()
            ?: WeatherUtils.estimateUtcOffsetSeconds(lon, lat)

        val current = CurrentWeather(
            time = curObj["time"].strOrNull().orEmpty(),
            temperature2m = curObj["temperature_2m"].dblOrNull() ?: 0.0,
            relativeHumidity2m = curObj["relative_humidity_2m"].dblOrNull() ?: 50.0,
            apparentTemperature = curObj["apparent_temperature"].dblOrNull() ?: 0.0,
            isDay = curObj["is_day"].intOrNull() ?: 1,
            precipitation = curObj["precipitation"].dblOrNull() ?: 0.0,
            rain = curObj["rain"].dblOrNull() ?: 0.0,
            showers = curObj["showers"].dblOrNull() ?: 0.0,
            snowfall = curObj["snowfall"].dblOrNull() ?: 0.0,
            weatherCode = curObj["weather_code"].intOrNull() ?: 0,
            windSpeed10m = curObj["wind_speed_10m"].dblOrNull() ?: 0.0,
            windDirection10m = curObj["wind_direction_10m"].dblOrNull() ?: 0.0
        )

        val hObj = data["hourly"].asObjOrNull()
        val hourly = RawHourlyArrays(
            time = hObj.strList("time"),
            temp = hObj.dblList("temperature_2m"),
            humidity = hObj.dblList("relative_humidity_2m"),
            apparent = hObj.dblList("apparent_temperature"),
            precipProb = hObj.dblList("precipitation_probability"),
            precip = hObj.dblList("precipitation"),
            rain = hObj.dblList("rain"),
            snowfall = hObj.dblList("snowfall"),
            weatherCode = hObj.intList("weather_code"),
            windSpeed = hObj.dblList("wind_speed_10m"),
            windDir = hObj.dblList("wind_direction_10m"),
            isDay = hObj.intList("is_day")
        )

        val dObj = data["daily"].asObjOrNull()
        val dTimes = dObj.strList("time")
        val dCodes = dObj.intList("weather_code")
        val dMax = dObj.dblList("temperature_2m_max")
        val dMin = dObj.dblList("temperature_2m_min")
        val dProb = dObj.dblList("precipitation_probability_max")
        val dWind = dObj.dblList("wind_speed_10m_max")
        val dSr = dObj.strList("sunrise")
        val dSs = dObj.strList("sunset")
        val dUv = dObj.dblList("uv_index_max")
        val dPsum = dObj.dblList("precipitation_sum")

        val daily = dTimes.indices.map { i ->
            DailyForecastItem(
                date = dTimes[i],
                weatherCode = dCodes.getOrNull(i) ?: current.weatherCode,
                tempMax = dMax.getOrNull(i) ?: current.temperature2m,
                tempMin = dMin.getOrNull(i) ?: current.temperature2m,
                precipProbMax = dProb.getOrNull(i) ?: 0.0,
                windSpeedMax = dWind.getOrNull(i) ?: 0.0,
                sunrise = dSr.getOrNull(i).orEmpty(),
                sunset = dSs.getOrNull(i).orEmpty(),
                uvIndexMax = dUv.getOrNull(i),
                precipSum = dPsum.getOrNull(i)
            )
        }

        val m15Precips = data["minutely_15"].asObjOrNull()?.dblList("precipitation").orEmpty()
        val minutely = if (m15Precips.isNotEmpty()) {
            val bins = m15Precips.take(8).mapIndexed { idx, value ->
                val mm = (value * 100.0).roundToInt() / 100.0
                MinutelyBin(
                    label = "${(idx + 1) * 15}分",
                    precipMm = mm,
                    prob = if (value > 0.05) 70 else 10
                )
            }
            val total = bins.sumOf { it.precipMm }
            val hasRain = total > 0.08 || current.precipitation > 0.05
            val summary = if (!hasRain) {
                "未来 2 小时无明显降水"
            } else {
                val firstWet = bins.indexOfFirst { it.precipMm > 0.05 }
                when {
                    firstWet == 0 -> String.format(Locale.US, "未来 2 小时有持续降水（累计约 %.1fmm）", total)
                    firstWet > 0 -> "预计约 ${firstWet * 15} 分钟后开始降水"
                    else -> "未来 2 小时可能有零星降水"
                }
            }
            MinutelyForecast(hasRain = hasRain, summary = summary, bins = bins)
        } else {
            null
        }

        val extras = WeatherExtras(
            aqi = aqiCur?.get("us_aqi").intOrNull(),
            pm25 = aqiCur?.get("pm2_5").dblOrNull(),
            pm10 = aqiCur?.get("pm10").dblOrNull(),
            uvIndex = curObj["uv_index"].dblOrNull(),
            uvEstimated = false,
            pressure = curObj["surface_pressure"].dblOrNull()?.roundToInt(),
            visibility = curObj["visibility"].dblOrNull()?.let { ((it / 1000.0) * 10.0).roundToInt() / 10.0 },
            dewPoint = curObj["dew_point_2m"].dblOrNull(),
            minutely = minutely
        )

        WeatherSnapshotBuilder.buildSnapshot(
            sourceName = "Open-Meteo",
            utcOffsetSeconds = utcOffset,
            lat = lat,
            lon = lon,
            current = current,
            hourly = hourly,
            daily = daily,
            extras = extras
        )
    }

    suspend fun fetchWindGrid(
        latMin: Double,
        latMax: Double,
        lonMin: Double,
        lonMax: Double,
        hourOffset: Int = 0
    ): WindGrid {
        val cols = BuiltinCities.WIND_GRID_COLS
        val rows = BuiltinCities.WIND_GRID_ROWS
        val lats = mutableListOf<Double>()
        val lons = mutableListOf<Double>()
        for (r in 0 until rows) {
            val lat = latMax - (r.toDouble() / (rows - 1)) * (latMax - latMin)
            for (c in 0 until cols) {
                val lon = lonMin + (c.toDouble() / (cols - 1)) * (lonMax - lonMin)
                lats += lat.coerceIn(-85.0, 85.0)
                lons += WeatherUtils.wrapLon180(lon)
            }
        }
        val latStr = lats.joinToString(",") { String.format(Locale.US, "%.2f", it) }
        val lonStr = lons.joinToString(",") { String.format(Locale.US, "%.2f", it) }
        val url = "${BuiltinCities.FORECAST_API}?latitude=$latStr&longitude=$lonStr&hourly=wind_speed_10m,wind_direction_10m&forecast_days=2&timezone=GMT"

        val body = httpClient.getString(url, timeoutMs = 8000L)
        val el = httpClient.jsonParser.parseToJsonElement(body)
        val items = el.asArrOrNull() ?: listOf(el)

        val uGrid = DoubleArray(cols * rows)
        val vGrid = DoubleArray(cols * rows)
        for (i in 0 until minOf(items.size, cols * rows)) {
            val hObj = items[i].asObjOrNull()?.get("hourly").asObjOrNull()
            val speeds = hObj.dblList("wind_speed_10m")
            val dirs = hObj.dblList("wind_direction_10m")
            val idx = hourOffset.coerceIn(0, (speeds.size - 1).coerceAtLeast(0))
            val spd = speeds.getOrNull(idx) ?: 10.0
            val dir = dirs.getOrNull(idx) ?: 45.0
            val (u, v) = WeatherUtils.windToUV(spd, dir)
            uGrid[i] = u
            vGrid[i] = v
        }
        return WindGrid(cols, rows, latMin, latMax, lonMin, lonMax, uGrid, vGrid)
    }

    suspend fun fetchCitiesBatchCurrent(cities: List<CityLocation>): Map<String, CityTempSummary> {
        if (cities.isEmpty()) return emptyMap()
        val lats = cities.joinToString(",") { String.format(Locale.US, "%.3f", it.lat) }
        val lons = cities.joinToString(",") { String.format(Locale.US, "%.3f", it.lon) }
        val url = "${BuiltinCities.FORECAST_API}?latitude=$lats&longitude=$lons&current=temperature_2m,weather_code,is_day"
        val body = httpClient.getString(url, timeoutMs = 8000L)
        val el = httpClient.jsonParser.parseToJsonElement(body)
        val items = el.asArrOrNull() ?: listOf(el)
        val now = System.currentTimeMillis()
        val result = mutableMapOf<String, CityTempSummary>()
        for (i in 0 until minOf(items.size, cities.size)) {
            val city = cities[i]
            val cur = items[i].asObjOrNull()?.get("current").asObjOrNull() ?: continue
            val temp = cur["temperature_2m"].dblOrNull() ?: continue
            val code = cur["weather_code"].intOrNull() ?: 0
            val isDay = cur["is_day"].intOrNull() ?: 1
            result[city.name] = CityTempSummary(
                name = city.name,
                lat = city.lat,
                lon = city.lon,
                tempC = temp,
                weatherCode = code,
                isDay = isDay,
                fetchedAtMs = now
            )
        }
        return result
    }
}

private fun JsonObject?.strList(key: String): List<String> =
    this?.get(key).asArrOrNull()?.map { it.strOrNull().orEmpty() }.orEmpty()

private fun JsonObject?.dblList(key: String): List<Double> =
    this?.get(key).asArrOrNull()?.map { it.dblOrNull() ?: 0.0 }.orEmpty()

private fun JsonObject?.intList(key: String): List<Int> =
    this?.get(key).asArrOrNull()?.map { it.intOrNull() ?: 0 }.orEmpty()
