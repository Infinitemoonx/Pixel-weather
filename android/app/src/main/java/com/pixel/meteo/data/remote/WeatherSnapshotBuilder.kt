package com.pixel.meteo.data.remote

import com.pixel.meteo.domain.calc.WeatherUtils
import com.pixel.meteo.domain.model.CurrentWeather
import com.pixel.meteo.domain.model.DailyForecastItem
import com.pixel.meteo.domain.model.HourlySlice
import com.pixel.meteo.domain.model.MinutelyBin
import com.pixel.meteo.domain.model.MinutelyForecast
import com.pixel.meteo.domain.model.WeatherExtras
import com.pixel.meteo.domain.model.WeatherSnapshot
import kotlin.math.roundToInt

internal data class RawHourlyArrays(
    val time: List<String>,
    val temp: List<Double>,
    val humidity: List<Double>,
    val apparent: List<Double>,
    val precipProb: List<Double>,
    val precip: List<Double>,
    val rain: List<Double>,
    val snowfall: List<Double>,
    val weatherCode: List<Int>,
    val windSpeed: List<Double>,
    val windDir: List<Double>,
    val isDay: List<Int>
)

internal object WeatherSnapshotBuilder {
    fun buildSnapshot(
        sourceName: String,
        utcOffsetSeconds: Int,
        lat: Double,
        lon: Double,
        current: CurrentWeather,
        hourly: RawHourlyArrays,
        daily: List<DailyForecastItem>,
        extras: WeatherExtras
    ): WeatherSnapshot {
        val enrichedExtras = enrichExtras(current, hourly, extras, utcOffsetSeconds, lat, lon)
        val slices = buildHourlySlices(current, hourly, daily, utcOffsetSeconds, lat, lon)
        return WeatherSnapshot(
            sourceName = sourceName,
            utcOffsetSeconds = utcOffsetSeconds,
            current = current,
            hourlySlices = slices,
            daily = daily,
            extras = enrichedExtras
        )
    }

    private fun enrichExtras(
        cur: CurrentWeather,
        hourly: RawHourlyArrays,
        extras: WeatherExtras,
        utcOffsetSeconds: Int,
        lat: Double,
        lon: Double
    ): WeatherExtras {
        val offset = if (utcOffsetSeconds != 0) {
            utcOffsetSeconds
        } else {
            WeatherUtils.estimateUtcOffsetSeconds(lon, lat)
        }
        val curUtcMs = WeatherUtils.parseLocalIsoToUtcMs(cur.time, offset)
        val light = WeatherUtils.computeSliceLighting(curUtcMs, lat, lon, cur.weatherCode)

        val dewPoint = extras.dewPoint?.let { (it * 10.0).roundToInt() / 10.0 }
            ?: WeatherUtils.calcDewPoint(cur.temperature2m, cur.relativeHumidity2m)

        var uvIndex = extras.uvIndex
        var uvEstimated = extras.uvEstimated
        if (uvIndex == null || !uvIndex.isFinite()) {
            uvIndex = WeatherUtils.estimateUvIndex(light.solarAltDeg, cur.weatherCode).toDouble()
            uvEstimated = true
        }

        val aqi = extras.aqi
        val aqiName = extras.aqiName.ifEmpty {
            if (aqi != null) WeatherUtils.getAqiMeta(aqi).label else ""
        }

        val minutely = extras.minutely ?: buildFallbackMinutely(
            precipNow = cur.precipitation,
            hourlyPrecips = hourly.precip,
            hourlyProbs = hourly.precipProb,
            weatherCode = cur.weatherCode
        )

        return extras.copy(
            aqi = aqi,
            aqiName = aqiName,
            uvIndex = uvIndex,
            uvEstimated = uvEstimated,
            dewPoint = dewPoint,
            minutely = minutely
        )
    }

    private fun buildFallbackMinutely(
        precipNow: Double,
        hourlyPrecips: List<Double>,
        hourlyProbs: List<Double>,
        weatherCode: Int
    ): MinutelyForecast {
        val bins = (0 until 8).map { i ->
            val hIdx = i / 4
            val baseP = hourlyPrecips.getOrNull(hIdx) ?: precipNow
            val prob = (hourlyProbs.getOrNull(hIdx) ?: 0.0).roundToInt()
            val jitter = if (i % 2 == 0) 1.0 else 0.82
            val mm = ((baseP * jitter) * 100.0).roundToInt() / 100.0
            MinutelyBin(
                label = "${(i + 1) * 15}分",
                precipMm = mm,
                prob = prob
            )
        }
        val hasAny = precipNow > 0.05 ||
            weatherCode >= 51 ||
            bins.any { it.precipMm > 0.05 || it.prob >= 45 }
        val summary = when {
            !hasAny -> "未来 2 小时无明显降水"
            precipNow > 0.1 || weatherCode >= 51 -> "当前正在降水，未来 2 小时仍可能有持续雨雪"
            else -> "未来 2 小时有较高降水可能，建议随身备伞"
        }
        return MinutelyForecast(hasRain = hasAny, summary = summary, bins = bins)
    }

