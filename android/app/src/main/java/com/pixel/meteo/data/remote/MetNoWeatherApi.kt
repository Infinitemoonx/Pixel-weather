package com.pixel.meteo.data.remote

import com.pixel.meteo.domain.calc.WeatherUtils
import com.pixel.meteo.domain.model.CurrentWeather
import com.pixel.meteo.domain.model.DailyForecastItem
import com.pixel.meteo.domain.model.WeatherExtras
import com.pixel.meteo.domain.model.WeatherSnapshot
import java.io.IOException
import java.time.Instant
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

class MetNoWeatherApi(private val httpClient: HttpClient) {

    private data class ParsedEntry(
        val utcMs: Long,
        val localIso: String,
        val temp: Double,
        val hum: Double,
        val apparent: Double,
        val wmo: Int,
        val isDay: Int,
        val windKmh: Double,
        val windDir: Double,
        val pressure: Double?,
        val dewPoint: Double?,
        val uvIndex: Double?,
        val precip: Double,
        val precipProb: Double
    )

    suspend fun fetchNormalized(
        lat: Double,
        lon: Double,
        sourceLabel: String = "挪威气象"
    ): WeatherSnapshot {
        val url = String.format(
            Locale.US,
            "https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=%.4f&lon=%.4f",
            lat,
            lon
        )
        val json = httpClient.getJsonObject(
            url = url,
            headers = mapOf("User-Agent" to HttpClient.DEFAULT_USER_AGENT)
        )
        val ts = json["properties"].asObjOrNull()?.get("timeseries").asArrOrNull()
        if (ts == null || ts.isEmpty()) {
            throw IOException("MET Norway 返回为空")
        }

        val utcOffset = WeatherUtils.estimateUtcOffsetSeconds(lon, lat)
        val parsed = ts.mapNotNull { el ->
            val entry = el.asObjOrNull() ?: return@mapNotNull null
            val timeStr = entry["time"].strOrNull() ?: return@mapNotNull null
            val utcMs = runCatching { Instant.parse(timeStr).toEpochMilli() }.getOrNull()
                ?: System.currentTimeMillis()
            val dataObj = entry["data"].asObjOrNull()
            val inst = dataObj?.get("instant").asObjOrNull()?.get("details").asObjOrNull()
            val n1 = dataObj?.get("next_1_hours").asObjOrNull()
            val n6 = dataObj?.get("next_6_hours").asObjOrNull()
            val sym = n1?.get("summary").asObjOrNull()?.get("symbol_code").strOrNull()
                ?: n6?.get("summary").asObjOrNull()?.get("symbol_code").strOrNull()
                ?: "cloudy"
            val wmo = WeatherUtils.metNoSymbolToWmo(sym)
            val precip = n1?.get("details").asObjOrNull()?.get("precipitation_amount").dblOrNull()
                ?: n6?.get("details").asObjOrNull()?.get("precipitation_amount").dblOrNull()?.div(6.0)
                ?: 0.0
            val temp = inst?.get("air_temperature").dblOrNull() ?: 0.0
            val hum = inst?.get("relative_humidity").dblOrNull() ?: 50.0
            val windKmh = (((inst?.get("wind_speed").dblOrNull() ?: 0.0) * 3.6) * 10.0).roundToInt() / 10.0
            val windDir = inst?.get("wind_from_direction").dblOrNull() ?: 0.0
            val localIso = WeatherUtils.formatLocalIso(utcMs, utcOffset)
            val hourNum = localIso.drop(11).take(2).toIntOrNull() ?: 12
            val isDay = when {
                "_night" in sym -> 0
                "_day" in sym -> 1
                hourNum in 6..17 -> 1
                else -> 0
            }
            val precipProb = when {
                precip > 0.1 -> min(95.0, (35.0 + precip * 18.0).roundToInt().toDouble())
                wmo >= 3 -> 15.0
                else -> 5.0
            }
            ParsedEntry(
                utcMs = utcMs,
                localIso = localIso,
                temp = temp,
                hum = hum,
                apparent = WeatherUtils.calcApparentTemp(temp, hum, windKmh),
                wmo = wmo,
                isDay = isDay,
                windKmh = windKmh,
                windDir = windDir,
                pressure = inst?.get("air_pressure_at_sea_level").dblOrNull(),
                dewPoint = inst?.get("dew_point_temperature").dblOrNull(),
                uvIndex = inst?.get("ultraviolet_index_clear_sky").dblOrNull(),
                precip = precip,
                precipProb = precipProb
            )
        }

        if (parsed.isEmpty()) throw IOException("MET Norway 解析为空")
        val cur = parsed.first()

        val hourlySliceCount = min(26, parsed.size)
        val hSubset = parsed.take(hourlySliceCount)
        val hourly = RawHourlyArrays(
            time = hSubset.map { it.localIso },
            temp = hSubset.map { it.temp },
            humidity = hSubset.map { it.hum },
            apparent = hSubset.map { it.apparent },
            precipProb = hSubset.map { it.precipProb },
            precip = hSubset.map { it.precip },
            rain = hSubset.map { if (it.wmo == 71) 0.0 else it.precip },
            snowfall = hSubset.map { if (it.wmo == 71) it.precip else 0.0 },
            weatherCode = hSubset.map { it.wmo },
            windSpeed = hSubset.map { it.windKmh },
            windDir = hSubset.map { it.windDir },
            isDay = hSubset.map { it.isDay }
        )

        val dayMap = linkedMapOf<String, MutableList<ParsedEntry>>()
        for (p in parsed) {
            val dateKey = p.localIso.take(10)
            dayMap.getOrPut(dateKey) { mutableListOf() }.add(p)
        }

        val daily = dayMap.entries.take(7).map { (dateKey, items) ->
            val midItem = items.firstOrNull { (it.localIso.drop(11).take(2).toIntOrNull() ?: 0) >= 12 }
                ?: items.first()
            val sun = WeatherUtils.calcSunriseSunset(lat, lon, utcOffset, dateKey)
            DailyForecastItem(
                date = dateKey,
                weatherCode = midItem.wmo,
                tempMax = items.maxOf { it.temp },
                tempMin = items.minOf { it.temp },
                precipProbMax = items.maxOf { it.precipProb },
                windSpeedMax = items.maxOf { it.windKmh },
                sunrise = sun.sunrise,
                sunset = sun.sunset
            )
        }

        val current = CurrentWeather(
            time = cur.localIso,
            temperature2m = cur.temp,
            relativeHumidity2m = cur.hum,
            apparentTemperature = cur.apparent,
            isDay = cur.isDay,
            precipitation = cur.precip,
            rain = if (cur.wmo == 71) 0.0 else cur.precip,
            showers = 0.0,
            snowfall = if (cur.wmo == 71) cur.precip else 0.0,
            weatherCode = cur.wmo,
            windSpeed10m = cur.windKmh,
            windDirection10m = cur.windDir
        )

        val extras = WeatherExtras(
            pressure = cur.pressure?.roundToInt(),
            dewPoint = cur.dewPoint,
            uvIndex = cur.uvIndex,
            uvEstimated = cur.uvIndex == null
        )

        return WeatherSnapshotBuilder.buildSnapshot(
            sourceName = sourceLabel,
            utcOffsetSeconds = utcOffset,
            lat = lat,
            lon = lon,
            current = current,
            hourly = hourly,
            daily = daily,
            extras = extras
        )
    }
}