    private fun buildHourlySlices(
        cur: CurrentWeather,
        h: RawHourlyArrays,
        daily: List<DailyForecastItem>,
        utcOffsetSeconds: Int,
        lat: Double,
        lon: Double
    ): List<HourlySlice> {
        fun lookupSunTimes(isoTime: String): Pair<String, String> {
            val dayKey = isoTime.take(10)
            val match = daily.firstOrNull { it.date == dayKey } ?: daily.firstOrNull()
            val sr = match?.sunrise?.takeIf { it.length >= 16 }?.substring(11, 16) ?: "--:--"
            val ss = match?.sunset?.takeIf { it.length >= 16 }?.substring(11, 16) ?: "--:--"
            return sr to ss
        }

        val curHourPrefix = cur.time.take(13)
        var startIdx = h.time.indexOfFirst { it.take(13) == curHourPrefix }
        if (startIdx < 0) startIdx = 0

        val slices = mutableListOf<HourlySlice>()
        val curUtcMs = WeatherUtils.parseLocalIsoToUtcMs(cur.time, utcOffsetSeconds)
        val curLight = WeatherUtils.computeSliceLighting(curUtcMs, lat, lon, cur.weatherCode)
        val (curSr, curSs) = lookupSunTimes(cur.time)

        slices += HourlySlice(
            isLive = true,
            offset = 0,
            time = cur.time,
            utcMs = curUtcMs,
            sunriseStr = curSr,
            sunsetStr = curSs,
            solarAltDeg = curLight.solarAltDeg,
            lightPhase = curLight.lightPhase,
            daylight = curLight.daylight,
            isOvercast = curLight.isOvercast,
            label = "LIVE 实时",
            temp = cur.temperature2m,
            apparent = cur.apparentTemperature,
            humidity = cur.relativeHumidity2m,
            weatherCode = cur.weatherCode,
            isDay = cur.isDay,
            windSpeed = cur.windSpeed10m,
            windDir = cur.windDirection10m,
            precip = cur.precipitation,
            rain = cur.rain + cur.showers,
            snowfall = cur.snowfall,
            precipProb = h.precipProb.getOrNull(startIdx) ?: 0.0
        )

        for (offset in 1 until 24) {
            val idx = startIdx + offset
            if (idx >= h.time.size) break
            val tStr = h.time[idx]
            val hUtcMs = WeatherUtils.parseLocalIsoToUtcMs(tStr, utcOffsetSeconds)
            val hCode = h.weatherCode.getOrNull(idx) ?: cur.weatherCode
            val hLight = WeatherUtils.computeSliceLighting(hUtcMs, lat, lon, hCode)
            val (sr, ss) = lookupSunTimes(tStr)
            slices += HourlySlice(
                isLive = false,
                offset = offset,
                time = tStr,
                utcMs = hUtcMs,
                sunriseStr = sr,
                sunsetStr = ss,
                solarAltDeg = hLight.solarAltDeg,
                lightPhase = hLight.lightPhase,
                daylight = hLight.daylight,
                isOvercast = hLight.isOvercast,
                label = tStr.drop(11).take(5).ifEmpty { "+${offset}h" },
                temp = h.temp.getOrNull(idx) ?: cur.temperature2m,
                apparent = h.apparent.getOrNull(idx) ?: cur.apparentTemperature,
                humidity = h.humidity.getOrNull(idx) ?: cur.relativeHumidity2m,
                weatherCode = hCode,
                isDay = h.isDay.getOrNull(idx) ?: 1,
                windSpeed = h.windSpeed.getOrNull(idx) ?: cur.windSpeed10m,
                windDir = h.windDir.getOrNull(idx) ?: cur.windDirection10m,
                precip = h.precip.getOrNull(idx) ?: 0.0,
                rain = h.rain.getOrNull(idx) ?: 0.0,
                snowfall = h.snowfall.getOrNull(idx) ?: 0.0,
                precipProb = h.precipProb.getOrNull(idx) ?: 0.0
            )
        }
        return slices
    }
}
